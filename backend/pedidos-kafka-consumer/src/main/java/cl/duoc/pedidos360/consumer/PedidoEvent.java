package cl.duoc.pedidos360.consumer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import jakarta.validation.constraints.*;

public record PedidoEvent(@NotNull UUID eventId, @NotNull LocalDateTime occurredAt,
        @NotBlank @Size(max=100) String eventType, @NotNull @Min(1) @Max(1) Integer eventVersion, @NotNull @Positive Long pedidoId,
        @NotBlank @Size(max=100) String estado, @Size(max=200) String usuarioId,
        @DecimalMin("0.0") BigDecimal total, @Size(max=200) @Pattern(regexp="[a-zA-Z0-9._:-]*") String correlationId) { }
