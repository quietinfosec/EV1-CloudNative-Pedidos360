# Outbox transaccional — avance de fase 7

**Estado: IMPLEMENTACIÓN PARCIAL, no habilitar en producción.** Los módulos pedidos y productos incluyen rutas opt-in de captura en transacción y relé. No se declara completada la fase ni exactamente una vez entre PostgreSQL y brokers.

```mermaid
flowchart LR
 S[Servicio transaccional] --> DB[(Agregado + filas outbox por destino)]
 DB -->|lock y retry| W[Relé]
 W -->|confirm| R[Rabbit directo/topic]
 W -->|respuesta| Q[SQS]
 W -->|ACK| K[Kafka]
```

- Pedidos: `messaging.outbox.enabled=true`; Kafka adicional `KAFKA_PUBLISH_ENABLED=true`. Por defecto outbox apagado conserva ruta previa. `OutboxCapture` escucha síncronamente con `Propagation.MANDATORY`; el servicio conserva el ID de evento. Una fila por destino: `rabbit-direct`, `rabbit-topic`, `sqs` o `kafka`; retry fijo configurable. `FOR UPDATE SKIP LOCKED` mantiene bloqueo durante el envío.
- Productos: `productos.outbox.enabled=true`, `productos.outbox.kafka.enabled=true`; listener legado deshabilitado cuando se habilita outbox. Tres destinos independientes para Rabbit y Kafka; SQS usa puerto existente. Una fila por destino, bloqueo pesimista, backoff exponencial, un registro por sondeo.
- Migraciones SQL **manuales versionadas**, sin historial Flyway automático: `backend/pedidos-service/src/main/resources/db/migration/manual/V1__pedidos_outbox.sql`, `backend/productos-service/src/main/resources/db/productos/V1__producto_outbox.sql`. Aplicar únicamente a base de prueba o despliegue aprobado; `ddl-auto=update` puede crear tablas fuera de migraciones, controlar explícitamente.
- Rabbit pide confirms y returns, Kafka espera future, SQS espera respuesta. `eventId` y payload se preservan entre destinos/reintentos. Tras ACK y antes del commit SQL puede haber duplicado. Los consumidores deben deduplicar por evento y destino.

## Bloqueos y riesgos

- No hay garantía de orden por agregado entre filas pendientes, ni frente a workers concurrentes: una actualización puede adelantar una creación. No habilitar para dependencias de orden sin resolver y probar.
- Los topics/configuración final de Kafka y URLs de SQS se resuelven al enviar, no se congelan con cada entrega; cambios de configuración pueden redirigir pendientes. No cambiar destinos con cola pendiente.
- Confirmaciones Rabbit deben estar habilitadas en pedidos con `spring.rabbitmq.publisher-confirm-type=correlated` y `spring.rabbitmq.publisher-returns=true`; se añadió returns callback pero falta prueba real de mensaje no enrutable tras ese cambio.
- Reintento fijo en pedidos; consumidor analytics existente no deduplica. No existe sistema automático de migraciones; idempotencia para todos los consumers y backoff configurables en productos incompletos.
- Hay una ventana timeout Kafka donde un envío tardío puede confirmarse después de revertir/reenviar: at-least-once, no exactly-once. La confirmación del broker no garantiza el procesamiento por consumidor.

Ver [13-integracion-e2e.md](13-integracion-e2e.md) y [14-evidencias-outbox.md](14-evidencias-outbox.md).