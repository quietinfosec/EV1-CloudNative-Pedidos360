package cl.duoc.pedidos360.pedidos.outbox;

import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name="messaging.outbox.enabled", havingValue="true")
public class OutboxWorker {
    private static final Logger log=LoggerFactory.getLogger(OutboxWorker.class);
    private final OutboxRepository repository;
    private final OutboxDelivery delivery;
    private final long retrySeconds;
    public OutboxWorker(OutboxRepository repository, OutboxDelivery delivery,
            @Value("${messaging.outbox.retry-seconds:30}") long retrySeconds) {
        if (retrySeconds <= 0) throw new IllegalArgumentException("retry must be positive");
        this.repository=repository; this.delivery=delivery; this.retrySeconds=retrySeconds;
    }
    @Transactional
    public boolean deliverOne() {
        var rows=repository.lockNext(LocalDateTime.now());
        if (rows.isEmpty()) return false;
        OutboxMessage row=rows.get(0);
        row.claim(null);
        try { delivery.send(row); row.delivered(); }
        catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            row.retry(LocalDateTime.now().plusSeconds(retrySeconds));
            log.warn("Entrega outbox fallida eventId={} destino={} intento={}", row.getEventId(), row.getDestination(), row.getAttempts(), e);
        }
        return true;
    }
}
