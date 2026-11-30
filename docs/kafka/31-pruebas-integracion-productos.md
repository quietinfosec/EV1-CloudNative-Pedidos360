# Pruebas de integración de Productos

## Regresión de línea base

**PASS**: `mvn -B -ntp -Dtest=AuditServiceTest test` con Java 21.0.7 y Spring Boot 3.3.4 en Docker, sobre el módulo `backend/pedidos-kafka-consumer`: 1 prueba, 0 fallos, 0 errores, 0 omitidas. Esta ejecución usó H2 (`jdbc:h2:mem:audit`) y corresponde a la auditoría existente de Pedidos; no acredita la integración de Productos con PostgreSQL o Kafka.

## Consumidor de Productos — resultados ejecutados

**PASS:** `mvn -B test -DproductKafkaPostgresTest=true` con Kafka y PostgreSQL aislados y `product-audit-schema.sql`. Pasaron `ProductKafkaPostgresIntegrationTest` y `AuditServiceTest`; se omitió el opt-in independiente `RealBrokerIntegrationTest`. El contexto Spring se cerró y volvió a iniciar; el grupo reanudó el consumo, avanzó su offset y conservó la primera fila al recibir el duplicado. Se verificaron dos registros en la DLT y el consumo de Pedidos en su propio tópico. No equivale al reinicio de un proceso externo ni al E2E autenticado.

## Outbox de Productos — resultados ejecutados

**PASS:** 11 pruebas (5 unitarias, 5 de integración y 1 de migración), sin fallos, errores ni omisiones. Se usaron contenedores aislados PostgreSQL 16, Kafka 3.9.1 y RabbitMQ 4.2. Los logs `p3-productos-final.log` y `p3-productos-mig.log` se conservaron en `%TEMP%\opencode`.

- Commit y rollback atómicos, UUID estable por destino, orden de reintentos, dos trabajadores concurrentes y migración con backfill.
- Kafka y RabbitMQ topic llegaron a `SENT` mientras RabbitMQ direct quedó `PENDING` tras un envío sin ruta. El reintento de direct entregó el mismo UUID.
- Tras simular aceptación por el transporte y revertir la transacción que marcaba `SENT`, un relé de reemplazo republicó el mismo payload con el mismo UUID. Esto cubre la ventana de doble publicación; no prueba un reinicio de proceso ni una caída física del broker.

## Regresión ampliada de Fase 3.1

**Primer intento: bloqueado antes de ejecutar suites.** El RabbitMQ desechable no superó la comprobación de disponibilidad. Se inició un reintento con otro contenedor aislado y puerto AMQP asignado dinámicamente en loopback. La ejecución secuencial de backend y frontend sigue pendiente de resultados; no se contabiliza el intento inicial como fallo de una suite ni el reintento como aprobado. No se utilizó el RabbitMQ original.

## Criterios de evidencia

| Escenario | Comprobación |
|---|---|
| Commit y rollback | Consultar negocio y Outbox desde una conexión separada; ambos visibles tras commit, ninguno tras rollback. |
| UUID estable | Comparar el UUID persistido con el de todas las publicaciones del mismo evento. |
| Relés concurrentes | Ejecutar dos instancias sobre la misma base aislada y observar reclamos, publicaciones y estados por destino. |
| Caída y recuperación | Fallar un destino aislado; comprobar que el otro avanza, reiniciar el relé y verificar recuperación del pendiente. |
| Doble publicación y reinicio | Reenviar el mismo evento tras reiniciar el consumidor, comprobar avance de offset y una sola fila sin cambios. |
| Payload inválido | Observar la DLT y confirmar que un registro válido posterior en la misma partición alcanza la auditoría. |
| E2E | Ver [recorrido autenticado](30-e2e-negocio.md). |

No ejecutar escenarios de caída contra servicios originales. Una prueba de aplicación en un nuevo contexto no equivale a matar y reiniciar un proceso; indicar qué se reinició en cada evidencia. La independencia de destinos no implica entrega exactamente una vez entre brokers.
