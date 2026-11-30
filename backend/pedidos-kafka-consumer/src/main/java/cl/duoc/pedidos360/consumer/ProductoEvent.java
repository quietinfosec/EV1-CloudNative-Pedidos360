package cl.duoc.pedidos360.consumer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ProductoEvent(
        @NotNull UUID eventId,
        @NotNull @Pattern(regexp="producto\\.(creado|actualizado|stock\\.actualizado)") String eventType,
        @NotNull @Min(1) @Max(1) Integer eventVersion,
        @NotNull LocalDateTime occurredAt,
        @NotNull @Positive Long productoId,
        @NotBlank @Size(max=100) String nombre,
        @NotNull @Min(0) Integer stock,
        @NotNull @DecimalMin("0.0") BigDecimal precio,
        @Size(max=200) @Pattern(regexp="[a-zA-Z0-9._:-]*") String correlationId) { }
