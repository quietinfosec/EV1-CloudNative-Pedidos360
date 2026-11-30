# EP5 — Matriz de cumplimiento de Pedidos360

Fuente: Evaluación Parcial N° 5, Encargo | Estudiante (2025), DSY1107 Desarrollo Cloud Native I; extracción oficial `EP5.txt (copia local no incluida)`. Encargo en parejas: 100% de la EP5; EP5: 12% de la asignatura. Las páginas son las **impresas**; la portada no numerada desplaza en uno la hoja del PDF. `EP5-01` a `EP5-09` son ordinales internos en orden de aparición: la pauta no trae códigos oficiales. Se unen los saltos de línea del PDF sin reformular los indicadores.

## Indicadores ponderados — transcripción literal

| Código interno | Página impresa (hoja PDF) | Peso | Indicador de Evaluación |
|---|---|---:|---|
| EP5-01 | 3 (4); nivel 100% continúa en 4 (5) | 12% | El código del microservicio incluye la configuración completa del cliente Kafka, con conexión a los brokers levantados en Docker Compose y propiedades que permiten publicar y consumir mensajes desde los tópicos con sus particiones y réplicas definidas. |
| EP5-02 | 4 (5) | 12% | El código declara productores y consumidores que interactúan con los dos tópicos configurados, utilizando estructuras tipadas como DTO y validando que los microservicios puedan escribir y leer mensajes de manera coherente con la arquitectura Kafka del proyecto. |
| EP5-03 | 4 (5) | 6% | El código del microservicio administrador incluye endpoints o clases que permiten crear, listar o mantener componentes de Kafka como tópicos y configuraciones básicas, demostrando capacidad de gestión sobre la plataforma de streaming. |
| EP5-04 | 4 (5); nivel 100% continúa en 5 (6) | 14% | El código de los microservicios contiene productores Kafka correctamente implementados, enviando eventos a los tópicos configurados con uso de DTO bien estructurados y serializers adecuados para los tipos de datos manejados. |
| EP5-05 | 5 (6) | 14% | El código implementa consumidores Kafka que procesan eventos de forma coherente con los flujos de negocio, utilizando @KafkaListener u otra API equivalente y manteniendo la lógica de procesamiento separada de la infraestructura de mensajería. |
| EP5-06 | 5 (6) | 12% | El código demuestra manejo adecuado de errores durante el procesamiento de eventos, utilizando estrategias como logging, validación de payloads o control de reintentos que aseguran que los mensajes defectuosos o inesperados no interrumpan el funcionamiento del sistema. |
| EP5-07 | 5 (6); nivel 100% continúa en 6 (7) | 12% | El código o archivos de configuración contienen parámetros de administración de tópicos tales como niveles de retención, cleanup policy, número de particiones y factor de replicación ajustados a los requerimientos de los distintos flujos de datos. |
| EP5-08 | 6 (7) | 12% | El código demuestra la configuración y uso de consumer groups adecuados para balancear carga o asegurar procesamiento resiliente permitiendo que distintos microservicios compartan o dividan responsabilidades según el caso de uso. |
| EP5-09 | 6 (7) | 6% | El código del microservicio administrador o scripts de infraestructura incluyen operaciones para crear, actualizar o inspeccionar tópicos y grupos de consumidores mostrando capacidad de gestionar la plataforma Kafka de manera controlada y replicable. |
| **Total** | | **100%** | |

## Clasificación vigente al corte documental

**Corte de evidencia: 2026-11-30.** La pauta impresa (p. 2) remite al plazo establecido para el envío por AVA y correo, pero no da fecha ni hora de entrega. Confirmar el vencimiento oficial en AVA o con el docente; el corte de esta matriz no lo sustituye. Revisión documental: no se reejecutaron pruebas ni se consultó infraestructura. El par evaluado es **Pedidos y Productos** (`pedidos.eventos`, `productos.eventos`); `pedidos.analytics` es complementario.

| Código | Clasificación vigente | Evidencia fechada, alcance y brecha |
|---|---|---|
| EP5-01 | **HISTÓRICO** | `docker-compose.yml` y propiedades de `pedidos-service`, `productos-service` y `pedidos-kafka-consumer`: bootstrap y clientes Kafka. El [E2E del 29–30 nov](../demo/10-eventos-update.md) exhibe escritura y lectura en ambos flujos con tópicos/grupos aislados; el [ensayo ZooKeeper del 29 nov](5b13k-ensayo-local.md) acredita metadatos 3P/RF3/ISR3, no un E2E de aplicación en ese clúster. |
| EP5-02 | **HISTÓRICO** | [Consumidor tipado de Productos](../kafka/28-consumidor-productos.md) y `PedidoListener`/`PedidoEvent` para Pedidos; [creaciones del 29 nov](../kafka/evidencia-fase31-e2e/README.md) y [actualizaciones del 30 nov](../demo/10-eventos-update.md) correlacionan ambos flujos con Outbox, Kafka y auditoría PostgreSQL. No se usa el mensaje CLI sintético para acreditar DTO. |
| EP5-03 | **HISTÓRICO** | Existe `backend/kafka-admin-service`: `KafkaAdminController` y `KafkaAdminService` usan AdminClient para crear, listar, describir, alterar configuración y borrar tópicos. [29 nov: 6 pruebas por clúster](../kafka/21-kafka-admin-service.md), sin fallos ni omisiones, con MockMvc, JWT RS256 de prueba y Kafka real en KRaft y ZooKeeper. No acredita HTTP externo ni IdP real. El restablecimiento de configuraciones se trata en la instrucción adicional. |
| EP5-04 | **HISTÓRICO** | Productor de Pedidos (`PedidoKafkaEventListener`, `PedidoEvent` y serializer en `pedidos-service`), [Outbox de Productos](00-7-validacion-outbox-productos.md) y [E2E del 29–30 nov](../demo/10-eventos-update.md): eventos de ambos dominios publicados con su contrato, clave y confirmación de escritura. No se infiere Kafka a partir de envíos RabbitMQ. |
| EP5-05 | **HISTÓRICO** | Listeners tipados delegan en servicios de auditoría y repositorios (`backend/pedidos-kafka-consumer`). Las [creaciones del 29 nov](../kafka/evidencia-fase31-e2e/README.md) y las [actualizaciones tras reinicio del 30 nov](../demo/10-eventos-update.md) registran el efecto persistido en ambos dominios. El avance de offsets complementa, pero no sustituye, la consulta SQL. |
| EP5-06 | **Parcial** | `KafkaConfig`, validación y clasificación de excepciones en el consumidor; [integración Productos](../kafka/31-pruebas-integracion-productos.md) con Kafka/PostgreSQL reales y [E2E `50c48ba9`, 30 nov](../demo/10-eventos-update.md) con JSON malformado observado en ambas DLT y offsets 3→4 sin nuevas filas. El intento `06e0fbd4` no llegó a DLT ni al reinicio; sí preservó filas en el replay. [Guía Fase 4.1](../kafka/36-resiliencia-dlt.md) no sustituye trazas reproducibles de fallo transitorio, reintentos acotados/backoff y paso de un mensaje válido posterior a la DLT. |
| EP5-07 | **Parcial** | [ZooKeeper, 29 nov](5b13k-ensayo-local.md): ambos tópicos de negocio 3P/RF3/ISR3. Base, 23 nov: 3P/RF1 en ambos y analítica; no confundir entornos. `scripts/kafka-up.ps1` y `scripts/kafka-retention.ps1` declaran o inspeccionan parámetros, y el [Admin del 29 nov](../kafka/21-kafka-admin-service.md) alteró retención en un tópico sintético. Falta capturar y justificar retención efectiva (`retention.ms`, `retention.bytes`) y `cleanup.policy` por flujo, incluidas DLT y analítica si se presentan. La pauta EP5 no fija RF3 como mínimo explícito. |
| EP5-08 | **Parcial** | Grupos independientes de auditoría para los dos dominios: [E2E del 29 nov](../kafka/evidencia-fase31-e2e/README.md) con offsets confirmados y [30 nov](../demo/10-eventos-update.md) con recuperación del consumo. [CLI ZooKeeper, 29 nov](5b13k-ensayo-local.md): lag 0 **registros**, grupo sintético sin miembros activos. [Fase 4.1](../kafka/evidencia-fase4/README.md) reporta reparto 1–4 solo en carga sintética RF1; el [ensayo del 30 nov](5b13p1-rebalance.md) acreditó rebalanceo sintético 3→2→3, continuidad, offsets y lag por partición. No acredita rebalanceo de réplicas de negocio. El lag aquí es offset final menos offset confirmado, no milisegundos. |
| EP5-09 | **HISTÓRICO** | [Admin y pruebas del 29 nov](../kafka/21-kafka-admin-service.md): creación, actualización e inspección de tópicos y consulta de grupos en ambos laboratorios, complementadas por `scripts/kafka-lag.ps1` y [offsets confirmados por CLI](5b13k-ensayo-local.md). El indicador admite scripts; la API expone consultas de grupos/lag, pero el smoke no probó lag de un grupo con commits ni se acreditan mutaciones de grupos. |

**Estados de auditoría, no calificaciones:** *Verificado* acredita el núcleo del indicador en el alcance indicado; *Parcial* deja una brecha material; *Falta* indica ausencia de una pieza requerida. La pauta distingue Muy buen desempeño (100%), Buen desempeño (80%), Desempeño aceptable (60%), Desempeño incipiente (30%) y Desempeño no logrado (0%). Esta matriz no estima nota.

## Comandos seguros de inspección (PowerShell, desde la raíz)

Seleccionan el Compose local; confirmar que el contexto Docker y proyecto son los autorizados antes de consultar. No arrancan servicios, no publican mensajes y no cambian configuración, tópicos, offsets ni volúmenes. Capturar salidas sin credenciales, tokens ni payloads.

```powershell
# C1 — inventario y validez de Compose sin volcar configuración
 docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
 docker compose --profile kafka config --quiet
 docker compose --profile kafka ps
# C2 — tópicos, particiones, réplicas, líderes e ISR
 docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe
# C3 — retención y cleanup, sin aplicar cambios
 .\scripts\kafka-retention.ps1 -Topics pedidos.eventos,productos.eventos,pedidos.analytics
# C4 — lista y estado de grupos / offsets
 docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --list
 docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --all-groups
# C5 — RabbitMQ: comprobar membresía, no solo dos contenedores Up
 docker compose exec -T rabbitmq rabbitmq-diagnostics cluster_status
# C6 — HA: configuración declarada y existencia de contenedores, no prueba funcional
 docker compose -f docker-compose.kafka-ha.yml config --services
 docker compose -f docker-compose.kafka-ha.yml ps -a
```

No usar `-Apply`, operaciones de alteración o borrado, reset de offsets, scripts de arranque/parada ni `down -v` para levantar evidencia de solo lectura. Ejecutar las pruebas de flujos, reintentos, DLQ/DLT y administración únicamente en VM o entorno aislado autorizado, con recursos desechables y sin compartir los nombres fijos/volúmenes del Compose principal.

## Instrucciones adicionales EP5 (separadas de los indicadores ponderados)

**5B.13O (30 nov):** [Actualizaciones y DLT Kafka](../demo/10-eventos-update.md) verificadas para ambos dominios en laboratorio. [Reconciliación 5B.13P.1](5b13p1-reconciliacion.md): 12 casos AMQP aprobados en vhost desechable, sin acreditar criterios Kafka. [Nuevo lote aislado DLQ/retry](5b13p1-dlq-retry.md): **PASS actual** para las cuatro rutas AMQP, con listeners de prueba en dominio; retry fijo medido solo en los dos listeners de eventos. Confirms de creación solo bajo configuración de prueba. [Rollback de actualización H2 y AFTER_COMMIT](5b13p1-rollback-observabilidad.md) **PASS actual** en pruebas nuevas separadas; no PostgreSQL. Observabilidad Kafka: asignaciones históricas en el laboratorio de carga; falta traza correlacionada bajo pérdida de miembro. Cloud E2E **BLOCKED**.

**5B.13L:** [Outbox local](../demo/02-validacion-outbox.md) **PASS** para creación autenticada de Pedidos y Productos hasta auditoría PostgreSQL vía Kafka; idempotencia **PARTIAL**. [RabbitMQ académico](../demo/04-validacion-dlx-ack-nack.md): **PASS** para enrutamiento, ACK/NACK y DLQ en topología sintética aislada; integración Spring académica **NO PROBADO**. Sin nueva evidencia cloud.

**5B.13K — evidencia vigente del ensayo:** **PASS** para producción/consumo CLI en topic sintético, offsets/lag en registros y metadatos RF3 del laboratorio (evidencia parcial para EP5-01/02/07/08, no prueba de contratos ni escalamiento). Kafka Admin, resiliencia e idempotencia: **HISTÓRICO** en esta revisión; no se reejecutaron. Outbox E2E **BLOCKED** por puerto ocupado; RabbitMQ **PARTIAL** (membresía y topología, no ACK/NACK, DLQ ni Spring). BFF JWT sintético y Angular tests/build **PASS local**, no autenticación cloud. Ver [comandos y límites](5b13k-ensayo-local.md).

**5B.13J — contingencia:** la regresión Java 21, JWT sintético y Angular es evidencia local; el E2E Kafka previo también corresponde a un laboratorio. Pendientes: login Cognito real, JWT Spring en el recorrido cloud, lectura JPA en RDS y demostración integral de RabbitMQ académico. Sin pruebas nuevas ni cambios a los indicadores ponderados. Ver decisión y alcance (referencia no incluida).

**5B.11:** regresión Java 21 aprobada en las suites seleccionadas (34 pruebas Maven); Angular 18 pruebas y dos builds aprobados. JDBC/JPA contra RDS sigue sin verificar. Evidencia local (referencia no incluida).

**5B.10:** validación JWT **PASS local** en BFF opt-in con JWKS sintético y respuestas 401/403/200. Angular **PASS para pruebas y builds locales**; login real y JDBC/JPA cloud no acreditados. Ver Spring (referencia no incluida) y Angular (referencia no incluida). Sin cambios a los indicadores Kafka.

**5B.7/5B.8:** AWS BFF/Pedidos/Productos saludables localmente y TCP hacia RDS comprobado (SSM (referencia no incluida)); PostgreSQL **PARTIAL** sin JPA validado. JWT Spring cloud sigue sin prueba autenticada; mapping publicado (referencia no incluida) no acredita integración.

**5B.6:** Spring/JDBC **BLOCKED**; solo se verificó el plano de control (referencia no incluida).

**5B.5:** RDS **PARTIAL** (disponibilidad reconfirmada); Spring remoto y JDBC efectivo **BLOCKED**. No hubo SQL. Evidencia (referencia no incluida).

**5B.4:** RDS **PARTIAL** (disponibilidad verificada; JDBC/JPA no comprobados). Spring remoto **BLOCKED** y Angular/OIDC **PARTIAL**. Ver seguimiento y comandos (referencia no incluida).

**5B.3:** PostgreSQL disponible y regla TCP 5432 desde el SG de EC2 confirmada; conexión efectiva y JPA **BLOCKED**. JWT Spring y login Angular **PARTIAL** por revisión estática. Ver pruebas y límites (referencia no incluida).

**Actualización 5B.2 (2026-11-29):** PostgreSQL cloud **PARTIAL**: RDS privado `available`, sin prueba de conexión Spring. JWT Spring **PARTIAL** (código y antecedente local); login Angular cloud **NOT VERIFIED**. Ver matriz y evidencia actual (referencia no incluida). Sin cambios a los indicadores ponderados Kafka.

Página impresa 2 (hoja PDF 3). Texto literal de las instrucciones específicas; el diagnóstico a la derecha no implica puntaje adicional.

| Instrucción | Situación / próximo paso |
|---|---|
| Los componentes desarrollados, frontend y backend se entregan mediante el envío a el/la docente del código fuente. | Entrega no verificada. Preparar enlaces y commit evaluable. |
| El código de todos los componentes del backend debe compilar, seguir buenas prácticas y responder a pruebas básicas. | Módulos Maven en `backend/`; no hay pruebas nuevas y los errores históricos impiden darlo por acreditado. Repetir build y suites en entorno aislado. |
| El código del frontend debe estar completo, modular, sin errores de compilación y con vistas funcionales. | Angular en `frontend/pedidos360-web/`; verificar build y navegación funcional con sesión real en entorno de prueba. |
| La integración del backend con la base de datos cloud debe estar configurada correctamente mediante entidades, repositorios y propiedades de conexión. | Entidades/repositorios y `application-aws.properties` de pedidos/productos, `infra/aws/rds/`; PostgreSQL local observado no acredita RDS. Verificar persistencia cloud sin revelar secretos. |
| El backend debe incluir filtros que validen el JWT recibido desde el IDaaS para autorizar las peticiones. | Revisar `SecurityConfig.java` en BFF, pedidos y productos; demostrar rechazo sin token y aceptación de token válido con autenticación obligatoria, no con perfil permisivo. |
| El frontend debe implementar el flujo de login con IDaaS y utilizar el JWT en las llamadas al backend. | `frontend/pedidos360-web/src/app/auth/` y `pages/auth-callback.component.ts`; validar login, callback y envío del bearer sin imprimirlo. |
| Para ambos contextos, front y back, solo debe subirse a los repositorios lo que corresponda a la tecnología utilizada, configurando los archivos .gitignore necesarios para lograr esto. | Revisar `.gitignore` de raíz y del frontend; comprobar `git ls-files` para confirmar que no se versionan secretos ni artefactos de compilación. |
| Los microservicios deben incluir en su código productores y consumidores que se conecten a colas RabbitMQ. | `RabbitMQConfig.java`, productores y consumidores en pedidos/productos; repetir prueba de extremo a extremo en RabbitMQ junto con Kafka para demostrar no regresión. |
| Los microservicios deben manejar mensajes no entregados enviándolos a DLQ y registrándolos en logs. | `ManualAckRabbitHandler` y `PedidoDlqIntegrationTests` / `ProductoDlqIntegrationTests`; demostrar DLQ con log correlacionado, sin confundirla con la DLT Kafka. |
| El microservicio administrador de RabbitMQ debe permitir la creación y eliminación de colas, exchanges y bindings. | `backend/rabbitmq-admin-service`, `AdminController` y `RabbitAdminService`; probar las seis operaciones en topología desechable. |
| Los microservicios deben incluir en su código productores y consumidores que se conecten a tópicos Kafka. | Ver EP5-02, EP5-04 y EP5-05; acreditar ambos flujos y no solo contenedores saludables. |
| El microservicio administrador de Kafka debe permitir la creación, modificación y eliminación de tópicos y configuraciones. | Ver EP5-03: ciclo de vida de tópicos y modificación de configuración probados. La alteración usa `SET`; queda pendiente eliminar/restablecer configuraciones explícitas sin borrar el tópico. |
| El proyecto debe incluir un archivo docker-compose funcional para levantar un clúster de RabbitMQ. | `docker-compose.yml`, `infra/rabbitmq/join-cluster.sh`; C5 para confirmar que ambos nodos pertenecen al mismo clúster. |
| El proyecto debe incluir un archivo docker-compose funcional para levantar una arquitectura Kafka con Zookeeper y brokers. | `docker-compose.kafka-zk.yml` satisface la tecnología pedida: el [ensayo del 29 nov](5b13k-ensayo-local.md) registró tres brokers en ZooKeeper. Los Compose base, HA KRaft y de carga son entornos distintos; no sustituyen esa evidencia. |
| El proyecto debe incluir un archivo docker-compose funcional para levantar Kafka-ui y permitir la administración de brokers y tópicos | `docker-compose.yml`, perfil `kafka`, servicio `kafka-ui`; se observó `healthy`. Pendiente demostrar navegabilidad y capacidades/permisos de administración, con cambios solo en ambiente desechable. |

**Aspectos formales (p. 2, literales):**

- Formato: el backend debe corresponder a varios microservicios construidos en Java con Spring Boot, el frontend debe ser un componente Angular. Ambos tipos de componentes deben ser entregados como enlaces a Github.
- Medio de entrega: Copiar los enlaces de los repositorios de Github a AVA y enviar copia al correo del docente, en el plazo de entrega establecido.

**Orden de cierre:** confirmar el plazo en AVA; vincular evidencias a la versión que se entrega; completar la verificación de reintentos, políticas efectivas por tópico y rebalanceo de consumidores de negocio; cerrar las brechas de administración y cloud por separado.
