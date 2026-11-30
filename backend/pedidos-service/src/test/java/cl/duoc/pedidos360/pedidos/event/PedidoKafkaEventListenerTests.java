package cl.duoc.pedidos360.pedidos.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fasterxml.jackson.databind.ObjectMapper;

class PedidoKafkaEventListenerTests {

	@Test
	void publicaJsonTipadoConKeyPedidoId() throws Exception {
		@SuppressWarnings("unchecked") KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
		when(kafka.send(eq("pedidos.eventos"), eq("42"), anyString()))
				.thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
		ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
		PedidoKafkaEventListener listener = new PedidoKafkaEventListener(kafka, mapper, "pedidos.eventos");
		PedidoDomainEvent domain = new PedidoDomainEvent("pedido.creado", 42L, "PENDIENTE", "cliente", new BigDecimal("12.50"), null);
		listener.handle(domain);
		ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
		verify(kafka).send(eq("pedidos.eventos"), eq("42"), json.capture());
		PedidoEvent event = mapper.readValue(json.getValue(), PedidoEvent.class);
		assertThat(event.getPedidoId()).isEqualTo(42L);
		assertThat(event.getEventType()).isEqualTo("pedido.creado");
		assertThat(event.getEventId()).isEqualTo(domain.getEventId());
		assertThat(event.getTotal()).isEqualByComparingTo("12.50");
	}

	@Test
	void falloKafkaNoImpidePublicarEnProveedorExistente() {
		@SuppressWarnings("unchecked") KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
		when(kafka.send(anyString(), anyString(), anyString())).thenThrow(new IllegalStateException("Kafka no disponible"));
		cl.duoc.pedidos360.pedidos.messaging.EventPublisher publisher = mock(cl.duoc.pedidos360.pedidos.messaging.EventPublisher.class);
		PedidoDomainEvent domain = new PedidoDomainEvent("pedido.creado", 42L, "PENDIENTE", "cliente", BigDecimal.ONE, null);
		new PedidoKafkaEventListener(kafka, new ObjectMapper().findAndRegisterModules(), "pedidos.eventos").handle(domain);
		new PedidoDomainEventListener(publisher).handle(domain);
		ArgumentCaptor<PedidoEvent> event = ArgumentCaptor.forClass(PedidoEvent.class);
		verify(publisher).publish(eq("pedido.creado"), event.capture());
		assertThat(event.getValue().getEventId()).isEqualTo(domain.getEventId());
	}

	@Test
	void optInYAfterCommit() throws Exception {
		ApplicationContextRunner runner = new ApplicationContextRunner()
				.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
				.withBean(KafkaTemplate.class, () -> mock(KafkaTemplate.class))
				.withUserConfiguration(PedidoKafkaEventListener.class);
		runner.run(context -> assertThat(context).doesNotHaveBean(PedidoKafkaEventListener.class));
		runner.withPropertyValues("messaging.kafka.enabled=true")
				.run(context -> assertThat(context).hasSingleBean(PedidoKafkaEventListener.class));
		TransactionalEventListener annotation = PedidoKafkaEventListener.class.getMethod("handle", PedidoDomainEvent.class)
				.getAnnotation(TransactionalEventListener.class);
		assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
		assertThat(annotation.fallbackExecution()).isFalse();
	}
}
