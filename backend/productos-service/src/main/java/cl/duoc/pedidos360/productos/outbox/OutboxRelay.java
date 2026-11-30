package cl.duoc.pedidos360.productos.outbox;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import cl.duoc.pedidos360.productos.config.RabbitMQConfig;
import cl.duoc.pedidos360.productos.event.ProductoEvent;
import cl.duoc.pedidos360.productos.event.ProductoPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "productos.outbox.enabled", havingValue = "true")
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final OutboxEventRepository repository;
    private final ProductoPublisher publisher;
    private final ObjectMapper mapper;
    private final ObjectProvider<KafkaTemplate<String, String>> kafka;
    private final TransactionTemplate transaction;
    private final ObjectProvider<RabbitTemplate> rabbit;
    private final String topic;
    private final long ackTimeoutSeconds;

    public OutboxRelay(OutboxEventRepository repository, ProductoPublisher publisher, ObjectMapper mapper,
            ObjectProvider<KafkaTemplate<String, String>> kafka, TransactionTemplate transaction,
            @Qualifier("outboxRabbitTemplate") ObjectProvider<RabbitTemplate> rabbit,
            @Value("${productos.outbox.kafka.topic:productos.eventos}") String topic,
            @Value("${productos.outbox.kafka.ack-timeout-seconds:30}") long ackTimeoutSeconds) {
        this.repository = repository; this.publisher = publisher; this.mapper = mapper; this.kafka = kafka;
        this.transaction = transaction; this.rabbit = rabbit; this.topic = topic; this.ackTimeoutSeconds = ackTimeoutSeconds;
    }

    @Scheduled(fixedDelayString = "${productos.outbox.poll-delay-ms:5000}")
    public void poll() {
        // One locked row per transaction: locks survive the send and release on crash/rollback.
        transaction.executeWithoutResult(status -> {
            var rows = repository.findReady(Instant.now(), PageRequest.of(0, 1));
            if (rows.isEmpty()) return;
            OutboxEventEntity row = rows.get(0);
            try {
                deliver(row);
                row.markSent();
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                long delay = Math.min(3600L, 5L << Math.min(row.getAttempts(), 9));
                row.retryAt(Instant.now().plusSeconds(delay));
                log.warn("Fallo outbox eventId={} destino={} intento={}", row.getEventId(), row.getDestination(), row.getAttempts(), e);
            }
            repository.save(row);
        });
    }

    void deliver(OutboxEventEntity row) throws Exception {
        if ("KAFKA".equals(row.getDestination())) {
            KafkaTemplate<String, String> template = kafka.getIfAvailable();
            if (template == null) throw new IllegalStateException("KafkaTemplate no disponible");
            ProductoEvent event = mapper.readValue(row.getPayload(), ProductoEvent.class);
            if (event.getProductoId() == null) throw new IllegalStateException("Evento sin productoId");
            template.send(topic, event.getProductoId().toString(), row.getPayload()).get(ackTimeoutSeconds, TimeUnit.SECONDS);
            return;
        }
        ProductoEvent event = mapper.readValue(row.getPayload(), ProductoEvent.class);
        if ("RABBIT_DIRECT".equals(row.getDestination()) || "RABBIT_TOPIC".equals(row.getDestination())) {
            RabbitTemplate template = rabbit.getIfAvailable();
            if (template == null) throw new IllegalStateException("RabbitTemplate de outbox no disponible");
            boolean direct = "RABBIT_DIRECT".equals(row.getDestination());
            CorrelationData correlation = new CorrelationData(row.getEventId() + ":" + row.getDestination());
            template.convertAndSend(direct ? RabbitMQConfig.EXCHANGE_NAME : RabbitMQConfig.TOPIC_EXCHANGE_NAME,
                    direct ? row.getEventType() : RabbitMQConfig.topicRoutingKey(row.getEventType()), event, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture().get(ackTimeoutSeconds, TimeUnit.SECONDS);
            if (!confirm.isAck() || correlation.getReturned() != null)
                throw new IllegalStateException("Rabbit no confirmó o devolvió el mensaje: " + confirm.getReason());
            return;
        }
        if (!"PROVIDER".equals(row.getDestination())) throw new IllegalArgumentException("Destino outbox desconocido");
        switch (row.getEventType()) {
            case RabbitMQConfig.PRODUCTO_CREADO -> publisher.publishProductoCreado(event);
            case RabbitMQConfig.PRODUCTO_ACTUALIZADO -> publisher.publishProductoActualizado(event);
            case RabbitMQConfig.PRODUCTO_STOCK_ACTUALIZADO -> publisher.publishStockActualizado(event);
            default -> throw new IllegalArgumentException("Tipo de evento desconocido: " + row.getEventType());
        }
    }
}
