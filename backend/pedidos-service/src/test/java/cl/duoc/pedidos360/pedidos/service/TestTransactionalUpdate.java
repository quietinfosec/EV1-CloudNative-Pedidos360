package cl.duoc.pedidos360.pedidos.service;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import cl.duoc.pedidos360.pedidos.entity.EstadoPedido;
import cl.duoc.pedidos360.pedidos.entity.Pedido;
import cl.duoc.pedidos360.pedidos.dto.PedidoRequest;
import cl.duoc.pedidos360.pedidos.dto.PedidoResponse;
import cl.duoc.pedidos360.pedidos.repository.PedidoRepository;
import cl.duoc.pedidos360.pedidos.outbox.OutboxMessage;
import cl.duoc.pedidos360.pedidos.outbox.OutboxRepository;
import java.math.BigDecimal;
import java.util.List;

@SpringBootTest
public class TestTransactionalUpdate {

    @Autowired
    private PedidoService pedidoService;

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private OutboxRepository outboxRepository;

    @Test
    @Transactional
    void testActualizarConTransaccion_Commit_DeberiaPersistir() {
        PedidoRequest request = new PedidoRequest();
        request.setUsuario("test-user");
        request.setEstado(EstadoPedido.PENDIENTE);
        request.setTotal(new BigDecimal("99.99"));

        PedidoResponse creado = pedidoService.crear(request);

        PedidoRequest updRequest = new PedidoRequest();
        updRequest.setUsuario("updated-user");
        updRequest.setEstado(EstadoPedido.CONFIRMADO);
        updRequest.setTotal(new BigDecimal("199.99"));

        PedidoResponse actualizado = pedidoService.actualizar(creado.getId(), updRequest);

        assertThat(actualizado.getEstado()).isEqualTo(EstadoPedido.CONFIRMADO);
        Pedido dbPedido = pedidoRepository.findById(creado.getId()).orElseThrow();
        assertThat(dbPedido.getEstado()).isEqualTo(EstadoPedido.CONFIRMADO);
    }

    @Test
    void testActualizarConRollback_NoDeberiaPersistirNiOutbox() {
        PedidoRequest request = new PedidoRequest();
        request.setUsuario("test-user-rollback");
        request.setEstado(EstadoPedido.PENDIENTE);
        request.setTotal(new BigDecimal("50.00"));

        PedidoResponse creado = pedidoService.crear(request);

        PedidoRequest updRequest = new PedidoRequest();
        updRequest.setUsuario("updated-user-rollback");
        updRequest.setEstado(null);
        updRequest.setTotal(new BigDecimal("50.00"));

        try {
            pedidoService.actualizar(creado.getId(), updRequest);
        } catch (Exception e) {
            // Rollback esperado - la excepción propaga y deshace la transacción
        }

        // 1. El estado anterior debe permanecer (rollback en la base de datos)
        Pedido dbPedido = pedidoRepository.findById(creado.getId()).orElseThrow();
        assertThat(dbPedido.getEstado()).isEqualTo(EstadoPedido.PENDIENTE);

        // 2. No debe haber evento Outbox asociado al rollback
        List<OutboxMessage> outboxRecords = outboxRepository.findByAggregateId(creado.getId());
        assertThat(outboxRecords).isEmpty();
    }
}