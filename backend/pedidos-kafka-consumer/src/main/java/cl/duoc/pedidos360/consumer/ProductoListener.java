package cl.duoc.pedidos360.consumer;

import jakarta.validation.Validator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="consumer.kafka.product.enabled", havingValue="true")
public class ProductoListener {
    private static final Logger log = LoggerFactory.getLogger(ProductoListener.class);
    private final Validator validator;
    private final ProductoAuditService service;

    public ProductoListener(Validator validator, ProductoAuditService service) {
        this.validator = validator;
        this.service = service;
    }

    @KafkaListener(topics="${consumer.kafka.product.topic}", groupId="${consumer.kafka.product.group-id}",
            properties="spring.json.value.default.type=cl.duoc.pedidos360.consumer.ProductoEvent")
    public void receive(ConsumerRecord<String, ProductoEvent> record) {
        var event = record.value();
        if (event == null || !validator.validate(event).isEmpty()) {
            throw new PermanentEventException("Invalid ProductoEvent v1");
        }
        // RECORD ack mode advances the offset only after the transactional service returns.
        boolean inserted = service.process(record);
        log.atInfo().addKeyValue("outcome", inserted ? "PROCESSED" : "DUPLICATE")
                .addKeyValue("eventId", event.eventId()).addKeyValue("productoId", event.productoId())
                .addKeyValue("correlationId", safeLogValue(event.correlationId()))
                .addKeyValue("topic", record.topic()).addKeyValue("partition", record.partition())
                .addKeyValue("offset", record.offset()).addKeyValue("key", safeLogValue(record.key()))
                .log("Product event audited");
    }

    private static String safeLogValue(String value) {
        if (value == null) return null;
        return value.substring(0, Math.min(value.length(), 200)).replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", "_");
    }
}
