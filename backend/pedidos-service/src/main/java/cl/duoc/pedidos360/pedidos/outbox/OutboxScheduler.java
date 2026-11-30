package cl.duoc.pedidos360.pedidos.outbox;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name="messaging.outbox.enabled", havingValue="true")
public class OutboxScheduler {
    private final OutboxWorker worker;
    private final int batchSize;
    public OutboxScheduler(OutboxWorker worker, @Value("${messaging.outbox.batch-size:50}") int batchSize) {
        if (batchSize <= 0) throw new IllegalArgumentException("batch size must be positive");
        this.worker=worker; this.batchSize=batchSize;
    }
    @Scheduled(fixedDelayString="${messaging.outbox.poll-delay-ms:1000}")
    public void poll() {
        for (int i=0; i<batchSize && !Thread.currentThread().isInterrupted(); i++) if (!worker.deliverOne()) break;
    }
}
