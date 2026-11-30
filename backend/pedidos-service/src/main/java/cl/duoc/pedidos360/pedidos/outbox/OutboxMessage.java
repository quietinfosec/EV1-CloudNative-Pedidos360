package cl.duoc.pedidos360.pedidos.outbox;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.*;

@Entity
@Table(name = "pedidos_outbox", uniqueConstraints = @UniqueConstraint(name = "uk_outbox_event_destination", columnNames = {"event_id", "destination"}))
public class OutboxMessage {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name="event_id", nullable=false) private UUID eventId;
    @Column(name="aggregate_id", nullable=false) private Long aggregateId;
    @Column(nullable=false, length=32) private String destination;
    @Column(name="routing_key", nullable=false, length=100) private String routingKey;
    @Column(nullable=false, columnDefinition="text") private String payload;
    @Column(nullable=false, length=20) private String status = "PENDING";
    @Column(nullable=false) private int attempts;
    @Column(name="next_attempt_at", nullable=false) private LocalDateTime nextAttemptAt;
    @Column(name="locked_until") private LocalDateTime lockedUntil;

    protected OutboxMessage() {}
    public OutboxMessage(UUID eventId, Long aggregateId, String destination, String routingKey, String payload) {
        this.eventId=eventId; this.aggregateId=java.util.Objects.requireNonNull(aggregateId); this.destination=destination; this.routingKey=routingKey; this.payload=payload;
        this.nextAttemptAt=LocalDateTime.now();
    }
    public Long getId(){return id;} public UUID getEventId(){return eventId;} public String getDestination(){return destination;}
    public String getRoutingKey(){return routingKey;} public String getPayload(){return payload;} public int getAttempts(){return attempts;}
    public void claim(LocalDateTime until){status="PROCESSING"; lockedUntil=until; attempts++;}
    public void delivered(){status="DELIVERED"; lockedUntil=null;}
    public void retry(LocalDateTime next){status="PENDING"; nextAttemptAt=next; lockedUntil=null;}
    public LocalDateTime getNextAttemptAt(){return nextAttemptAt;} public String getStatus(){return status;}
}
