# Pedidos360 — Informe final EP5 y EP6

## 01. Identificación y corte

DSY1107 Desarrollo Cloud Native I · Pedidos360 · corte documental: **30-11-2026** · base local **`73927a0`**. El corte no es la fecha de entrega oficial. Confirmar el plazo en AVA; no se completan nombres ni datos académicos sin fuente.

## 02. Resumen ejecutivo

Se acredita en laboratorio el recorrido autenticado de creación y actualización de Pedidos y Productos hasta Kafka y auditoría PostgreSQL, con replay sin duplicación observada. Se documentan dos laboratorios Kafka de tres brokers, pruebas aisladas de AMQP y rollback, y rebalanceo de un grupo sintético. **No se acredita el E2E cloud ni la recuperación del RabbitMQ original.**

## 03. Alcance y lectura de estados

**PASS local**: resultado registrado para un entorno y caso precisos. **Histórico**: ensayo u observación anterior, no reejecutado ni confirmado al elaborar el informe. **Parcial**: evidencia real pero insuficiente para el requisito completo. **Bloqueado**: una dependencia impidió seguir. **No verificado**: sin prueba directa suficiente. **Declarado**: código, configuración o plan, no evidencia de ejecución. Se cruzan fuentes locales; no se ejecutan pruebas ni se consulta infraestructura en esta revisión. Los estados no equivalen a una calificación.

## 04. Caso de negocio

Pedidos registra el estado y total de la orden; Productos administra el catálogo y su stock. Los cambios se publican para permitir auditoría independiente de la API, y el streaming de Pedidos habilita una salida analítica adicional. La auditoría recibe eventos confirmados; no se usa como base transaccional de negocio.

## 05. Arquitectura lógica

```mermaid
flowchart LR
  SPA[Angular] --> BFF[BFF Spring]
  IDP[Proveedor OIDC según perfil] -. identidad .-> SPA
  BFF --> PED[Pedidos Spring]
  BFF --> PROD[Productos Spring]
  PED --> DB[(PostgreSQL: negocio y Outbox)]
  PROD --> DB
  DB --> REL[Relés según configuración]
  REL --> K[Kafka: Pedidos y Productos]
  K --> AUD[Consumidor de auditoría]
  AUD --> ADB[(Auditoría PostgreSQL)]
  K --> ANA[Kafka Streams: analítica Pedidos]
  PED -. ruta AMQP según perfil .-> R[RabbitMQ]
  PROD -. ruta AMQP según perfil .-> R
```

Diagrama lógico, no topología observada simultáneamente. [Arquitectura Kafka](../kafka/10-arquitectura-final.md) · Arquitectura cloud (referencia no incluida).

## 06. Angular, BFF y contratos HTTP

Angular presenta las vistas y agrega el bearer según el perfil; el BFF expone API de Pedidos/Productos, propaga bearer y correlación a los servicios. El recorrido local utiliza rutas `/api/pedidos` y `/api/productos`. No se traslada automáticamente ese contrato a Gateway: el mapping histórico perdió `/api`. Contrato de rutas (referencia no incluida).

## 07. Persistencia

Entidades y repositorios JPA persisten negocio; las tablas `consumer_event_audit` y `product_event_audit` registran procesamiento asíncrono. Hay evidencia SQL en PostgreSQL **local**. H2 corresponde a pruebas aisladas, no prueba el dialecto PostgreSQL ni el acceso efectivo a RDS. [Evidencia de escritura local](../demo/02-validacion-outbox.md).

## 08. Outbox transaccional

Con Outbox habilitado, mutación y captura comparten transacción; un relé posterior separa el commit de la entrega. Un fallo entre enviar y registrar confirmación permite replay: no se promete exactly-once de extremo a extremo. [Pedidos](../../backend/pedidos-service/OUTBOX.md) · [Productos](../../backend/productos-service/OUTBOX.md).

## 09. Rollback y AFTER_COMMIT

**PASS local**: dos casos seleccionados con Java 21, no la suite completa. En H2 con Outbox activo, el fallo posterior al `flush` revierte el estado y conserva los dos IDs previos de Outbox; antes del fallo se observaron cuatro filas. Con Outbox desactivado, el listener real no invoca el publicador simulado antes del commit ni tras rollback; sí tras commit. Sin PostgreSQL ni entrega AMQP en estos dos casos. [Detalle](../evaluaciones/5b13p1-rollback-observabilidad.md).

## 10. Contratos, claves y trazabilidad

`PedidoEvent` y `ProductoEvent` separan los DTO del modelo JPA. `eventId` identifica el evento; `correlationId` conecta pasos; `eventType` distingue la operación. La clave Kafka agrupa registros por agregado y el orden solo se garantiza dentro de una partición. [Consumidor de Productos](../kafka/28-consumidor-productos.md) · [E2E de negocio](../kafka/30-e2e-negocio.md).

## 11. Inventario de entornos Kafka

| Entorno | Evidencia y límite |
|---|---|
| Compose base | Histórico: un broker; 3 particiones/RF1 para los tópicos observados. No es HA. |
| ZooKeeper | Histórico: tres ZooKeeper y tres brokers; responde a la arquitectura literal de EP6. |
| KRaft HA | Histórico: tres procesos combinados broker/controlador; alternativa, no reemplazo literal de ZooKeeper. |
| Carga | Un broker RF1; resultados sintéticos separados de negocio y HA. |
| Phase 3 E2E | Tópicos y grupos aislados por ejecución; prueba de negocio, no evidencia de RF3 o cloud. |

[Inventario y comparación](../kafka/16-kafka-zookeeper-vs-kraft.md) · [Ensayo local](../evaluaciones/5b13k-ensayo-local.md).

## 12. ZooKeeper: arquitectura académica

Los tres miembros ZooKeeper forman el conjunto de coordinación; los tres brokers sirven particiones y replican datos. La mayoría del conjunto ZooKeeper es dos; no equivale al ISR de una partición. El ensayo del 29 de noviembre acredita metadatos y uso CLI, no el recorrido completo de aplicación sobre ZooKeeper. [Ensayo](../evaluaciones/5b13k-ensayo-local.md).

## 13. KRaft y failover

Los controladores KRaft gestionan el quorum de metadatos sin ZooKeeper; distinguir controlador activo y líder de partición. Hay **evidencia histórica** de failover de un broker en ambos laboratorios. No acredita pérdida simultánea de varios brokers ni tolerancia a caída del host común. [Replicación y failover](../kafka/17-replicacion-failover.md).

## 14. Tópicos, particiones, RF e ISR

`pedidos.eventos` y `productos.eventos`: **3 particiones / RF3 / ISR3** en estado sano observado en los laboratorios HA; **3/RF1** en el base. Las particiones permiten paralelismo; RF es el número de copias y el ISR es el conjunto de réplicas sincronizadas en ese momento. Con `acks=all`, `min.insync.replicas` condiciona la posibilidad de confirmar una escritura. [Capturas CLI](../kafka/evidencia-demo-ha-zk/).

## 15. Productores y consumidores Kafka

Pedidos y Productos publican DTO según su flujo; `pedidos-kafka-consumer` separa listeners tipados, servicios de auditoría y repositorios. Los grupos de ambos dominios pueden avanzar de forma independiente. La existencia del código no basta: la prueba funcional relaciona el registro Kafka y el efecto SQL. [Pipeline](../kafka/13-integracion-e2e.md).

## 16. Creación autenticada E2E

**Histórico local**: `2203ad1e` documentó creación por API con HTTP 201 en ambos dominios y correlación hasta Kafka y auditoría persistente. El login y el acceso del ensayo son locales, no Cognito real ni Gateway. [Creación, E2E y alcance](../kafka/evidencia-fase31-e2e/README.md).

## 17. Actualización y reinicio

**Histórico local**, ejecución `50c48ba9`: HTTP 200; Productos aumentó stock de 20 a 21 (`producto.stock.actualizado`); Pedidos cambió de `PENDIENTE` a `CONFIRMADO` (`pedido.actualizado`). Se registraron nuevas auditorías tras reiniciar el consumidor. No acredita cancelación ni fija un SLO temporal. [Resultado](../demo/10-eventos-update.md).

## 18. Replay e idempotencia

El replay conservó filas originales de auditoría mientras avanzaron offsets. En Productos, `(consumer_name, event_id)` y `ON CONFLICT DO NOTHING` hacen efectiva la deduplicación en el almacén; el UUID por sí solo no la garantiza. El intento `06e0fbd4` aporta solo al replay; no se usa para acreditar reinicio ni DLT. [Idempotencia](../kafka/29-idempotencia-productos.md) · [Comparación de ejecuciones](../evaluaciones/EP5-matriz-cumplimiento.md).

## 19. Resiliencia Kafka y DLT

**Histórico local**: `50c48ba9` observó JSON malformado en ambas DLT y offsets **3 → 4** sin nuevas filas de auditoría. **Parcial** para manejo integral de errores: falta traza de fallo transitorio, retry/backoff y procesamiento válido posterior al descarte. DLT es un tópico Kafka, no una cola AMQP. [DLT](../demo/13-kafka-dlt.md) · [Ejecución](../demo/10-eventos-update.md).

## 20. Kafka Admin

`kafka-admin-service` usa AdminClient. **Histórico**: seis pruebas por clúster (KRaft y ZooKeeper), MockMvc y JWT RS256 sintético con broker real: ciclo de vida de tópicos, configuración y consultas. Pendiente verificar eliminación de un override sin borrar el tópico y lag por API para un grupo con commits. No es prueba de HTTP externo ni de IdP real. [API](../kafka/22-api-administracion.md) · [Pruebas](../kafka/21-kafka-admin-service.md).

## 21. Kafka UI

**Parcial**: instancias locales documentadas en `19085` (KRaft) y `19185` (ZooKeeper). Respuesta HTTP o contenedor activo no acredita navegación ni creación visual de los dos tópicos 3P/RF3. Para presentación, contrastar la UI autorizada con el `describe` archivado y no fingir una captura faltante. [Matriz EP6](../evaluaciones/EP6-matriz-cumplimiento.md).

## 22. Retención y operación por flujo

Retención limita la ventana de replay; `cleanup.policy` decide borrado y/o compactación. En HA se declaran 168 h/1 GiB por defecto y `min.insync.replicas=2`; el tópico sintético de carga usó 24 h. El test Admin alteró retención sintética; no acredita overrides efectivos en tópicos de negocio, DLT o analítica. [Tuning](../kafka/06-tuning-carga.md) · [Inspección prevista](../evaluaciones/EP5-matriz-cumplimiento.md).

## 23. Groups, offsets y lag

Lag por partición = **offset final − offset confirmado**, en **registros**, no en milisegundos. Sin commit, no reportar cero como valor medido. Un grupo inactivo puede mostrar lag 0; por eso se requieren miembros y asignación además de offsets. Algunas notas históricas rotulan erróneamente el lag en ms. [Rebalanceo](../evaluaciones/5b13p1-rebalance.md) · [Inspección](../kafka/evidencias-final/infra/inspeccion.md).

## 24. Escalamiento y rebalanceo

**PASS local sintético**: con 3 particiones y RF1, salida ordenada y vuelta de un miembro movió la asignación **3 → 2 → 3**; la transición a dos miembros estables se observó en ~1,72 s. Por partición, confirmado/final/lag pasó de `2/2/0` a `2/4/2` y luego `4/4/0`. Se cotejaron **12 producidos y 12 consumidos**, sin duplicados observados. No prueba caída abrupta, failover de broker ni rebalanceo de consumidores de negocio. La escala histórica 1–4 dejó al cuarto miembro ocioso. [Traza primaria](../evaluaciones/5b13p1-rebalance.txt) · [Escalamiento](../kafka/35-escalamiento-horizontal.md).

## 25. Carga y límites de rendimiento

**Histórico sintético**: la fase 4.1 informa 100 mensajes/3 s (33,33 msg/s) y 1.000/4 s (250 msg/s) en RF1. Son tasas de esa prueba, no latencia extremo a extremo ni capacidad de producción. No se agregan resultados del árbol de trabajo no validados a la base. [Metodología y límites](../kafka/evidencia-fase4/README.md) · [Serie histórica separada](../kafka/38-pruebas-rendimiento.md).

## 26. Kafka Streams y casos de uso

Auditoría: trazabilidad persistente con grupos separados de los dominios. Analítica: topología Kafka Streams sobre eventos de Pedidos, con salida `pedidos.analytics`; no es uno de los dos tópicos evaluados. Justificar la ventana de replay por caso de uso sin atribuir retención efectiva no capturada. [Topología y pruebas](../../backend/pedidos-analytics-service/README.md).

## 27. RabbitMQ: entornos y disponibilidad

El broker académico aislado no es el RabbitMQ original. El Compose académico declara dos nodos; dos contenedores `Up` no prueban membresía en ejecución ni HA de colas. El primario original presentó problemas Khepri y el secundario llegó a reportarse solo. **No verificado** el cierre de membresía y failover aplicable a la entrega. [Diagnóstico](../evaluaciones/00-6-recuperacion-rabbitmq.md) · [Límites HA](../rabbitmq/05-limitaciones-ha.md).

## 28. RabbitMQ: exchanges, bindings y DLQ

| Exchange | Clave | Cola origen → DLQ | Evidencia del rechazo |
|---|---|---|---|
| `pedidos360.direct.exchange` | `pedido.creado` | `pedidos.eventos.queue` → `pedidos.eventos.dlq` | Listener real |
| `pedidos360.direct.exchange` | `producto.creado` | `productos.eventos.queue` → `productos.eventos.dlq` | Listener real |
| `pedidos360.topic.exchange` | `pedidos.pedido.creado` | `pedidos360.pedidos.cola` → `pedidos360.pedidos.dlq` | Listener de prueba |
| `pedidos360.topic.exchange` | `productos.producto.creado` | `pedidos360.productos.cola` → `pedidos360.productos.dlq` | Listener de prueba |

En las cuatro rutas aisladas se comprobó cuerpo íntegro, ID y `x-death` con `reason=rejected`, `count=1`. Falta el tercer par **de dominio**, auditoría; sumar DLQ directas no cubre esa brecha. [Resultados](../evaluaciones/5b13p1-dlq-retry.md).

## 29. Spring AMQP, ACK/NACK, retry y confirms

**PASS local aislado**: lotes distintos, **12/12** en reconciliación y **14/14** en el lote DLQ/retry, sin sumar como casos únicos. En listeners directos, tres intentos **totales** y dos intervalos medidos: Pedidos 504/503 ms, Productos 515/504 ms; rechazo final sin requeue. El `count=1` cuenta el dead-letter, no los intentos de aplicación. El lote verificó confirms de creación habilitados solo en test; el confirm del broker no es ACK de consumidor. El consumo válido sin DLQ no prueba por sí solo la llamada de canal `basicAck`. Productor y consumidor se ensayaron por separado, sin acreditar E2E unificado ni recuperación del clúster original. [Primer lote](../evaluaciones/5b13p1-reconciliacion.md) · [Segundo lote](../evaluaciones/5b13p1-dlq-retry.md).

## 30. RabbitMQ Admin

**Declarado**: `rabbitmq-admin-service` y pruebas de controlador/cliente; se documenta gestión de colas, exchanges y bindings. No se afirma que las seis altas y bajas estén acreditadas contra un broker real en este corte. [Módulo](../../backend/rabbitmq-admin-service/) · [Matriz EP5](../evaluaciones/EP5-matriz-cumplimiento.md).

## 31. Identidad, JWT y regresión local

El perfil Cognito opt-in de BFF tiene evidencia local con JWKS sintético y respuestas **401/403/200**. La regresión referenciada registró **34 pruebas Maven seleccionadas**, **18 pruebas Angular** y **dos builds**; no equivale a regresión de todos los módulos. El perfil permisivo no acredita una ruta protegida. No mostrar tokens completos ni confundir build con login OIDC desplegado. JWT Spring (referencia no incluida) · Angular (referencia no incluida) · Java 21 (referencia no incluida).

## 32. AWS: recursos observados y bloqueos

| Pieza | Estado al corte | Falta |
|---|---|---|
| Gateway/Cognito | **Parcial histórico**: stage/authorizer y discovery observados; negativos 401 y preflight OPTIONS 200. | Upstream identificado y prefijo correcto, scope compatible, GET positivo autenticado. |
| EC2/Spring | **Histórico parcial**: health local por SSM. | Recorrido HTTPS autenticado por Gateway. |
| RDS | **Histórico parcial**: privado, disponible y TCP desde EC2. | Consulta JPA/SQL efectiva desde el servicio; TCP no la prueba. |
| Angular cloud | **No verificado**. | Login, callback y llamadas autenticadas desde navegador desplegado. |
| Compose/brokers cloud | **No verificado**. | Ejecución acreditada en el host cloud autorizado. |
| Puerta A2 | **Bloqueada** por permisos IAM efectivos para ejecución/reversión y autorización pendiente. | Nueva aprobación y verificación de permisos antes de intervenir. |

Auditoría AWS (referencia no incluida) · SSM y TCP (referencia no incluida) · Upstream (referencia no incluida) · Contingencia IAM (referencia no incluida).

## 33. Matriz EP5 — Encargo

Resumen de los nueve indicadores, **sin estimar nota**. Los pesos son de la pauta; las instrucciones adicionales no tienen ponderación desglosada aquí. [Transcripción y matriz fuente](../evaluaciones/EP5-matriz-cumplimiento.md).

| ID | Peso | Evaluación de evidencia |
|---|---:|---|
| EP5-01 Configuración Kafka/Compose | 12% | Histórica local; no E2E de aplicación sobre ZooKeeper. |
| EP5-02 DTO y dos tópicos | 12% | Histórica local: creación y actualización de ambos dominios. |
| EP5-03 Administrador | 6% | Histórica local: API con Kafka real en ambos laboratorios. |
| EP5-04 Productores | 14% | Histórica local: contratos y confirmación de publicación en E2E. |
| EP5-05 Consumidores | 14% | Histórica local: listeners separados de auditoría SQL. |
| EP5-06 Errores | 12% | Parcial: DLT verificada, falta retry transitorio y continuidad posterior. |
| EP5-07 Políticas de tópicos | 12% | Parcial: metadatos HA y retención declarada, faltan políticas efectivas por flujo. |
| EP5-08 Consumer groups | 12% | Parcial: consumo e instrumentación; rebalanceo solo sintético. |
| EP5-09 Operaciones de administración | 6% | Histórica: API y CLI; no mutación de grupos ni lag con commits vía API. |

## 34. Matriz EP6 — Presentación

La evidencia técnica no sustituye la exposición individual ni las instrucciones específicas cloud, IAM y RabbitMQ. [Pauta y matriz fuente](../evaluaciones/EP6-matriz-cumplimiento.md).

| ID | Peso | Evidencia y tarea de presentación |
|---|---:|---|
| EP6-01 Arquitectura ZooKeeper | 10% | Laboratorio histórico; explicar roles/quorum y límite de un host. |
| EP6-02 Dos tópicos 3P/RF3 | 10% | CLI histórica; contrastar RF, ISR y paralelismo. |
| EP6-03 Kafka UI | 5% | Parcial; falta evidenciar navegación y creación visual. |
| EP6-04 Flujo completo | 12% | E2E local histórico; correlacionar una operación de punta a punta. |
| EP6-05 Diseño de eventos | 6% | Contratos y pruebas; anotar un evento sanitizado y su clave. |
| EP6-06 Reacción a eventos | 12% | Creación/UPDATE históricos; no hay serie de latencia E2E. |
| EP6-07 Administración | 15% | Parcial: Admin y CLI; completar retención efectiva. |
| EP6-08 Supervisión | 15% | PASS local sintético para asignación/lag; falta demostrar el recorrido oral. |
| EP6-09 Casos de uso | 15% | Auditoría y analítica documentadas; justificar grupos y replay por caso. |

## 35. Índice operativo de evidencias y reproducción

| Qué mostrar | Fuente local | Uso |
|---|---|---|
| E2E, replay, UPDATE, DLT | [Fase 3.1](../kafka/evidencia-fase31-e2e/README.md) y [UPDATE](../demo/10-eventos-update.md) | Citar ID de ejecución y distinguir ensayos. |
| Rollback y AMQP | [Rollback](../evaluaciones/5b13p1-rollback-observabilidad.md), [Surefire y guardas](../evaluaciones/5b13p1-dlq-retry.md) | H2 y vhost exclusivo; los XML bajo `target/` son artefactos locales, no garantía de publicación. |
| Kafka HA y grupos | [Capturas HA](../kafka/evidencia-demo-ha-zk/) y [traza de rebalanceo](../evaluaciones/5b13p1-rebalance.txt) | Separar failover de broker de rebalanceo de consumidor. |
| Cloud | Evidencias AWS fechadas (referencia no incluida) y contingencia (referencia no incluida) | Mostrar como histórico, no acceso en vivo. |

La inspección autorizada en un laboratorio existente puede usar `git rev-parse --short HEAD`, `docker compose ... ps`, `kafka-topics.sh --describe` y `kafka-consumer-groups.sh --describe`. Los procedimientos que crean datos o recursos requieren un laboratorio desechable autorizado; no aplicar cambios ni borrar volúmenes para demostrar el informe.

## 36. Guion de presentación y contingencia

**8 minutos**: 0–1 arquitectura; 1–2 ZooKeeper/KRaft y RF3; 2–3 creación/UPDATE y Outbox; 3–4 replay/DLT; 4–5 Admin/UI/lag; 5–6 AMQP y límites; 6–7 JWT/AWS; 7–8 brechas y preguntas. Ruta **C** si existe laboratorio local autorizado; ruta **D** (evidencias archivadas) si falla una dependencia. No intentar recuperar clústeres ni activar IAM durante la presentación. Decisión C/D (referencia no incluida).

## 37. Riesgos, pendientes y criterios de cierre

| Prioridad | Pendiente | Evidencia de cierre exigida |
|---|---|---|
| P0 | Gateway/IDaaS/Angular/RDS y Compose cloud | Autorización efectiva, login en navegador y GET autenticado correlacionado a JPA; inventario y estado del lab cloud. |
| P0 | RabbitMQ académico como clúster y tercer par de dominio | `cluster_status` con ambos miembros y entrega controlada a DLQ de auditoría; no inferir HA por membresía. |
| P1 | Kafka UI y políticas efectivas | Captura de creación/navegación RF3; describir retención y cleanup efectivos por tópico. |
| P1 | Error transitorio y rebalanceo de negocio | Traza retry/backoff + evento válido posterior; muestra correlacionada de grupos y auditoría de negocio. |
| P1 | Administradores | Ciclo de vida AMQP contra broker aislado; restablecer un override Kafka sin borrar el tópico. |

[Riesgos y bloqueos](../evaluaciones/RIESGOS-Y-BLOQUEOS.md). Sanitizar logs y capturas; no incluir secretos, bearer, credenciales ni datos personales.

## 38. Cierre de entrega y estado Git

La base de referencia es local, `73927a0`. `origin` figura configurado como `https://github.com/quietinfosec/EV1-CloudNative-Pedidos360.git`; eso no acredita existencia pública, visibilidad, sincronización, publicación de la base ni de este informe. Los enlaces locales tampoco prueban que sus artefactos estén en remoto. Quedan pendientes la validación del acceso a la revisión entregable y el envío formal por los canales de la pauta. Esta intervención solo agrega el informe: **sin commit, push, despliegue ni cambios de infraestructura**.
