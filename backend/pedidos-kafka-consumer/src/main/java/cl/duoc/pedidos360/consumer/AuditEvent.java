package cl.duoc.pedidos360.consumer;

import java.time.LocalDateTime;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "consumer_event_audit")
public class AuditEvent {
    @Id private UUID eventId;
    @Column(nullable=false, length=100) private String eventType;
    @Column(nullable=false) private Long pedidoId;
    @Column(nullable=false, length=100) private String estado;
    @Column(nullable=false) private LocalDateTime occurredAt;
    @Column(nullable=false) private LocalDateTime processedAt;
    @Column(length=200) private String correlationId;
    protected AuditEvent() { }
    AuditEvent(PedidoEvent event) {
        eventId=event.eventId(); eventType=event.eventType(); pedidoId=event.pedidoId();
        estado=event.estado(); occurredAt=event.occurredAt(); processedAt=LocalDateTime.now(); correlationId=event.correlationId();
    }
}
