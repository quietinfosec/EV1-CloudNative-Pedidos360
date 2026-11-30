package cl.duoc.pedidos360.pedidos.outbox;

import cl.duoc.pedidos360.pedidos.event.PedidoDomainEvent;
import cl.duoc.pedidos360.pedidos.event.PedidoEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name="messaging.outbox.enabled", havingValue="true")
public class OutboxCapture {
    private final OutboxRepository repository;
    private final ObjectMapper mapper;
    private final String provider;
    private final boolean kafka;
    public OutboxCapture(OutboxRepository repository, ObjectMapper mapper,
            @Value("${messaging.provider:rabbitmq}") String provider,
            @Value("${messaging.kafka.enabled:false}") boolean kafka) {
        if (!provider.equals("rabbitmq") && !provider.equals("sqs")) throw new IllegalArgumentException("Proveedor no soportado: " + provider);
        this.repository=repository; this.mapper=mapper; this.provider=provider; this.kafka=kafka;
    }
    @EventListener
    @Transactional(propagation=Propagation.MANDATORY)
    public void capture(PedidoDomainEvent source) {
        PedidoEvent event = new PedidoEvent(source.getEventType(), source.getPedidoId(), source.getEstado(), source.getUsuarioId(), source.getTotal(), source.getCorrelationId());
        event.setEventId(source.getEventId()); event.setOccurredAt(source.getOccurredAt());
        try {
            String payload=mapper.writeValueAsString(event);
            if (provider.equals("rabbitmq")) {
                repository.save(new OutboxMessage(source.getEventId(), source.getPedidoId(), "rabbit-direct", source.getEventType(), payload));
                repository.save(new OutboxMessage(source.getEventId(), source.getPedidoId(), "rabbit-topic", source.getEventType(), payload));
            } else repository.save(new OutboxMessage(source.getEventId(), source.getPedidoId(), "sqs", source.getEventType(), payload));
            if (kafka) repository.save(new OutboxMessage(source.getEventId(), source.getPedidoId(), "kafka", source.getEventType(), payload));
        } catch (JsonProcessingException e) { throw new IllegalStateException("No fue posible serializar el evento", e); }
    }
}
