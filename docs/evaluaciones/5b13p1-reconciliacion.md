# Reconciliación 5B.13P.1 — 30 de noviembre de 2026

Base auditada: `ddf24df70203333c6ee36d31c90c47adca0bfe4f`. Revisión de artefactos, sin nuevas ejecuciones de pruebas.

| Clase (XML en `backend/<módulo>/target/surefire-reports`) | Casos aprobados | Fallos / errores / omitidos | Tiempo (s) | Hora local del archivo |
|---|---:|---|---:|---|
| TestTransactionalUpdate | 2 | 0 / 0 / 0 | 11.393 | 01:27:38 |
| PedidoServiceRabbitIntegrationTests | 4 | 0 / 0 / 0 | 4.639 | 01:53:41 |
| PedidoConsumerRabbitIntegrationTests | 2 | 0 / 0 / 0 | 16.136 | 01:53:37 |
| ProductoServiceRabbitIntegrationTests | 4 | 0 / 0 / 0 | 3.378 | 01:54:11 |
| ProductoConsumerRabbitIntegrationTests | 2 | 0 / 0 / 0 | 18.190 | 01:54:07 |

Los 12 casos AMQP corresponden a `-Business` a las 04:53 UTC: RabbitMQ académico `rabbit-node1`, Windows `127.0.0.1:18687`, vhost desechable `demo.business.f8779bf03b264bbdb56d9184c7838580` configurado por `SPRING_RABBITMQ_VIRTUAL_HOST`. La guarda confirmó identidad del contenedor sin cambios y eliminación del vhost. `/academico` pertenece a ejecuciones directas anteriores y al ensayo sintético; no es el vhost del lote de 12 y no debe usarse para repetir suites que purgan colas. Los dos casos H2 corresponden a otra ejecución.

**Transacción PARTIAL.** Los dos casos H2 están verdes, pero el supuesto commit lee dentro de la transacción del test, revertida por defecto. El caso `estado=null` no exige excepción: el servicio ignora el estado nulo y puede persistir el nuevo usuario sin cambiar `PENDIENTE`. La consulta de Outbox vacía no demuestra atomicidad con captura habilitada. El servicio real es inyectado por Spring; el test no comprueba explícitamente el proxy. Por separado, los casos AMQP de creación fuerzan excepción en una transacción exterior y verifican que no queda la entidad ni se recibe el evento en la cola observada. No prueban rollback de actualización con Outbox habilitado ni PostgreSQL real.

| DLQ | Trayecto | Estado |
|---|---|---|
| Eventos Pedidos | `pedidos360.direct.exchange` / `pedido.creado` → `pedidos.eventos.queue` → `pedidos.eventos.dlq` | PARTIAL: listener real con `@SpyBean`, eventId y eventType comprobados, `x-death` presente; no se valida cuerpo íntegro ni detalle de rechazo. |
| Eventos Productos | `pedidos360.direct.exchange` / `producto.creado` → `productos.eventos.queue` → `productos.eventos.dlq` | PARTIAL: mismo alcance. |
| Dominio Pedidos | `pedidos360.topic.exchange` / `pedidos.pedido.creado` → `pedidos360.pedidos.cola` → `pedidos360.pedidos.dlq` | NO PROBADO por la clase específica en la ejecución auditada. |
| Dominio Productos | `pedidos360.topic.exchange` / `productos.producto.creado` → `pedidos360.productos.cola` → `pedidos360.productos.dlq` | NO PROBADO: sin XML de `ProductoDlqIntegrationTests`; listener de prueba hace NACK directo sin requeue; el código solo exige llegada, `x-death` y conteos, no igualdad de payload/eventId. |

Productores reales y consumidores reales se prueban por separado (los casos de consumidor publican fixtures por `RabbitTemplate`). ACK/NACK de negocio: evidencia indirecta del efecto, no captura de las llamadas de canal. Publisher confirms de negocio y retry medido: NO PROBADO. El handler usa tres **intentos totales**, con pausa fija de 500 ms entre intentos fallidos; NACK sin requeue al agotar. Los tiempos Surefire no son medición de backoff.

## Guion de ocho minutos

| Tiempo | Qué mostrar y decir |
|---|---|
| 0:00–1:00 | Angular → BFF → Pedidos/Productos Spring. PostgreSQL registra el estado; Kafka y RabbitMQ son rutas distintas. Mostrar diagrama y rama local. |
| 1:00–2:00 | KRaft: tres procesos combinados broker/controlador. ZooKeeper: tres ZooKeeper más tres brokers separados. Mostrar capturas de CLI archivadas de ambos laboratorios, con 3 particiones y RF3 en los dos tópicos de negocio; ISR=3 en estado sano, contrastar failover histórico y broker base RF1. |
| 2:00–3:00 | Kafka: relacionar evento, grupo, offsets confirmados/finales y lag. Mostrar DLT documentada para entrada inválida, no confundir con DLQ AMQP. Mostrar Kafka Admin histórico y sus permisos. |
| 3:00–4:00 | PostgreSQL y Outbox: escritura y captura transaccional cuando está habilitada, relé posterior y auditoría SQL. Mostrar evidencia histórica y distinguir la cobertura parcial de H2. |
| 4:00–5:00 | Replay: `eventId` es dato, no garantía. En auditoría de Productos, la clave única `(consumer_name, event_id)` y `ON CONFLICT DO NOTHING` preservan la primera fila; `correlationId` sirve para trazabilidad. |
| 5:00–6:00 | RabbitMQ académico: mostrar el registro de guarda y Surefire. Explicar publicadores, listeners, ACK/NACK, retry de aplicación y DLQ. Señalar las cuatro rutas y qué falta probar. |
| 6:00–7:00 | JWT local con JWKS sintético; Angular con pruebas y builds locales. Mostrar evidencias sin tokens. No afirmar login Cognito real ni Angular cloud. |
| 7:00–8:00 | Cierre: pruebas locales frente a requisitos cloud; indicar pendientes de Gateway, login, JPA/RDS, Compose cloud y evidencia de dos miembros RabbitMQ. |

### Comandos de demostración de solo lectura

Usar únicamente si el laboratorio correspondiente ya existe y está autorizado. Si no, presentar los resultados archivados. No iniciar ni mutar clústeres para la exposición.

```powershell
git rev-parse --short HEAD
git show --stat ddf24df
docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --describe --topic pedidos.eventos
docker compose -f docker-compose.kafka-zk.yml exec -T broker1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server broker1:9092 --describe --topic productos.eventos
```

Referencias: [KRaft](../kafka/15-cluster-ha.md), [ZooKeeper](../kafka/16-kafka-zookeeper-vs-kraft.md), [failover](../kafka/17-replicacion-failover.md), [Kafka Admin](../kafka/21-kafka-admin-service.md), [E2E Kafka](../kafka/30-e2e-negocio.md), [replay](../kafka/29-idempotencia-productos.md), [carga y lag](../kafka/evidencia-fase4/README.md), [DLT](../kafka/36-resiliencia-dlt.md), JWT (referencia no incluida), Angular (referencia no incluida).
