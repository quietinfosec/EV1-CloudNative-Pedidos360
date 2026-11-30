package cl.duoc.pedidos360.pedidos.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Publicacion best-effort: no sustituye un outbox transaccional. */
@Component
@ConditionalOnProperty(name = "messaging.kafka.enabled", havingValue = "true")
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("'${messaging.outbox.enabled:false}' == 'false'")
public class PedidoKafkaEventListener {

	private static final Logger log = LoggerFactory.getLogger(PedidoKafkaEventListener.class);
	private final KafkaTemplate<String, String> kafka;
	private final ObjectMapper mapper;
	private final String topic;

	public PedidoKafkaEventListener(KafkaTemplate<String, String> kafka, ObjectMapper mapper,
			@Value("${messaging.kafka.topic:pedidos.eventos}") String topic) {
		this.kafka = kafka;
		this.mapper = mapper;
		this.topic = topic;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void handle(PedidoDomainEvent domainEvent) {
		PedidoEvent event = new PedidoEvent(domainEvent.getEventType(), domainEvent.getPedidoId(),
				domainEvent.getEstado(), domainEvent.getUsuarioId(), domainEvent.getTotal(), domainEvent.getCorrelationId());
		event.setEventId(domainEvent.getEventId());
		event.setOccurredAt(domainEvent.getOccurredAt());
		try {
			String json = mapper.writeValueAsString(event);
			kafka.send(topic, event.getPedidoId().toString(), json).whenComplete((result, error) -> {
				if (error != null) {
					log.error("Fallo publicacion Kafka eventId={} pedidoId={} topic={}", event.getEventId(), event.getPedidoId(), topic, error);
				} else {
					log.info("Evento Kafka publicado eventId={} eventType={} pedidoId={} topic={}", event.getEventId(), event.getEventType(), event.getPedidoId(), topic);
				}
			});
		} catch (JsonProcessingException | RuntimeException error) {
			log.error("Fallo publicacion Kafka eventId={} pedidoId={} topic={}", event.getEventId(), event.getPedidoId(), topic, error);
		}
	}
}
