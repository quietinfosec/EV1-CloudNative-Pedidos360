# EP6 — Matriz de cumplimiento de Pedidos360

Fuente: *Evaluación Parcial N° 6 — Presentación — Instrucciones y pauta de evaluación | Estudiante* (2025), extracción UTF-8 `EP6.txt`. Se cita la página **impresa** (la página física del PDF es una más por la portada). `EP6-01` a `EP6-09` son identificadores internos: la pauta no publica códigos. Se unieron los saltos de línea del PDF sin reescribir los indicadores. La EP6 pesa **18%** en la asignatura; la presentación ocupa el **100%** de la EP6 (p. 1 de 6). Los estados y prioridades de este documento no son calificaciones. P0: bloqueo de cumplimiento literal o de una instrucción específica; P1: evidencia funcional u operacional prioritaria; P2: completar la explicación y el ensayo.

## Indicadores y ponderación oficial

| Código interno | Pág. impresa (PDF) | Peso | Indicador literal |
|---|---|---:|---|
| EP6-01 | 3 (4) | 10% | El estudiante explica de manera clara la arquitectura Kafka implementada con Docker Compose, describiendo el rol de los tres nodos Zookeeper, los tres brokers y cómo esta configuración soporta disponibilidad y tolerancia a fallos dentro del sistema. |
| EP6-02 | 3–4 (4–5) | 10% | El estudiante justifica la creación de dos tópicos con tres particiones y tres réplicas, explicando cómo esta configuración contribuye al procesamiento distribuido y a la resiliencia del sistema frente a grandes volúmenes de datos. |
| EP6-03 | 4 (5) | 5% | El estudiante muestra el uso de Kafka UI levantado con Docker Compose y explica cómo a través de esta herramienta se administran los brokers, los tópicos, las particiones y los mensajes, demostrando comprensión de su relevancia en la operación del sistema. |
| EP6-04 | 4 (5) | 12% | El estudiante explica cómo los microservicios producen y consumen eventos desde los tópicos definidos, mostrando el flujo completo de datos y justificando cómo este mecanismo de streaming resuelve los requerimientos funcionales o de rendimiento del sistema. |
| EP6-05 | 5 (6) | 6% | El estudiante describe el diseño de los eventos utilizados en la solución, explicando la estructura de la información transmitida y cómo se garantiza que los mensajes contienen los datos necesarios para responder a los casos de uso planteados. |
| EP6-06 | 5 (6) | 12% | El estudiante muestra cómo el sistema responde a la llegada de nuevos eventos en tiempo real o cuasi real, evidenciando que la solución basada en streaming permite detectar cambios, actualizar estados o generar procesos automáticamente según lo solicitado. |
| EP6-07 | 5 (6) | 15% | El estudiante explica cómo administra la plataforma Kafka mostrando comprensión de conceptos como particiones, réplicas, retention, consumer groups y configuraciones utilizadas para resolver diferentes necesidades del sistema como rendimiento, disponibilidad o consistencia. |
| EP6-08 | 6 (7) | 15% | El estudiante demuestra mediante Kafka UI o CLI cómo supervisa el estado de los tópicos y consumidores mostrando métricas relevantes como offsets, lag y distribución del consumo y explica cómo esta información permite anticipar o resolver problemas operacionales. |
| EP6-09 | 6 (7) | 15% | El estudiante describe cómo definió distintos casos de uso que requieren streaming y explica cómo la administración de tópicos, grupos de consumidores o políticas de retención permite que el sistema responda adecuadamente a cada necesidad funcional. |
| | | **100%** | Total oficial |

## Evidencia observada — 23 de noviembre de 2026

`docker ps --format '{{.Names}} | {{.Status}} | {{.Ports}}'` mostró `pedidos360-kafka` (9094), `pedidos360-kafka-ui` (8085), `pedidos360-postgres` (55432), `pedidos360-rabbitmq` (5672/15672) y `pedidos360-rabbitmq2` (5673/15673), todos **healthy**, con puertos locales `127.0.0.1`. También había un broker independiente de carga, `pedidos360-kafka-load-kafka-load-1`; no es una réplica del Kafka principal. Dos contenedores RabbitMQ sanos no prueban por sí solos la membresía del clúster. No se verificó despliegue cloud ni se ejecutó un flujo funcional completo en esta revisión.

`docker exec pedidos360-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe` confirmó `PartitionCount: 3` y `ReplicationFactor: 1` para `pedidos.eventos`, `productos.eventos`, sus DLT y `pedidos.analytics`. **RF1 no cumple RF3**. El Compose HA es independiente: define tres procesos combinados broker/controlador KRaft, no tres nodos ZooKeeper; no aparecía activo en la captura. Incluso con RF3 probado, KRaft no satisface literalmente la mención a tres nodos Zookeeper de EP6-01 sin una aceptación expresa del docente.

### Diagnóstico operativo complementario

- **RabbitMQ:** `rabbitmq-diagnostics check_running` falla en `pedidos360-rabbitmq` (nodo 1), aunque Docker lo informa `healthy` por el chequeo de `ping`. En `pedidos360-rabbitmq2` (nodo 2), `check_running` pasa. `ping` no prueba que la aplicación RabbitMQ esté corriendo; no dar por operativo el clúster de dos nodos hasta recuperar el nodo 1 y confirmar ambos con `cluster_status`.
- **Kafka HA:** `docker compose -f docker-compose.kafka-ha.yml ps` no mostró servicios activos. El `--describe` del clúster base confirma 3 particiones y RF1 en ambos tópicos de negocio y en `pedidos.analytics`; no hay evidencia actual de RF3.
- **Grupo histórico `audit`:** partición 0, offset confirmado **1**, offset final **1**, lag **0**, sin miembros activos. Es una observación de offsets históricos, no una demostración de consumo activo, distribución entre miembros ni ausencia de atraso en otras particiones o grupos.

## Evidencia nueva de Fase 0.5

La [estabilización](00-5-estabilizacion-previa.md) confirmó que el secundario ofrece AMQP y permitió la regresión en un vhost aislado. El primario no recuperó la aplicación tras `start_app` (`timeout_waiting_for_leader`) y el secundario solo se reportó a sí mismo en la membresía. El healthcheck corregido está validado manualmente, pero no aplicado a los contenedores existentes. Los ensayos opt-in de Kafka pasaron en el laboratorio RF1; no constituyen evidencia de HA, RF3 ni cloud.

## Evidencia de Fase 0.6

El [diagnóstico conservador](00-6-recuperacion-rabbitmq.md) confirmó que el secundario es líder de su único miembro Khepri; consultar los miembros desde el primario agotó el tiempo. El primario no superó `check_running`. La demostración del clúster de dos nodos sigue sin acreditarse. No se modificó la membresía ni se comprobó HA de Kafka en esta fase.

## Fase 1 — laboratorios aislados (25 de noviembre de 2026)

[Kafka KRaft HA](../kafka/15-cluster-ha.md), [ZooKeeper académico](../kafka/16-kafka-zookeeper-vs-kraft.md) y [replicación y failover](../kafka/17-replicacion-failover.md) documentan la ejecución. En KRaft, `pedidos.eventos` y `productos.eventos` quedaron con 3 particiones, RF=3 e ISR de tres brokers; la UI respondió en `http://127.0.0.1:19085`. En ZooKeeper, ambos tópicos quedaron con la misma configuración; la UI quedó en ejecución en `http://127.0.0.1:19185`, sin healthcheck definido. Las pruebas de keys y failover de un broker pasaron en ambos laboratorios. Esto no sustituye la navegación de la UI, la evidencia cloud ni la recuperación de RabbitMQ.

## Fase 3 — flujo de negocio

El [recorrido E2E autenticado](../kafka/30-e2e-negocio.md) establece la evidencia requerida para EP6-04 y EP6-06: identificar una misma operación en el BFF, PostgreSQL, Outbox, Kafka y la auditoría. La ejecución aislada `2203ad1e` verificó la creación autenticada de Productos y Pedidos con HTTP 201, publicación Kafka y auditoría persistente correlacionada. No acredita actualización, cancelación, reinicio de proceso ni despliegue cloud.

## Fase 2 — administración Kafka

La [API administrativa](../kafka/22-api-administracion.md) aporta consultas de brokers, tópicos, particiones, ISR, grupos y lag para EP6-07/08. Ver [validación y alcance](../kafka/21-kafka-admin-service.md); no sustituye la demostración individual, Kafka UI ni el flujo de negocio.

## Estado, brecha y acción para «Muy buen desempeño»

La evidencia de repositorio indica código, documentación o pruebas disponibles, no una nueva ejecución. Los resultados ya ejecutados se identifican por fase y entorno; los comandos y recorridos de la columna de acción son propuestas para la demo, no evidencia obtenida.

| Código | Estado / archivos y evidencia | Brecha | Acción para «Muy buen desempeño» | Prioridad |
|---|---|---|---|---|
| EP6-01 | **Laboratorio verificado; explicación oral pendiente.** `docker-compose.kafka-zk.yml` levanta tres ZooKeeper y tres brokers; `docker-compose.kafka-ha.yml` conserva el laboratorio KRaft separado. | Falta la explicación individual de roles, quorum y límites de un único host. | Usar [ZooKeeper vs KRaft](../kafka/16-kafka-zookeeper-vs-kraft.md) y la evidencia de [failover](../kafka/17-replicacion-failover.md). Distinguir controlador KRaft, líder de partición y miembro ZooKeeper; no presentar el laboratorio como despliegue cloud. | P1 |
| EP6-02 | **Verificado por CLI en laboratorios aislados.** KRaft y ZooKeeper tienen `pedidos.eventos` y `productos.eventos` con 3 particiones, RF=3 e ISR de tres brokers. El broker base sigue en RF1. | Falta mostrar ambos tópicos en Kafka UI y explicar la diferencia entre paralelismo y resiliencia. | Abrir las UI de `19085` y `19185`, contrastar líderes, réplicas e ISR con `--describe`, y explicar que RF3 no aumenta por sí solo el rendimiento. Documentar ISR=3 en laboratorios aislados y RF1 en broker base, con evidencia de `docs/kafka/evidencia-fase4/README.md`. | P1 |
| EP6-03 | **UI disponible en ambos laboratorios:** KRaft en `http://127.0.0.1:19085`; ZK en `http://127.0.0.1:19185`. | Falta captura de pantalla o descripción del inventario de brokers y tópicos. | Ejecutar manualmente los pasos de `docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --describe`, documentar particiones/líderes/ISR, y comparar con Kafka UI. | P1 |
| EP6-04 | **Implementación documentada y demo parcial ejecutada.** `backend/pedidos-service/OUTBOX.md`, `backend/productos-service/OUTBOX.md`, `backend/pedidos-kafka-consumer/`, `backend/pedidos-analytics-service/`, `docs/kafka/13-integracion-e2e.md`. Evidencia Fase 4.1: flujo completo Productos/Pedidos autenticado (E2E) con JWT real, publicación Kafka verificada, auditoría persistente correlacionada con eventId/correlationId. Consumer lag 0 ms. Pruebas de carga hasta 1.000 mensajes con 33-500 msg/s. RabbitMQ original bloqueado por Khepri (fuera de alcance Fase 4). | El E2E citado es histórico. Las 12 pruebas AMQP de 5B.13P.1 verifican integración en el vhost desechable `demo.business.<guid>`; no revalidan el E2E de dominio ni el camino RabbitMQ original. | Ejecutar una escritura real por API con la guía E2E. Correlacionar petición, publicación, tópico, consumo y salida (auditoría y/o analítica según el evento); demostrar que el camino RabbitMQ sigue funcionando. Justificar desacoplamiento y necesidades funcionales con evidencia, no solo con el diagrama. Registrar CSV en `docs/kafka/evidencia-fase4/results/`. | P1 |
| EP6-05 | **Contratos y pruebas en código; explicación pendiente:** `PedidoEvent.java`, `ProductoEvent.java`, `backend/pedidos-kafka-consumer/src/main/java/cl/duoc/pedidos360/consumer/PedidoEvent.java`, pruebas `PedidoEventJsonTests` y `ProductoEventJsonTests`. | Falta un payload real anotado y su correspondencia con la validación y el caso de uso. | Capturar JSON y clave en UI para cada tópico; explicar por campo qué requiere el consumidor, cómo correlaciona o deduplica y qué ocurre con un evento inválido. Contrastar el payload con las pruebas de serialización. | P2 |
| EP6-06 | **Evidencia histórica de reacción en creación autenticada (Fase 3); sin nueva medición E2E de dominio:** `AnalyticsTopology.java`, `AnalyticsTopologyTest.java`, `KafkaE2ETest.java` bajo `backend/pedidos-analytics-service/`, `docs/kafka/14-evidencias-outbox.md`. | No se observó actualización automática ni tiempo extremo a extremo. | Mostrar estado anterior; generar un pedido de prueba y ver el resultado derivado en `pedidos.analytics` o el registro automático de auditoría. Contrastar timestamps y mostrar que no hizo falta un disparador manual. | P1 |
| EP6-07 | **Configuración parcial verificada:** `docker-compose.kafka-ha.yml`, `scripts/kafka-retention.ps1`, `docs/kafka/06-tuning-carga.md`; configuración HA declarada: 168 h/1 GiB por defecto y `min.insync.replicas=2`. | No se validaron configuración efectiva de HA, overrides por tópico, grupos activos ni comportamiento bajo pérdida de un broker. | Mostrar `kafka-configs.sh --bootstrap-server kafka-ha-1:9092 --entity-type topics --entity-name pedidos.eventos --describe`, descripción de tópicos y grupos, y distinguir overrides de defaults. Explicar particiones/orden/paralelismo, retención/replay, réplicas/disponibilidad y la relación de ISR con `acks=all` y consistencia. | P1 |
| EP6-08 | **Instrumentación disponible; medición pendiente:** `scripts/kafka-lag.ps1`, `docs/kafka/05-escalamiento-lag.md`, `ObservabilityTest.java` en analítica. | [PASS local, 30-11-2026](5b13p1-rebalance.md): asignaciones y offsets/lag por partición en grupo sintético activo, antes y después de la salida y reincorporación de un miembro. La demostración oral y el recorrido Kafka UI/CLI de la pauta siguen pendientes. | Ejecutar `./scripts/kafka-lag.ps1` o usar Kafka UI; con carga controlada mostrar offsets confirmados y finales, lag por partición y asignaciones de miembros antes, durante y después de la recuperación. Explicar cómo distinguir atraso transitorio de consumidor bloqueado o reparto desigual. | P1 |
| EP6-09 | **Casos respaldados por código y documentación; justificación pendiente:** README de `backend/pedidos-kafka-consumer/` y `backend/pedidos-analytics-service/`, `docs/kafka/10-arquitectura-final.md`. | Falta vincular cada caso con tópicos, grupos y ventana efectiva de retención. | Contrastar auditoría persistente y agregación analítica casi en tiempo real: mostrar entradas/salidas, grupos independientes, ventana de reproceso y límites de retención, distinguiendo lo configurado de lo propuesto. | P1 |

Los tópicos ya fueron creados en ambos laboratorios con 3 particiones y RF=3. Para verificarlos:

```powershell
# KRaft HA
docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --describe --topic pedidos.eventos
docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --describe --topic productos.eventos

# ZooKeeper
docker compose -f docker-compose.kafka-zk.yml exec -T broker1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server broker1:9092 --describe --topic pedidos.eventos
```

Ambos laboratorios incluyen Kafka UI: KRaft en `http://127.0.0.1:19085` y ZooKeeper en `http://127.0.0.1:19185`. La respuesta HTTP no sustituye la navegación ni la creación visual exigida en la instrucción específica.

## Instrucciones específicas — p. 2 de 6 (PDF p. 3), sin ponderación desglosada

**5B.13P.1 (30-11-2026):** [Reconciliación y Surefire](5b13p1-reconciliacion.md): **PASS** 12/12 casos AMQP (6 Pedidos y 6 Productos), en `demo.business.f8779bf03b264bbdb56d9184c7838580`, no en `/academico`. Productores y listeners se probaron por separado. [Lote posterior DLQ/retry](5b13p1-dlq-retry.md): **PASS actual** en las cuatro rutas aisladas (dominio con listeners de prueba; auditoría no ensayada), backoff fijo medido en ambos listeners de eventos y confirms de creación en configuración de prueba. [rollback de actualización H2 y AFTER_COMMIT](5b13p1-rollback-observabilidad.md) **PASS actual** en dos modos separados, sin PostgreSQL ni entrega AMQP. **NO PROBADO** el tercer par de dominio (auditoría) ni los publisher confirms fuera del caso de creación ensayado. No acredita E2E de dominio ni recuperación del clúster original. Cloud E2E sigue **BLOCKED** y no se intervino.

**5B.13M/N — evidencia histórica:** [Actualización local de Pedidos y Productos](../demo/10-eventos-update.md) documentada; no se demostró que el rollback de la transacción original impidiera publicar el evento. El [bloqueo por puerto de Spring AMQP](../demo/11-integracion-spring-amqp-negocio.md) corresponde a ese intento anterior; el PASS posterior solo aplica al vhost académico aislado. El recorrido completo de dominio no se revalidó en 5B.13O.

**5B.13L:** [Outbox local](../demo/02-validacion-outbox.md) **PASS** para creación autenticada hasta auditoría PostgreSQL; replay **PARTIAL**. [RabbitMQ académico](../demo/04-validacion-dlx-ack-nack.md): **PASS** para direct/topic y ACK/NACK/DLQ en topología aislada; Spring y failover **NO PROBADO**. Sin cambios cloud.

**5B.13K:** ZooKeeper y RF3 **PASS local** para registro de brokers y metadatos; CLI y lag final verificados con un mensaje sintético. UI **PARTIAL** (HTTP 200, sin navegación); failover **HISTÓRICO**. RabbitMQ **PARTIAL**; Outbox **BLOCKED** por puerto ocupado. Sin nueva evidencia cloud. Ver [ensayo y guion](5b13k-ensayo-local.md).

**5B.13J — contingencia:** la demostración propuesta usa laboratorios locales y separa las observaciones AWS históricas. A2 **BLOCKED**; siguen pendientes el GET autenticado por Gateway hasta Spring/PostgreSQL, el login desde Angular desplegado y Compose en nube. No se ejecutaron nuevas pruebas ni se cambiaron indicadores ponderados. Ver decisión (referencia no incluida).

**5B.11:** regresión Java 21 y builds Angular aprobados localmente. Cognito y API Manager **PARTIAL**: el pool consultado no lista resource servers y el método sigue sin scopes. Auditoría (referencia no incluida) y checklist de demo (referencia no incluida). Sin E2E autenticado cloud.

**5B.10:** perfil Cognito opt-in probado localmente en Spring (referencia no incluida) y Angular (referencia no incluida). El contrato de ruta se verificó con un stub local; API Gateway, login real y recorrido cloud no se revalidaron. Ver plan de demo (referencia no incluida).

**5B.8:** Gateway **PARTIAL**: export del stage confirma upstream no identificado y pérdida del prefijo `/api` frente al código BFF. Evidencia (referencia no incluida). GET autenticado pendiente.

**5B.6:** E2E **BLOCKED**, brokers AWS **NOT VERIFIED**; SSM Online (referencia no incluida) no acredita servicios.

**5B.5:** SSM Online reconfirmado, inspección **BLOCKED**. Gateway/Cognito **PARTIAL** según 5B.4; sin GET autenticado nuevo. Docker y brokers AWS **NOT VERIFIED**. Evidencia (referencia no incluida).

**5B.4:** API Manager y Cognito **PARTIAL**; se confirmó el mapping desplegado, pero no la identidad del upstream ni un GET autenticado. Login E2E **BLOCKED**; mensajería cloud **NOT VERIFIED**. Ver seguimiento y comandos (referencia no incluida).

**5B.3:** Gateway, Cognito y Angular **PARTIAL**: exportación del stage confirma discrepancia de destino; GET negativos 401 y OPTIONS 200. Sin GET autenticado ni login de navegador. Spring remoto **BLOCKED**; Compose y brokers cloud **NOT VERIFIED**. Ver pruebas y límites (referencia no incluida).

**Actualización 5B.2 (2026-11-29):** API Manager e IDaaS **PARTIAL**: REST regional con Cognito y stage que responde; 401 en pruebas negativas, sin GET autenticado exitoso. El destino HTTP configurado difiere de la IP actual de EC2. Angular, integración backend y Compose en nube **NOT VERIFIED**. Ver evidencia y matriz (referencia no incluida). Los laboratorios locales no acreditan despliegue AWS.

El PDF exige estas demostraciones además de los indicadores anteriores. Ninguna fila de esta lista tiene peso propio publicado. **No hay prueba cloud en esta revisión**; documentación, contenedores locales y configuración no equivalen a despliegue demostrado.

| Instrucción específica | Estado / referencia | Acción y evidencia de cierre | Prioridad |
|---|---|---|---|
| Instancia de API Manager creada y funcionando en cloud. | No verificado; `docs/api-gateway.md`, `infra/aws/api-gateway/`. | Mostrar instancia/stage activo en consola y una invocación exitosa al endpoint público de demo. | P0 |
| Configuración de API Manager para endpoints backend. | No verificado; `infra/aws/api-gateway/api-gateway-plan.md`. | Mostrar rutas e integraciones desplegadas hacia el backend y ejecutar una ruta de negocio. | P0 |
| Frontend consume endpoints a través de API Manager. | No verificado; `frontend/pedidos360-web/src/environments/environment.prod.ts`. | Mostrar DevTools Network con solicitudes del frontend desplegado a la URL del API Manager y sus respuestas. | P0 |
| API Manager valida JWT: rechaza inválidos y acepta correctos. | No verificado en gateway; las pruebas backend no lo sustituyen. | En una ruta propia, mostrar rechazo con token inválido y éxito con token válido sin exponer credenciales ni tokens. | P0 |
| Creación de tenant IDaaS y usuarios registrados. | No verificado; `infra/keycloak/realm-pedidos360.json` solo respalda el escenario local. | Mostrar tenant y usuarios de demo en consola del proveedor, con datos personales enmascarados. | P0 |
| Frontend inicia sesión con OAuth 2.0/OpenID Connect y obtiene JWT válido. | Configuración en `frontend/pedidos360-web/src/app/auth/oidc.config.ts`; sin prueba cloud. | Hacer login desde frontend desplegado, mostrar callback y ruta protegida exitosa; no exponer el JWT completo. | P0 |
| Backend y frontend desplegados, activos e integrados en la nube. | No verificado; `docs/aws-deployment.md`, `docs/backend-deployment-aws.md`. | Presentar URLs y estados activos junto con una operación E2E HTTPS, no solo pantallas de infraestructura. | P0 |
| Dos nodos RabbitMQ configurados e integrados en un clúster. | Dos contenedores locales healthy; `infra/rabbitmq/join-cluster.sh`. Membresía no verificada en esta revisión. | Capturar `docker exec pedidos360-rabbitmq rabbitmq-diagnostics cluster_status` y vista de nodos del entorno que se presente. | P0 |
| Tres colas con sus respectivas DLQ funcionando. | **PARTIAL**: [5B.13P.1](5b13p1-dlq-retry.md) verificó los pares de dominio Pedidos y Productos con listeners de prueba, además de las dos DLQ de eventos. Falta el par de auditoría. | Mostrar tres pares cola/DLQ y envío a cada DLQ de un mensaje de prueba con rechazo controlado sin reencolar; recuperar las evidencias de cada par. | P0 |
| Exchanges RabbitMQ `direct` y `topic` correctamente configurados. | `RabbitMQConfig.java` de pedidos/productos y `docs/evidencias-rabbitmq.md`; sin inspección actual. | Mostrar `docker exec pedidos360-rabbitmq rabbitmqctl list_exchanges name type` y bindings; probar encaminamiento con claves de ejemplo. | P0 |
| Ejecución de `docker-compose` en cloud levantando RabbitMQ o Kafka. | Solo `docker ps` local; `docker-compose.yml` y `docker-compose.kafka-ha.yml` son artefactos, no resultados cloud. | Ejecutar `docker compose up -d` con el archivo y perfil elegidos en una VM cloud autorizada; mostrar el host cloud y `docker compose ps` del mismo despliegue. | P0 |
| Kafka-ui muestra la creación de dos tópicos con 3 particiones y 3 réplicas cada uno. | UI local healthy; tópicos locales 3/RF1. | Mostrar la creación y el resultado de los dos tópicos 3/RF3 en Kafka UI conectada al clúster RF3; contrastar con EP6-02. | P0 |

**Forma de entrega:** código frontend y backend vía GitHub (p. 1). En p. 2 se pide presentación grupal con fundamentación de cada estudiante y respuestas al docente, duración de 5 a 10 minutos, orden e hilo conductor y lenguaje técnico; p. 1 registra la evaluación de presentación como individual. Ensayar una secuencia breve: cloud y seguridad → RabbitMQ → arquitectura Kafka y RF3 → evento real → métricas y casos de uso. No contabilizar las instrucciones específicas como puntos adicionales.

## Actualizaci?n 5B.2 ? evidencia cloud

API Manager: instancia, stage e integraci?n proxy confirmados; GET an?nimo devuelve 401. IDaaS: Cognito Code y discovery confirmados. Aceptaci?n de JWT, login/callback Angular, consumo autenticado, backend operativo tras el gateway y Compose cloud: no verificados. No cambia la evidencia de mensajer?a. Ver evidencia (referencia no incluida).
