package cl.duoc.pedidos360.consumer;

import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="consumer.kafka.enabled", havingValue="true")
public class PedidoListener {
    private static final Logger log = LoggerFactory.getLogger(PedidoListener.class);
    private final Validator validator;
    private final AuditService service;
    public PedidoListener(Validator validator, AuditService service) { this.validator=validator; this.service=service; }
    @KafkaListener(topics="${consumer.kafka.topic}")
    public void receive(PedidoEvent event) {
        try {
            if (event == null) throw new PermanentEventException("Evento nulo");
            if (event.correlationId() != null) MDC.put("correlationId", event.correlationId().replaceAll("[\\p{Cntrl}]", "_"));
            var violations=validator.validate(event);
            if (!violations.isEmpty()) throw new PermanentEventException("Evento inválido: falla de validación");
            service.process(event);
            log.info("Evento auditado eventId={} correlationId={}", event.eventId(), MDC.get("correlationId"));
        } finally { MDC.remove("correlationId"); }
    }
}
