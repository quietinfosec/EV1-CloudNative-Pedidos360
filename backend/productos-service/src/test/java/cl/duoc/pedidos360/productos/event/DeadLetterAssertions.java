package cl.duoc.pedidos360.productos.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.springframework.amqp.core.Message;

final class DeadLetterAssertions {

	private DeadLetterAssertions() {
	}

	static void assertRejected(Message sent, Message dead, String queue, String dlq, String exchange, String routingKey) {
		assertThat(dead).isNotNull();
		assertThat(dead.getBody()).isEqualTo(sent.getBody());
		assertThat(sent.getMessageProperties().getMessageId()).isNotBlank();
		assertThat(dead.getMessageProperties().getMessageId()).isEqualTo(sent.getMessageProperties().getMessageId());
		Object header = dead.getMessageProperties().getHeaders().get("x-death");
		assertThat(header).isInstanceOf(List.class);
		List<?> deaths = (List<?>) header;
		assertThat(deaths).hasSize(1);
		Map<?, ?> death = (Map<?, ?>) deaths.get(0);
		assertThat(death.get("reason").toString()).isEqualTo("rejected");
		assertThat(death.get("queue").toString()).isEqualTo(queue);
		assertThat(death.get("exchange").toString()).isEqualTo(exchange);
		assertThat(((Number) death.get("count")).longValue()).isEqualTo(1L);
		List<?> keys = (List<?>) death.get("routing-keys");
		assertThat(keys.stream().map(Object::toString).toList()).containsExactly(routingKey);
		System.out.printf("DLQ_RETRY_EVIDENCE queue=%s dlq=%s exchange=%s key=%s eventId=%s body_identical=true reason=rejected count=1%n",
				queue, dlq, exchange, routingKey,
				dead.getMessageProperties().getMessageId());
	}
}
