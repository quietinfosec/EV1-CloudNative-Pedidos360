package cl.duoc.pedidos360.productos.outbox;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "producto_outbox_events", uniqueConstraints = @UniqueConstraint(name = "uk_producto_outbox_event_destination", columnNames = {"event_id", "destination"}))
public class OutboxEventEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "event_id", nullable = false, updatable = false) private UUID eventId;
    @Column(name = "aggregate_id", nullable = false, updatable = false) private Long aggregateId;
    @Column(name = "event_type", nullable = false) private String eventType;
    @Column(name = "payload", nullable = false, columnDefinition = "text") private String payload;
    @Column(name = "destination", nullable = false) private String destination;
    @Column(nullable = false) private int attempts;
    @Column(name = "available_at", nullable = false) private Instant availableAt;
    @Column(nullable = false) private String status;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;

    protected OutboxEventEntity() { }
    public OutboxEventEntity(UUID eventId, Long aggregateId, String eventType, String payload, String destination) {
        this.eventId = eventId; this.aggregateId = java.util.Objects.requireNonNull(aggregateId); this.eventType = eventType; this.payload = payload; this.destination = destination;
        this.status = "PENDING"; this.attempts = 0; this.availableAt = Instant.now(); this.createdAt = Instant.now();
    }
    public Long getId() { return id; }
    public UUID getEventId() { return eventId; }
    public Long getAggregateId() { return aggregateId; }
    public String getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public String getDestination() { return destination; }
    public int getAttempts() { return attempts; }
    public Instant getAvailableAt() { return availableAt; }
    public String getStatus() { return status; }
    public void retryAt(Instant when) { attempts++; availableAt = when; status = "PENDING"; }
    public void markSent() { status = "SENT"; }
}
