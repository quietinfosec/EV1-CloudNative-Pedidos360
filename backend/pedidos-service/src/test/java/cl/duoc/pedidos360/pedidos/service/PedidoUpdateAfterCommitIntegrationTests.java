package cl.duoc.pedidos360.pedidos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import cl.duoc.pedidos360.pedidos.dto.PedidoRequest;
import cl.duoc.pedidos360.pedidos.entity.EstadoPedido;
import cl.duoc.pedidos360.pedidos.messaging.EventPublisher;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:pedido-update-after-commit;MODE=PostgreSQL",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration",
        "messaging.provider=rabbitmq", "messaging.outbox.enabled=false", "messaging.kafka.enabled=false"
})
class PedidoUpdateAfterCommitIntegrationTests {
    @Autowired PedidoService service;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EntityManager entityManager;
    @MockBean ConnectionFactory connectionFactory;
    @MockBean EventPublisher publisher;

    @Test
    void onlyCommittedUpdateReachesPublisher() {
        long id = service.crear(new PedidoRequest("original", BigDecimal.TEN, EstadoPedido.PENDIENTE)).getId();
        clearInvocations(publisher);
        var update = new PedidoRequest("changed", BigDecimal.ONE, EstadoPedido.CONFIRMADO);
        var tx = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            service.actualizar(id, update);
            entityManager.flush();
            verifyNoInteractions(publisher);
            throw new IllegalStateException("intentional failure after flush");
        })).isInstanceOf(IllegalStateException.class).hasMessage("intentional failure after flush");
        verifyNoInteractions(publisher);
        assertThat(service.buscarPorId(id).getEstado()).isEqualTo(EstadoPedido.PENDIENTE);

        tx.executeWithoutResult(status -> {
            service.actualizar(id, update);
            verifyNoInteractions(publisher);
        });
        verify(publisher).publish(eq("pedido.actualizado"), any());
    }
}
