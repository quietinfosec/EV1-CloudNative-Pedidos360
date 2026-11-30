package cl.duoc.pedidos360.pedidos.outbox;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import cl.duoc.pedidos360.pedidos.event.PedidoDomainEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxTests {
    @Test void captureKeepsIdentityAndIndependentDestinations() throws Exception {
        var repo=mock(OutboxRepository.class);
        var mapper=new ObjectMapper().findAndRegisterModules();
        var capture=new OutboxCapture(repo, mapper, "rabbitmq", true);
        var event=new PedidoDomainEvent("pedido.creado", 1L, "PENDIENTE", "u", BigDecimal.ONE, null);
        capture.capture(event);
        var rows=ArgumentCaptor.forClass(OutboxMessage.class);
        verify(repo,times(3)).save(rows.capture());
        assertThat(rows.getAllValues()).extracting(OutboxMessage::getDestination).containsExactly("rabbit-direct", "rabbit-topic", "kafka");
        for (var row: rows.getAllValues()) {
            assertThat(row.getEventId()).isEqualTo(event.getEventId());
            assertThat(mapper.readTree(row.getPayload()).get("eventId").asText()).isEqualTo(event.getEventId().toString());
        }
    }
    @Test void failureIsRetriedAndSuccessIsDelivered() throws Exception {
        var repo=mock(OutboxRepository.class); var delivery=mock(OutboxDelivery.class);
        var row=new OutboxMessage(UUID.randomUUID(), 1L, "sqs", "pedido.creado", "{}");
        when(repo.lockNext(any(LocalDateTime.class))).thenReturn(List.of(row));
        doThrow(new IllegalStateException("unconfirmed")).doNothing().when(delivery).send(row);
        var worker=new OutboxWorker(repo, delivery, 5);
        worker.deliverOne();
        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getNextAttemptAt()).isAfter(LocalDateTime.now());
        worker.deliverOne();
        assertThat(row.getStatus()).isEqualTo("DELIVERED");
        assertThat(row.getAttempts()).isEqualTo(2);
    }
}
