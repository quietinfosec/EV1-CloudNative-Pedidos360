package cl.duoc.pedidos360.pedidos.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.EnabledIf;

import com.rabbitmq.client.Channel;

import cl.duoc.pedidos360.pedidos.config.RabbitMQConfig;

/** Checks topic routing and broker dead lettering with a test-only manual NACK listener. */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIf("#{environment.getProperty('messaging.provider','rabbitmq') == 'rabbitmq'}")
class PedidoDlqIntegrationTests {

	@Autowired
	private RabbitTemplate rabbitTemplate;

	@Autowired
	private AmqpAdmin amqpAdmin;

	@Autowired
	private RabbitListenerEndpointRegistry registry;

	private SimpleMessageListenerContainer listenerContainer;

	@BeforeEach
	void setUp() throws InterruptedException {
		listenerContainer = (SimpleMessageListenerContainer)
				registry.getListenerContainer("pedidos-dlq-test-listener");
		listenerContainer.stop();
		amqpAdmin.purgeQueue(RabbitMQConfig.PEDIDOS_COLA, false);
		amqpAdmin.purgeQueue(RabbitMQConfig.PEDIDOS_COLA_DLQ, false);
		amqpAdmin.purgeQueue(RabbitMQConfig.AUDITORIA_COLA, false);
		listenerContainer.start();
		waitForConsumer(listenerContainer);
	}

	@AfterEach
	void tearDown() {
		listenerContainer.stop();
		amqpAdmin.purgeQueue(RabbitMQConfig.PEDIDOS_COLA, false);
		amqpAdmin.purgeQueue(RabbitMQConfig.PEDIDOS_COLA_DLQ, false);
		amqpAdmin.purgeQueue(RabbitMQConfig.AUDITORIA_COLA, false);
	}

	@Test
	void shouldDeadLetterRejectedMessageOnObjetivoQueue() {
		PedidoEvent event = new PedidoEvent(null, 9009L, "ERROR", "usuario-dlq", new BigDecimal("1"), "corr-dlq");

		String routingKey = RabbitMQConfig.topicRoutingKey(RabbitMQConfig.PEDIDO_CREADO);
		Message sent = rabbitTemplate.getMessageConverter().toMessage(event, new MessageProperties());
		sent.getMessageProperties().setMessageId(event.getEventId().toString());
		rabbitTemplate.send(RabbitMQConfig.TOPIC_EXCHANGE_NAME, routingKey, sent);

		Message deadLetter = rabbitTemplate.receive(RabbitMQConfig.PEDIDOS_COLA_DLQ, 10000);
		DeadLetterAssertions.assertRejected(sent, deadLetter, RabbitMQConfig.PEDIDOS_COLA,
				RabbitMQConfig.PEDIDOS_COLA_DLQ,
				RabbitMQConfig.TOPIC_EXCHANGE_NAME, routingKey);
		assertThat(messageCount(RabbitMQConfig.PEDIDOS_COLA)).isZero();
		assertThat(messageCount(RabbitMQConfig.PEDIDOS_COLA_DLQ)).isZero();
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

	@TestConfiguration
	static class FailingConsumerConfig {

		@Bean
		FailingPedidosConsumer failingPedidosConsumer() {
			return new FailingPedidosConsumer();
		}
	}

	static class FailingPedidosConsumer {

		@RabbitListener(id = "pedidos-dlq-test-listener", queues = RabbitMQConfig.PEDIDOS_COLA)
		public void consume(PedidoEvent event, Message message, Channel channel) throws IOException {
			channel.basicNack(message.getMessageProperties().getDeliveryTag(), false, false);
		}
	}

}
