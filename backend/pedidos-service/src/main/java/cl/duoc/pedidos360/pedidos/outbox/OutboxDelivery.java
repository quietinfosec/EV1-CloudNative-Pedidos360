package cl.duoc.pedidos360.pedidos.outbox;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import cl.duoc.pedidos360.pedidos.config.RabbitMQConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
@ConditionalOnProperty(name="messaging.outbox.enabled", havingValue="true")
public class OutboxDelivery {
    private final ObjectProvider<RabbitTemplate> rabbit;
    private final ObjectProvider<SqsClient> sqs;
    private final ObjectProvider<KafkaTemplate<String,String>> kafka;
    private final ObjectMapper mapper;
    private final String topic, queueUrl;
    private final long timeoutSeconds;
    public OutboxDelivery(ObjectProvider<RabbitTemplate> rabbit, ObjectProvider<SqsClient> sqs,
            ObjectProvider<KafkaTemplate<String,String>> kafka, ObjectMapper mapper,
            @Value("${messaging.kafka.topic:pedidos.eventos}") String topic,
            @Value("${messaging.sqs.queue-url:http://localhost:9324/000000000000/pedidos360-eventos}") String queueUrl,
            @Value("${messaging.outbox.confirm-timeout-seconds:10}") long timeoutSeconds) {
        if (timeoutSeconds <= 0) throw new IllegalArgumentException("confirm timeout must be positive");
        this.rabbit=rabbit; this.sqs=sqs; this.kafka=kafka; this.mapper=mapper; this.topic=topic; this.queueUrl=queueUrl; this.timeoutSeconds=timeoutSeconds;
    }
    public void send(OutboxMessage row) throws Exception {
        switch (row.getDestination()) {
            case "kafka" -> {
                JsonNode json=mapper.readTree(row.getPayload());
                kafka.getObject().send(topic, json.path("pedidoId").asText(), row.getPayload()).get(timeoutSeconds, TimeUnit.SECONDS);
            }
            case "sqs" -> {
                var result=sqs.getObject().sendMessage(SendMessageRequest.builder().queueUrl(queueUrl).messageBody(row.getPayload())
                    .messageAttributes(Map.of("routingKey", MessageAttributeValue.builder().dataType("String").stringValue(row.getRoutingKey()).build())).build());
                if (result.messageId() == null || result.messageId().isBlank()) throw new IllegalStateException("SQS no confirmo messageId");
            }
            case "rabbit-direct", "rabbit-topic" -> sendRabbit(row);
            default -> throw new IllegalStateException("Destino no soportado: " + row.getDestination());
        }
    }
    private void sendRabbit(OutboxMessage row) throws Exception {
        RabbitTemplate template=rabbit.getObject();
        if (!(template.getConnectionFactory() instanceof CachingConnectionFactory cf)
                || !cf.isPublisherConfirms() || cf.isSimplePublisherConfirms() || !cf.isPublisherReturns())
            throw new IllegalStateException("Rabbit requiere publisher confirms correlacionados y returns");
        String exchange=row.getDestination().equals("rabbit-direct") ? RabbitMQConfig.EXCHANGE_NAME : RabbitMQConfig.TOPIC_EXCHANGE_NAME;
        String key=row.getDestination().equals("rabbit-direct") ? row.getRoutingKey() : RabbitMQConfig.topicRoutingKey(row.getRoutingKey());
        MessageProperties properties=new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setMessageId(row.getEventId().toString());
        CorrelationData correlation=new CorrelationData(row.getEventId() + ":" + row.getDestination());
        template.setMandatory(true);
        // RabbitTemplate only associates a returned mandatory message with CorrelationData
        // when a returns callback is registered. An unroutable ACK is not delivery.
        template.setReturnsCallback(returned -> { });
        template.send(exchange, key, new Message(row.getPayload().getBytes(StandardCharsets.UTF_8), properties), correlation);
        CorrelationData.Confirm confirm=correlation.getFuture().get(timeoutSeconds, TimeUnit.SECONDS);
        if (!confirm.isAck() || correlation.getReturned() != null) throw new IllegalStateException("Rabbit no confirmo entrega enrutable: " + confirm.getReason());
    }
}
