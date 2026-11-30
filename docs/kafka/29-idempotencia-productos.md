# Idempotencia de Productos

La entrega Kafka es **al menos una vez**. El registro de auditoría debe ser a la vez el efecto y el marcador de deduplicación: una restricción única por identidad lógica del consumidor y `eventId` evita que dos entregas creen dos filas. La identidad lógica no debe cambiar al reiniciar ni sólo por cambiar el grupo para reproducir eventos.

```mermaid
sequenceDiagram
    participant K as Kafka
    participant C as Consumidor
    participant D as PostgreSQL
    K->>C: Evento con eventId estable
    C->>D: Insertar auditoría en transacción
    D-->>C: Commit
    C-->>K: Confirmar offset
    Note over K,D: Si el proceso cae entre ambos commits, la redelivery no debe cambiar la fila
```

Para comprobarlo, reenviar el mismo cuerpo y la misma clave a un offset posterior tras reiniciar el consumidor. Verificar que el offset confirmado avanza y que la fila original (incluido `processedAt`) no cambia. Una prueba que sólo comprueba que el registro sigue presente, sin demostrar avance del offset, no acredita consumo del duplicado.
