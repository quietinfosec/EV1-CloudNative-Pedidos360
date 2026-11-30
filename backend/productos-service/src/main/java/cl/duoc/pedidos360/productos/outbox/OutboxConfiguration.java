package cl.duoc.pedidos360.productos.outbox;

import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "productos.outbox.enabled", havingValue = "true")
public class OutboxConfiguration {
    @Bean("outboxRabbitTemplate")
    @ConditionalOnProperty(name = "messaging.provider", havingValue = "rabbitmq", matchIfMissing = true)
    RabbitTemplate outboxRabbitTemplate(CachingConnectionFactory factory, MessageConverter converter) {
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        RabbitTemplate template = new RabbitTemplate(factory);
        template.setMessageConverter(converter);
        template.setMandatory(true);
        // A callback is required for correlationData.getReturned() to be populated.
        template.setReturnsCallback(returned -> { });
        return template;
    }
}
