package cl.duoc.pedidos360.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties={"spring.datasource.url=jdbc:h2:mem:audit;DB_CLOSE_DELAY=-1", "spring.datasource.username=sa", "spring.jpa.hibernate.ddl-auto=create-drop"})
class AuditServiceTest {
    @Autowired AuditService service;
    @Autowired AuditRepository repository;
    @Test void duplicateEventHasOneAuditRow() {
        var event = new PedidoEvent(UUID.randomUUID(), LocalDateTime.now(), "CREADO", 1, 1L, "NUEVO", "user", BigDecimal.ONE, "c1");
        service.process(event); service.process(event);
        assertThat(repository.count()).isEqualTo(1);
    }
}
