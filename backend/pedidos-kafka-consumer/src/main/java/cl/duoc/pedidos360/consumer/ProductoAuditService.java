package cl.duoc.pedidos360.consumer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name="consumer.kafka.product.enabled", havingValue="true")
public class ProductoAuditService {
    private final JdbcTemplate jdbc;
    private final String consumerName;

    public ProductoAuditService(JdbcTemplate jdbc,
            @Value("${consumer.kafka.product.consumer-name}") String consumerName) {
        this.jdbc = jdbc;
        this.consumerName = consumerName;
    }

    @Transactional
    public boolean process(ConsumerRecord<String, ProductoEvent> record) {
        var event = record.value();
        // The unique index arbitrates concurrent delivery; a replay keeps the first audit metadata.
        return jdbc.update("""
                INSERT INTO product_event_audit (
                    consumer_name, event_id, event_type, event_version, occurred_at,
                    producto_id, outcome, correlation_id,
                    kafka_topic, kafka_partition, kafka_offset, kafka_key
                ) VALUES (?, ?, ?, ?, ?, ?, 'PROCESSED', ?, ?, ?, ?, ?)
                ON CONFLICT (consumer_name, event_id) DO NOTHING
                """, consumerName, event.eventId(), event.eventType(), event.eventVersion(), event.occurredAt(),
                event.productoId(), event.correlationId(),
                record.topic(), record.partition(), record.offset(), record.key()) == 1;
    }
}
