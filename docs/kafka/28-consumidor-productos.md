# Consumidor Kafka de Productos

## Línea base

Rama `stabilize/kafka-recovery-20261111`, HEAD inicial `f2523be`, árbol limpio. El productor de Productos ya define el contrato `ProductoEvent` (versión 1): `eventId`, `eventType`, `eventVersion`, `occurredAt` (fecha/hora local), `productoId`, `nombre`, `stock`, `precio` y `correlationId`. Los tipos existentes son `producto.creado`, `producto.actualizado` y `producto.stock.actualizado`. El listener AMQP existente no es un consumidor Kafka; se mantiene separado.

```mermaid
flowchart LR
  BFF --> Productos
  Productos -->|transacción local| DB[(Productos y outbox)]
  DB --> Relay
  Relay --> Kafka
  Kafka --> Listener[Consumidor tipado]
  Listener --> Audit[(Auditoría PostgreSQL)]
```

En `backend/pedidos-kafka-consumer`, `ProductoListener` recibe el DTO tipado `ProductoEvent` y delega en `ProductoAuditService`. El efecto de Kafka es auditar el evento, no volver a operar sobre el inventario.

| Propiedad | Valor por defecto |
|---|---|
| `consumer.kafka.product.enabled` | `false` |
| `consumer.kafka.product.topic` | `productos.eventos` |
| `consumer.kafka.product.group-id` | `productos-audit-consumer` |
| `consumer.kafka.product.consumer-name` | `productos-audit` (identidad persistente, independiente del grupo) |

Antes de habilitarlo, aplicar `backend/pedidos-kafka-consumer/src/main/resources/product-audit-schema.sql` a la base PostgreSQL dedicada a auditoría. La tabla `product_event_audit` conserva los identificadores del evento y del producto, correlación, tiempos, resultado `PROCESSED` y metadatos de Kafka; no almacena nombre, stock ni precio. El offset del registro válido se confirma después del commit de PostgreSQL. Los registros inválidos se envían a `<topic>.DLT` y no se confirma su recuperación si falla la publicación.

 El módulo de auditoría de Pedidos ya usa la clave primaria del evento como protección contra concurrencia; Productos requiere una clave que incluya la identidad lógica del consumidor. Los datos de catálogo innecesarios para auditoría no deben duplicarse en la tabla.
