# Evidencias y matriz de fase 7

Rama `stabilize/kafka-recovery-20261111`; estado al 2026-11-12. Esta fase está **BLOCKED / incompleta** pese a los avances. No se hizo push y los cambios de implementación permanecen sin commit hasta completar revisión y regresiones.

| Criterio | Estado | Evidencia observada |
|---|---|---|
| Commit y rollback en PostgreSQL | PASS parcial | `OutboxPostgresIntegrationTests` pedidos: 2 tests exitosos con PostgreSQL en BD nueva `lab_outbox_tests_20261111_a71f8d`; contexto heredó H2Dialect y envío mock. No prueba productos. |
| Trabajadores concurrentes | PASS parcial | El mismo test usó dos filas y `FOR UPDATE SKIP LOCKED` para pedidos; no prueba concurrencia productos, orden por agregado ni broker. |
| Tests unitarios outbox | PASS parcial | Pedidos 2/2 y productos 4/4, mocks; sin skipped. |
| Pedidos API autenticada→DB→Kafka→auditoría | PASS parcial | 201 en BFF, PostgreSQL, outbox, Kafka key/offset y fila de auditoría; downstream en perfil permisivo y correlationId nulo. Detalle en 13. |
| Productos API→outbox→Kafka | PASS parcial | 201 autenticado BFF y evento Kafka leído por console consumer; falta consumidor y efecto de negocio independiente de productos. |
| Endpoint Kafka inaccesible y recuperación | PASS parcial | Pedido de prueba persistió fila `PENDING`, se reinició proceso con endpoint válido y pasó a `DELIVERED`, mismo UUID y key. No se detuvo el broker. |
| Caída exacta después de commit antes del primer envío | BLOCKED | No se ejecutó; bloqueo/fallo simulado ocurrió durante envío. |
| Migraciones versionadas | FAIL para requisito operativo completo | Hay SQL manuales versionados, no hay motor ni historial automático, ni estrategia probada de despliegue existente. |
| Entregas Rabbit/SQS independientes y confirmadas | BLOCKED | E2E mostró Rabbit direct/topic marcados entregados; no se ha probado retorno unroutable tras agregar callback ni SQS real. |
| Orden por agregado y deduplicación de consumidores | FAIL | Relés pueden adelantar eventos en retry/concurrencia; Kafka Streams no deduplica. |
| Suites completas posteriores a cambios | BLOCKED | BFF 22/22, RabbitMQ admin 28/28, analytics 2 aprobadas/1 omitida, consumer 1 aprobada/1 omitida y frontend 9/9; no se ejecutaron las suites completas de pedidos y productos con cambios outbox. |
| Reintentos, DLT, apagado/reinicio broker | BLOCKED | Solo recuperación tras endpoint inaccesible, sin apagar broker compartido. |
| correlationId | BLOCKED | Campo real `null`; no se implementó propagación HTTP. |

Comandos de solo lectura de evidencia:

```powershell
docker compose exec -T postgres psql -U dbadmin -d lab_outbox_20261111 -c 'select id,event_id,destination,status from pedidos_outbox order by id'
docker compose exec -T postgres psql -U dbadmin -d lab_outbox_20261111 -c 'select id,event_id,destination,status from producto_outbox_events order by id'
docker compose exec -T postgres psql -U dbadmin -d lab_outbox_20261111 -c 'select event_id,pedido_id from consumer_event_audit'
docker compose exec -T postgres psql -U dbadmin -d lab_outbox_recovery_20261111 -c 'select id,event_id,destination,status,attempts from pedidos_outbox order by id'
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --group lab-outbox-audit-20261111
```

Los recursos de laboratorio se conservan; no se deben borrar ni utilizar para producción. Las rutas de logs de procesos son temporales del harness y pueden no sobrevivir al reinicio. Informes `target/surefire-reports` son artefactos locales no versionados. Los resultados históricos de fase anterior están separados en 08 y 11.
