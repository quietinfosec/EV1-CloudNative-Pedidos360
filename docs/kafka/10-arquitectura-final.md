# Arquitectura final AS IS: Pedidos360 y Kafka

## Alcance y lectura de evidencias

Este documento describe el código y la configuración presentes, no una arquitectura de producción certificada. **Implementado** significa observable en archivos; **validado** significa limitado a la prueba y entorno que se citan. La auditoría inicial de [00-auditoria.md](00-auditoria.md) es histórica y sus afirmaciones anteriores a Kafka no describen por sí solas el estado final. Esta documentación no ejecutó pruebas adicionales.

```mermaid
flowchart LR
    U[Usuario / Angular SPA] -->|OIDC| IDP[Keycloak local / proveedor OIDC]
    U -->|Bearer JWT| BFF[BFF HTTP]
    BFF -->|Bearer| P[Pedidos service]
    BFF -->|Bearer| PR[Productos service]
    P --> DB[(PostgreSQL)]
    PR --> DB
    P -->|AFTER_COMMIT, proveedor seleccionado| MSG[RabbitMQ o SQS]
    PR -->|AFTER_COMMIT, proveedor seleccionado| MSG
    P -.->|AFTER_COMMIT, opt-in, best-effort| K[(pedidos.eventos)]
    K --> ST[Kafka Streams analytics]
    ST --> A[(pedidos.analytics)]
    K -.->|consumidor independiente opt-in| C[Auditoría Kafka]
    C --> AUD[(BD de auditoría dedicada)]
    C -->|errores recuperados| DLT[(pedidos.eventos.DLT)]
    ADM[RabbitMQ admin] -->|Management API solo RabbitMQ| RAB[RabbitMQ]
```

El diagrama muestra conexiones configurables, no servicios necesariamente activos. El destino DLT depende del topic de origen configurado; el enlace dibujado es el caso `pedidos.eventos`. El admin gestiona RabbitMQ, no SQS ni Kafka. Analytics y auditoría son consumidores independientes: la DLT del segundo **no** protege Streams.

## Dominios, JWT y canales existentes

- `frontend/pedidos360-web` usa OIDC; `backend/bff-service` expone la fachada HTTP, valida JWT y propaga el bearer a pedidos y productos. El BFF configura validación de issuer/audience cuando sus propiedades existen; no asumir que están obligatoriamente configuradas en todos los perfiles. Fuentes: `backend/bff-service/src/main/java/cl/duoc/pedidos360/bff/config/SecurityConfig.java`, `BffClientConfig.java` y `BearerTokenPropagationInterceptor.java` bajo el árbol Java del BFF; [auditoría, sección 4](00-auditoria.md#4-bff-jwt-y-autorización).
- `backend/pedidos-service` y `backend/productos-service` son dominios JPA independientes que usan PostgreSQL; el Compose local configura una misma base para ambos. Los servicios tienen seguridad propia; el perfil local permisivo no equivale a protección productiva. La autenticación no demuestra autorización por propietario. Consultar `docker-compose.yml` y las clases `SecurityConfig` de cada dominio.
- `messaging.provider` selecciona RabbitMQ por defecto o SQS para los adaptadores existentes; no se reemplazan por Kafka. Rabbit publica por exchanges direct y topic mediante envíos separados; SQS no debe considerarse equivalente en consumo o fan-out. `backend/rabbitmq-admin-service` usa la API de administración RabbitMQ. Ver [00-auditoria.md](00-auditoria.md), secciones 5 y 6, y `backend/*/src/main/java`.
- Pedidos emite eventos internos de creación, actualización y cancelación; el borrado físico no genera evento. Productos emite creación y actualización, incluida actualización de stock; su eliminación lógica no genera evento. **No se identifica productor Kafka de productos**: crear `productos.eventos` no lo conecta al dominio. Fuentes: `PedidoServiceImpl`, `ProductoServiceImpl` y sus listeners en los respectivos módulos; [04-pipeline-e2e.md](04-pipeline-e2e.md).

## Publicación Kafka y límites transaccionales

`backend/pedidos-service/src/main/java/cl/duoc/pedidos360/pedidos/event/PedidoKafkaEventListener.java` agrega una publicación independiente, condicionada por `messaging.kafka.enabled` (`KAFKA_PUBLISH_ENABLED`, desactivada por defecto; ver `backend/pedidos-service/src/main/resources/application.properties`). Escucha `AFTER_COMMIT`, serializa `PedidoEvent` JSON y envía a `pedidos.eventos` por defecto con clave `pedidoId` en texto. Rabbit/SQS y Kafka comparten `eventId` y fecha del evento interno; el payload incluye estado, usuario, total y correlación. El productor configura `acks=all` e idempotencia, no una transacción distribuida.

El commit JPA ocurre antes del envío asíncrono: caída del proceso, error de serialización o indisponibilidad Kafka pueden dejar la BD confirmada sin evento. Se registra el fallo, pero **no hay outbox transaccional ni recuperación durable**. Tampoco se garantiza orden de commits concurrentes ni deduplicación extremo a extremo; la clave solo mantiene la asignación por pedido mientras no cambie el particionado. `occurredAt` es `LocalDateTime` sin zona, y la correlación puede ser nula. Ver [04-pipeline-e2e.md](04-pipeline-e2e.md) y [05-escalamiento-lag.md](05-escalamiento-lag.md).

## Procesamiento y DLT real

| Componente | Implementado | Alcance y límites |
|---|---|---|
| Analytics | `backend/pedidos-analytics-service/src/main/java/cl/duoc/pedidos360/analytics/AnalyticsTopology.java` consume `pedidos.eventos`, valida y filtra creados/actualizados, reagrupa por estado, materializa store y publica a `pedidos.analytics`. | Cuenta **eventos**, no pedidos únicos ni stock actual; duplicados inflan el conteo. Cancelaciones y registros inválidos se descartan; no van a DLT. `exactly_once_v2` cubre procesamiento/salida Streams, no PostgreSQL→Kafka ni duplicados previos. Leer salida con `read_committed`. Topics internos de repartición y changelog pertenecen al application ID. |
| Consumidor de auditoría | `backend/pedidos-kafka-consumer` es independiente y opt-in; `PedidoListener`, `KafkaConfig` y `AuditService` validan, manejan errores y registran `eventId` en tabla `consumer_event_audit`. | Requiere datasource dedicado y configuración explícita; no modificar pedidos. PK protege duplicados, pero BD y offset no son transacción distribuida y puede haber redelivery. Concurrencia PostgreSQL real no validada. |
| DLT del consumidor | `DeadLetterPublishingRecoverer` en `KafkaConfig` apunta a `<origen>.DLT` con la misma partición; errores permanentes no se reintentan y otros usan backoff antes de recuperar. El envío fallido a DLT no se trata como recuperación exitosa. | DLT debe tener al menos tantas particiones como origen. Es un mecanismo del consumidor de auditoría, no de Streams ni del productor; no recupera eventos perdidos antes de llegar a Kafka. No existe replay administrativo seguro. |

La prueba con broker real aislado documentada en [07-resiliencia.md](07-resiliencia.md) observó JSON malformado y payload inválido en DLT, y duplicado secuencial con una fila en H2. No comprobó todos los headers, avance de offsets, caída del broker, fallo de publicación a DLT, replay ni PostgreSQL real. `correlationId` en payload no se ha demostrado como header DLT.

## Topics y despliegues

| Topic | Propósito real | Laboratorio local normal |
|---|---|---|
| `pedidos.eventos` | Entrada publicada por pedidos si se habilita Kafka | 3 particiones, RF 1 previstos por `scripts/kafka-up.*` |
| `pedidos.analytics` | Salida acumulativa por estado de Streams | 3 particiones, RF 1 previstos |
| `pedidos.eventos.DLT` | Destino del consumidor de auditoría cuando su origen es `pedidos.eventos` | 3 particiones, RF 1 previstos; no es DLT de Streams |
| `productos.eventos`, `productos.eventos.DLT` | Topics preparados, sin productor Kafka de productos identificado | 3 particiones, RF 1 previstos; no implican flujo operativo |
| Internos Streams | Repartición y changelog bajo el application ID | Gestionados por Streams; RF configurable |

`docker-compose.yml` ofrece perfil Kafka opcional: un broker KRaft, `kafka:9092` interno, `localhost:9094` desde host y UI `localhost:8085`, con volumen propio y autocreación general desactivada. RF 1 **no** aporta tolerancia a caída del broker. Los scripts crean/verifican topics sin reconciliar los existentes; la configuración declarada no demuestra que el broker o los topics normales hayan arrancado. Ver [02-infraestructura.md](02-infraestructura.md).

`docker-compose.kafka-ha.yml` define un **laboratorio independiente**, con red y volúmenes propios, tres brokers/controladores, puertos host 19094–19096, RF por defecto 3 y `min.insync.replicas=2`; offsets y transacciones también están configurados con RF 3. Los topics deben crearse explícitamente con RF 3 y comprobar sus réplicas/ISR; no se migran datos del broker normal. Con `acks=all`, ISR suficiente y quorum sano se pretende tolerar una caída, pero **no se ha validado failover** y los tres nodos en un solo host comparten fallos: no es HA de producción. Ver [05-escalamiento-lag.md](05-escalamiento-lag.md).

## Seguridad y operación

JWT protege HTTP según configuración efectiva; no es credencial de broker ni debe copiarse al evento. Kafka local y HA usan PLAINTEXT, sin ACL/TLS configuradas, y la UI local carece de autenticación: solo laboratorio en loopback. Antes de producción exigir TLS/SASL, ACL de mínimo privilegio por productor, grupo y topic, secretos gestionados, control de red y política de retención. Eventos incluyen identificador de usuario y DLT puede contener payload original y trazas: restringir acceso, logs y retención; usar datos de prueba. Analytics expone métricas locales sin autenticación: no publicarlas sin protección. Ver `docker-compose.yml`, `docker-compose.kafka-ha.yml`, [04-pipeline-e2e.md](04-pipeline-e2e.md) y [07-resiliencia.md](07-resiliencia.md).

## Validación disponible y pendientes

- **Pruebas de código:** [04-pipeline-e2e.md](04-pipeline-e2e.md) registra 15 pruebas seleccionadas de pedidos con mocks y una de `TopologyTestDriver`; no acreditan transacción JPA→broker. El E2E opt-in allí estaba omitido y, aun ejecutado, usa productor de prueba, no API real.
- **Broker de laboratorio:** [06-tuning-carga.md](06-tuning-carga.md) documenta ocho ejecuciones con mensajes sintéticos, RF 1 y `lab.load.*`; no prueban throughput de negocio ni alta disponibilidad. [07-resiliencia.md](07-resiliencia.md) documenta la prueba acotada de DLT/H2 citada arriba. Son laboratorios distintos del Compose Kafka normal y HA.
- **Regresión:** `docs/kafka/evidencias-final/backend/resumen.txt` registra para pedidos 72 pruebas, 10 errores y salida 1; no presentar la suite completa como aprobada. Los resultados y fechas de otras suites deben consultarse en sus logs, no inferirse.
- **Pendiente E2E real:** levantar infraestructura aislada, crear/actualizar pedido por HTTP, comprobar commit, evento por clave, analytics con `read_committed`, coexistencia Rabbit y escrituras de BD. Probar reinicio y restauración de stores, concurrencia y orden.
- **Pendiente resiliencia:** outbox transaccional y estrategia de entrega/deduplicación; DLT propia para Streams; pruebas de reintentos, DLT inaccesible, offsets, reinicio y concurrencia con PostgreSQL; diseño y autorización de replay sin inflar contadores.
- **Pendiente operación:** verificar clúster HA con caída y recuperación, ISR y quorum; lag, rebalances y métricas; políticas de retención y recuperación; TLS/SASL/ACL, issuer/audience y autorización por propietario. No interpretar configuración o procedimientos pendientes como resultados ejecutados.
