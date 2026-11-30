package cl.duoc.pedidos360.consumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private final AuditRepository repository;
    public AuditService(AuditRepository repository) { this.repository = repository; }
    @Transactional
    public void process(PedidoEvent event) {
        // The primary key is the concurrency guard. A concurrent insert failure rolls back;
        // Kafka retries and then observes the committed row.
        if (!repository.existsById(event.eventId())) repository.saveAndFlush(new AuditEvent(event));
    }
}
