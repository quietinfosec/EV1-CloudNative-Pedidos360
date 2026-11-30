package cl.duoc.pedidos360.pedidos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import cl.duoc.pedidos360.pedidos.dto.PedidoRequest;
import cl.duoc.pedidos360.pedidos.entity.EstadoPedido;
import cl.duoc.pedidos360.pedidos.messaging.EventPublisher;
import cl.duoc.pedidos360.pedidos.outbox.OutboxMessage;
import cl.duoc.pedidos360.pedidos.outbox.OutboxRepository;
import cl.duoc.pedidos360.pedidos.outbox.OutboxScheduler;
import cl.duoc.pedidos360.pedidos.repository.PedidoRepository;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:pedido-update-rollback;MODE=PostgreSQL",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration",
        "messaging.provider=rabbitmq", "messaging.outbox.enabled=true", "messaging.kafka.enabled=false"
})
class PedidoUpdateRollbackIntegrationTests {
    @Autowired PedidoService service;
    @Autowired PedidoRepository pedidos;
    @Autowired OutboxRepository outbox;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate jdbc;
    @MockBean org.springframework.amqp.rabbit.connection.ConnectionFactory connectionFactory;
    @MockBean OutboxScheduler scheduler;
    @MockBean EventPublisher publisher;

    @Test
    void rollsBackFlushedUpdateAndCapturedOutbox() {
        assertThat(AopUtils.isAopProxy(service)).isTrue();
        long id = service.crear(new PedidoRequest("original", BigDecimal.TEN, EstadoPedido.PENDIENTE)).getId();
        TransactionTemplate tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Set<Long> originalOutbox = tx.execute(status -> outboxIds(id));
        assertThat(originalOutbox).hasSize(2);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            service.actualizar(id, new PedidoRequest("changed", BigDecimal.ONE, EstadoPedido.CONFIRMADO));
            entityManager.flush();
            assertThat(jdbc.queryForObject("select estado from pedidos where id = ?", String.class, id))
                    .isEqualTo("CONFIRMADO");
            assertThat(outboxIds(id)).hasSize(4).containsAll(originalOutbox);
            System.out.println("ROLLBACK_SQL before_failure=CONFIRMADO outbox=4");
            throw new IllegalStateException("intentional failure after flush");
        })).isInstanceOf(IllegalStateException.class).hasMessage("intentional failure after flush");

        tx.executeWithoutResult(status -> {
            var pedido = pedidos.findById(id).orElseThrow();
            assertThat(pedido.getEstado()).isEqualTo(EstadoPedido.PENDIENTE);
            assertThat(pedido.getUsuario()).isEqualTo("original");
            assertThat(pedido.getTotal()).isEqualByComparingTo(BigDecimal.TEN);
            assertThat(outboxIds(id)).isEqualTo(originalOutbox);
            System.out.println("ROLLBACK_SQL after_rollback=PENDIENTE outbox=2 original_ids_preserved=true");
        });
        verifyNoInteractions(publisher);
    }

    private Set<Long> outboxIds(long id) {
        return outbox.findByAggregateId(id).stream().map(OutboxMessage::getId).collect(Collectors.toSet());
    }
}
