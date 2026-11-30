# Ensayo local 5B.13K — PARTIAL

29 de noviembre de 2026, alrededor de 22:28 UTC−03; base `39ce00f`. Extractos de resultados de terminal, no capturas históricas.

| Escenario | Comando y resultado observado | Estado / límite |
|---|---|---|
| Inventario | `docker context show`, `docker compose ls`, `docker ps`, `docker volume ls`, `docker network ls`, `docker info`: desktop-linux, 8 CPU, 16.604.844.032 bytes. Proyectos existentes: base (7), KRaft HA (4), carga (1), ZooKeeper (7), académico RabbitMQ (2). | PASS inventario, no salud funcional de todos. |
| ZooKeeper | `docker exec pedidos360-kafka-zk-broker1-1 zookeeper-shell zk1:2181 ls /brokers/ids` → `SyncConnected`, `[1, 2, 3]`; tres zk y tres brokers healthy en Docker. | PASS registro; no se probó failover nuevo ni quorum bajo fallo. |
| Topics y UI | En el mismo contenedor, `kafka-topics --bootstrap-server broker1:9092 --describe --topic <topic>`: `pedidos.eventos` y `productos.eventos` tienen 3 particiones, RF3 e ISR de 3 en cada partición. Líderes por partición 0/1/2: pedidos 1/2/3, productos 2/3/1. `curl.exe` a `127.0.0.1:19185/` → 200. | PASS metadatos y HTTP; navegación y creación en UI NO PROBADO. La imagen usa CLI en PATH, no `/opt/kafka/bin/*.sh`. |
| Kafka sintético | En broker1: `kafka-topics --create --bootstrap-server broker1:9092 --topic lab.ep56.96c04950 --partitions 3 --replication-factor 3`; `kafka-console-producer` con mismo bootstrap/topic y `--producer-property acks=all` publicó `synthetic-ep56`; `kafka-console-consumer --from-beginning --max-messages 1 --timeout-ms 12000`, grupo igual al topic, devolvió el mensaje. `kafka-consumer-groups --describe --group lab.ep56.96c04950` confirmó offsets actual/final 1/1, 0/0 y 0/0; lag 0 registros y sin miembros activos. | PASS flujo CLI, no escalamiento concurrente ni rendimiento. Topic y grupo sintéticos conservados. |
| RabbitMQ académico | `docker exec rabbit-node1 rabbitmqctl cluster_status`: ambos nodos running, sin particiones, RabbitMQ 3.13.7. `rabbitmq-diagnostics listeners` en nodo2: AMQP interno 5672, Management 15672; sus publicaciones host apuntan a 5673/15673 internos. `rabbitmqctl list_queues -p /academico name type arguments policy` mostró tres pares classic sin argumentos/políticas DLX; `list_bindings -p /academico` mostró `orders.*` literal en direct y `notifications.*` en topic. | PARTIAL. Membresía real; declarar DLQs no acredita dead lettering. No se ejecutaron publicaciones, ACK/NACK, reintentos, integración Spring ni failover. |
| Outbox | `scripts/phase3-e2e.ps1 -Java <java21>` abortó antes de Compose: `Port 28080 already in use`. `Get-NetTCPConnection` confirmó listener loopback. | BLOCKED; sin escrituras API, SQL, publicación ni auditoría nueva. [E2E anterior](../kafka/30-e2e-negocio.md) HISTÓRICO. |
| JWT | BFF `mvnw.cmd test` con Microsoft OpenJDK 21.0.13.1+2: 24 pruebas, 0 fallos, 0 errores, 0 omitidas. `CognitoDemoSecurityTests`: 401 sin token, inválido o expirado, 403 sin scope requerido, 200 con token autorizado y stub. | PASS local; firma sintética, sin Cognito/Gateway real. |
| Angular | Node 24.16.0/npm 11.13.0, dependencias existentes; `npm.cmd test`: 18/18, cuatro archivos. `npm.cmd run build -- --delete-output-path=false` y variante `--configuration cognito-demo` aprobados. Escaneo JS/HTML sin coincidencias de patrones AWS/JWT/claves privadas. | PASS tests/build; sin login ni integración navegador. |

## Aislamiento y cierre

ZooKeeper UI 19185, brokers 19194–19196; KRaft HA 19094–19096; carga 29094. PostgreSQL base 55432 no se usó para Outbox. RabbitMQ original `pedidos360-rabbitmq` y `pedidos360-rabbitmq2`, volúmenes `rabbitmq_data` y `rabbitmq2_data`, no se tocaron. Académico 18687–18688 y 15687–15688, volúmenes exclusivos. No se inició un proyecto nuevo; consumidores CLI terminados, proyectos existentes seguían running y volúmenes ZooKeeper presentes. No se borraron volúmenes ni se detuvieron servicios. `phase3-e2e.ps1` ahora detiene exclusivamente su proyecto en cleanup y conserva volúmenes; esa rama de limpieza no se alcanzó en este ensayo. Sin operaciones cloud.

## Guion de 8 minutos propuesto

1. **0:00–1:00** Arquitectura y separación de Docker local frente a AWS.
2. **1:00–3:00** ZooKeeper, IDs de brokers, líderes, RF3/ISR y UI; no afirmar redundancia física.
3. **3:00–4:00** Topic sintético, producer/consumer y offsets/lag en registros.
4. **4:00–5:30** PostgreSQL, Outbox, auditoría e idempotencia: mostrar antecedente fechado si el puerto sigue bloqueado.
5. **5:30–6:30** RabbitMQ académico: membresía, direct/topic, DLQ declaradas y límites ACK/NACK/HA.
6. **6:30–7:30** JWT 401/403/200 con stub y build Angular.
7. **7:30–8:00** Evidencia cloud histórica, E2E cloud pendiente y A2 bloqueada.

Siguiente ensayo: asignar puertos aislados libres sin detener al dueño de 28080; preparar topología DLX y un cliente AMQP de prueba solo para el laboratorio académico.
