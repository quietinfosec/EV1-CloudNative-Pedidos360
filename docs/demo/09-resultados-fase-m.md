# Fase 5B.13M — resultados

- [Idempotencia y evidencia SQL](06-idempotencia-persistente.md).
- [Prueba Spring AMQP](07-integracion-spring-rabbitmq.md).
- [Nodo 2](08-diagnostico-nodo2.md): mapping diagnosticado, no aplicado; failover no probado.

**PASS** replay persistente de ambos consumidores; **PARTIAL** suite extendida por timeout en auditorías de actualización. **PASS** Spring AMQP aislado en nodo 1; **NO PROBADO** los listeners de negocio, sus reintentos y failover. La conexión Spring al mapping del nodo 2 falló con EOF.

Los cuatro contenedores del ensayo `pedidos360-phase3-b78b50df` quedaron detenidos. `docker compose ls` confirmó cinco proyectos previos activos: base, Kafka HA, Kafka ZooKeeper, Kafka carga y RabbitMQ académico. Sin operaciones AWS ni cambios a RabbitMQ original. No se borraron volúmenes.
