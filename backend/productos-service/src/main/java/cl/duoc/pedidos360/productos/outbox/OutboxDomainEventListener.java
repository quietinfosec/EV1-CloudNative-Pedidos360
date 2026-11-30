package cl.duoc.pedidos360.productos.outbox;

import cl.duoc.pedidos360.productos.event.ProductoDomainEvent;
import cl.duoc.pedidos360.productos.event.ProductoEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "productos.outbox.enabled", havingValue = "true")
public class OutboxDomainEventListener {
    private final OutboxEventRepository repository;
    private final ObjectMapper mapper;
    private final boolean kafkaEnabled;
    private final String provider;
    public OutboxDomainEventListener(OutboxEventRepository repository, ObjectMapper mapper,
            @Value("${productos.outbox.kafka.enabled:false}") boolean kafkaEnabled,
            @Value("${messaging.provider:rabbitmq}") String provider) {
        this.repository = repository; this.mapper = mapper; this.kafkaEnabled = kafkaEnabled; this.provider = provider;
    }
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(ProductoDomainEvent domain) {
        ProductoEvent event = new ProductoEvent(domain.getEventType(), domain.getProductoId(), domain.getNombre(),
                domain.getStock(), domain.getPrecio(), domain.getCorrelationId());
        if (event.getProductoId() == null) throw new IllegalStateException("Evento sin productoId");
        repository.lockAggregate(event.getProductoId())
                .orElseThrow(() -> new IllegalStateException("Producto del evento no existe"));
        try {
            String payload = mapper.writeValueAsString(event);
            if ("rabbitmq".equals(provider)) {
                repository.save(new OutboxEventEntity(event.getEventId(), event.getProductoId(), event.getEventType(), payload, "RABBIT_DIRECT"));
                repository.save(new OutboxEventEntity(event.getEventId(), event.getProductoId(), event.getEventType(), payload, "RABBIT_TOPIC"));
            } else if ("sqs".equals(provider)) {
                repository.save(new OutboxEventEntity(event.getEventId(), event.getProductoId(), event.getEventType(), payload, "PROVIDER"));
            } else throw new IllegalStateException("Proveedor no soportado: " + provider);
            if (kafkaEnabled) repository.save(new OutboxEventEntity(event.getEventId(), event.getProductoId(), event.getEventType(), payload, "KAFKA"));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No fue posible serializar el evento de producto", e);
        }
    }
}
