package cl.duoc.pedidos360.productos.outbox;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import cl.duoc.pedidos360.productos.entity.Producto;
import cl.duoc.pedidos360.productos.event.ProductoDomainEvent;
import cl.duoc.pedidos360.productos.event.ProductoEvent;
import cl.duoc.pedidos360.productos.event.ProductoPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxTests {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test void capturaUnEventoConIdentidadCompartidaYDestinosIndependientes() throws Exception {
        OutboxEventRepository repo = mock(OutboxEventRepository.class);
        when(repo.lockAggregate(7L)).thenReturn(Optional.of(new Producto()));
        new OutboxDomainEventListener(repo, mapper, true, "rabbitmq").handle(
                new ProductoDomainEvent("producto.creado", 7L, "A", 2, new BigDecimal("3.00"), null));
        ArgumentCaptor<OutboxEventEntity> rows = ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(repo, times(3)).save(rows.capture());
        List<OutboxEventEntity> events = rows.getAllValues();
        assertEquals(List.of("RABBIT_DIRECT", "RABBIT_TOPIC", "KAFKA"), events.stream().map(OutboxEventEntity::getDestination).toList());
        assertTrue(events.stream().allMatch(e -> e.getEventId().equals(events.get(0).getEventId())));
        assertEquals(events.get(0).getEventId(), mapper.readValue(events.get(0).getPayload(), ProductoEvent.class).getEventId());
        assertTrue(events.stream().allMatch(e -> e.getAggregateId().equals(7L)));
    }

    @Test void entidadConservaLaClaveDelAgregadoParaOrdenar() {
        UUID eventId = UUID.randomUUID();
        OutboxEventEntity row = new OutboxEventEntity(eventId, 99L, "producto.actualizado", "{}", "KAFKA");
        assertEquals(99L, row.getAggregateId());
        assertEquals("PENDING", row.getStatus());
    }

    @Test void falloSerializacionPropagaParaRollback() throws Exception {
        ObjectMapper broken = mock(ObjectMapper.class);
        when(broken.writeValueAsString(any())).thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("error") {});
        OutboxEventRepository repo = mock(OutboxEventRepository.class);
        when(repo.lockAggregate(1L)).thenReturn(Optional.of(new Producto()));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new OutboxDomainEventListener(repo, broken, false, "sqs")
                        .handle(new ProductoDomainEvent("producto.creado", 1L, "A", 1, BigDecimal.ONE, null)));
        assertInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class, failure.getCause());
        verify(repo).lockAggregate(1L);
        verify(repo, never()).save(any());
    }

    @SuppressWarnings("unchecked")
    @Test void kafkaUsaProductoIdComoClaveYEsperaAck() throws Exception {
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        ObjectProvider<KafkaTemplate<String, String>> templates = mock(ObjectProvider.class);
        when(templates.getIfAvailable()).thenReturn(template);
        when(template.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        OutboxRelay relay = new OutboxRelay(mock(OutboxEventRepository.class), mock(ProductoPublisher.class), mapper,
                templates, mock(TransactionTemplate.class), mock(ObjectProvider.class), "productos.eventos", 1);
        ProductoEvent event = new ProductoEvent("producto.creado", 42L, "A", 1, BigDecimal.ONE, null);
        OutboxEventEntity row = new OutboxEventEntity(event.getEventId(), event.getProductoId(), event.getEventType(), mapper.writeValueAsString(event), "KAFKA");
        relay.deliver(row);
        verify(template).send("productos.eventos", "42", row.getPayload());
        when(template.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("no ack")));
        assertThrows(java.util.concurrent.ExecutionException.class, () -> relay.deliver(row));
    }

    @SuppressWarnings("unchecked")
    @Test void rabbitNackNoSeConsideraEntrega() throws Exception {
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        ObjectProvider<RabbitTemplate> rabbits = mock(ObjectProvider.class);
        when(rabbits.getIfAvailable()).thenReturn(rabbit);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "nack"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), any(ProductoEvent.class), any(CorrelationData.class));
        OutboxRelay relay = new OutboxRelay(mock(OutboxEventRepository.class), mock(ProductoPublisher.class), mapper,
                mock(ObjectProvider.class), mock(TransactionTemplate.class), rabbits, "productos.eventos", 1);
        ProductoEvent event = new ProductoEvent("producto.creado", 1L, "A", 1, BigDecimal.ONE, null);
        OutboxEventEntity row = new OutboxEventEntity(event.getEventId(), event.getProductoId(), event.getEventType(), mapper.writeValueAsString(event), "RABBIT_DIRECT");
        assertThrows(IllegalStateException.class, () -> relay.deliver(row));
        assertEquals("PENDING", row.getStatus());
    }
}
