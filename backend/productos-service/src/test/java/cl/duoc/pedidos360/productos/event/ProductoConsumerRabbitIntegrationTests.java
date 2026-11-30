package cl.duoc.pedidos360.productos.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.listener.MessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.retry.RetryCallback;
import org.springframework.retry.RetryContext;
import org.springframework.retry.RetryListener;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.EnabledIf;

import com.fasterxml.jackson.databind.JsonNode;
import com.rabbitmq.client.Channel;
import com.fasterxml.jackson.databind.ObjectMapper;

import cl.duoc.pedidos360.productos.config.RabbitMQConfig;

@SpringBootTest
@ActiveProfiles("local")
@EnabledIf("#{environment.getProperty('messaging.provider','rabbitmq') == 'rabbitmq'}")
class ProductoConsumerRabbitIntegrationTests {

	@Autowired
	private RabbitTemplate rabbitTemplate;

	@Autowired
	private AmqpAdmin amqpAdmin;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private RabbitListenerEndpointRegistry registry;

	@SpyBean
	private ProductoEventConsumer consumer;

	@Autowired
	private RetryTemplate rabbitRetryTemplate;

	private MessageListenerContainer listenerContainer;

	@BeforeEach
	void setUp() throws InterruptedException {
		listenerContainer = registry.getListenerContainer("productos-eventos-listener");
		listenerContainer.stop();
		amqpAdmin.purgeQueue(RabbitMQConfig.PRODUCTOS_EVENTOS_QUEUE, false);
		amqpAdmin.purgeQueue(RabbitMQConfig.PRODUCTOS_EVENTOS_DLQ, false);
		reset(consumer);
		listenerContainer.start();
		waitForConsumer((SimpleMessageListenerContainer) listenerContainer);
	}

	@AfterEach
	void tearDown() {
		listenerContainer.stop();
		amqpAdmin.purgeQueue(RabbitMQConfig.PRODUCTOS_EVENTOS_QUEUE, false);
		amqpAdmin.purgeQueue(RabbitMQConfig.PRODUCTOS_EVENTOS_DLQ, false);
	}

	@Test
	void shouldConsumeValidProductoEventWithoutDeadLettering() throws Exception {
		ProductoEvent event = validEvent();

		rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.PRODUCTO_CREADO, event);

		verify(consumer, timeout(5000).times(1)).consumeEvento(argThat(received -> received.getEventId().equals(event.getEventId())), any(Message.class), any(Channel.class));
		assertThat(messageCount(RabbitMQConfig.PRODUCTOS_EVENTOS_QUEUE)).isZero();
		assertThat(messageCount(RabbitMQConfig.PRODUCTOS_EVENTOS_DLQ)).isZero();
	}

	@Test
	@DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
	void shouldDeadLetterInvalidProductoEventAfterRetries() throws Exception {
		ProductoEvent event = validEvent();
		event.setEventType("");

		Message sent = rabbitTemplate.getMessageConverter().toMessage(event, new MessageProperties());
		sent.getMessageProperties().setMessageId(event.getEventId().toString());
		var failures = new CopyOnWriteArrayList<Long>();
		RetryListener timing = new RetryListener() {
			@Override
			public <T, E extends Throwable> void onError(RetryContext context, RetryCallback<T, E> callback,
					Throwable throwable) {
				failures.add(System.nanoTime());
			}
		};
		rabbitRetryTemplate.registerListener(timing);
		rabbitTemplate.send(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.PRODUCTO_CREADO, sent);
		Message deadLetter = rabbitTemplate.receive(RabbitMQConfig.PRODUCTOS_EVENTOS_DLQ, 5000);
		verify(consumer, timeout(5000).times(1)).consumeEvento(argThat(received -> received.getEventId().equals(event.getEventId())), any(Message.class), any(Channel.class));
		DeadLetterAssertions.assertRejected(sent, deadLetter, RabbitMQConfig.PRODUCTOS_EVENTOS_QUEUE,
				RabbitMQConfig.PRODUCTOS_EVENTOS_DLQ,
				RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.PRODUCTO_CREADO);
		assertThat(messageCount(RabbitMQConfig.PRODUCTOS_EVENTOS_QUEUE)).isZero();
		assertThat(messageCount(RabbitMQConfig.PRODUCTOS_EVENTOS_DLQ)).isZero();
		assertThat(failures).hasSize(3);
		long firstMs = TimeUnit.NANOSECONDS.toMillis(failures.get(1) - failures.get(0));
		long secondMs = TimeUnit.NANOSECONDS.toMillis(failures.get(2) - failures.get(1));
		assertThat(firstMs).isBetween(490L, 2000L);
		assertThat(secondMs).isBetween(490L, 2000L);
		System.out.printf("DLQ_RETRY_EVIDENCE eventId=%s attempts=3 intervals_ms=%d,%d%n",
				event.getEventId(), firstMs, secondMs);

		JsonNode payload = objectMapper.readTree(deadLetter.getBody());
		assertThat(payload.get("eventId").asText()).isEqualTo(event.getEventId().toString());
		assertThat(payload.get("eventType").asText()).isEmpty();
	}

	private ProductoEvent validEvent() {
		return new ProductoEvent(
				RabbitMQConfig.PRODUCTO_CREADO,
				2001L,
				"Teclado",
				25,
				new BigDecimal("49990"),
				null
		);
	}

	private int messageCount(String queueName) {
		Properties properties = amqpAdmin.getQueueProperties(queueName);
		return (Integer) properties.get("QUEUE_MESSAGE_COUNT");
	}

	private void waitForConsumer(SimpleMessageListenerContainer container) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 5000;
		while (container.getActiveConsumerCount() == 0 && System.currentTimeMillis() < deadline) {
			Thread.sleep(50);
		}
		assertThat(container.getActiveConsumerCount()).isGreaterThan(0);
	}

}
