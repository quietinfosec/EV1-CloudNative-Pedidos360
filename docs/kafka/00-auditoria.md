# Auditoría técnica de Pedidos360 para integración Kafka

- **Repositorio:** `quietinfosec/EV1-CloudNative-Pedidos360`
- **Rama auditada:** `main`
- **Commit inspeccionado:** `be8c9b100d3e0b59095546e283a127b42ef37d0f`
- **Fecha de auditoría:** 2026-11-09
- **Alcance:** inventario del código y configuración, mensajería, seguridad, infraestructura y pruebas actuales. No se implementó Kafka ni se modificó código de aplicación.

## 1. Resumen ejecutivo

El repositorio contiene cuatro aplicaciones Spring Boot independientes y una SPA Angular:

1. `bff-service`: fachada HTTP, validación JWT y propagación del bearer hacia servicios internos.
2. `pedidos-service`: CRUD JPA de pedidos, eventos de dominio y consumidores RabbitMQ.
3. `productos-service`: CRUD JPA de productos, eventos de dominio y consumidores RabbitMQ.
4. `rabbitmq-admin-service`: administración/observabilidad de RabbitMQ mediante su Management API.
5. `frontend/pedidos360-web`: Angular SPA con OIDC.

Los servicios de dominio registran eventos durante la transacción y los publican con `@TransactionalEventListener(phase = AFTER_COMMIT)`. La implementación actual selecciona RabbitMQ por defecto o SQS mediante `messaging.provider`; no existe Kafka en el código auditado.

El principal riesgo para una futura integración Kafka es de confiabilidad: `AFTER_COMMIT` evita publicar antes de confirmar la transacción, pero el fallo posterior del broker solo se registra. No se identificó outbox persistente ni recuperación posterior. Además, los publishers realizan envíos separados al exchange directo y al topic de RabbitMQ, por lo que puede existir publicación parcial.

**Pruebas ejecutadas en esta auditoría:** el primer intento carecía de `JAVA_HOME`; una ejecución posterior encontró JDK 21 y ejecutó los cuatro módulos. BFF y admin terminaron correctamente; pedidos y productos reportaron errores de conexión a RabbitMQ. El frontend no se ejecutó porque `ng` no estaba disponible. Véase el detalle en la sección 8; las cifras históricas del README no son resultados de esta ejecución.

## 2. Inventario de módulos, versiones y dependencias

No hay POM agregador: cada aplicación tiene su `pom.xml` independiente.

| Aplicación | Ruta | Puerto documentado | Versión real observada | Dependencias relevantes |
|---|---|---:|---|---|
| BFF | `backend/bff-service` | 8080 | Spring Boot 3.3.4, Java 21, `0.0.1-SNAPSHOT` | Web, Validation, Actuator, Security, OAuth2 Resource Server, tests |
| Pedidos | `backend/pedidos-service` | 8081 | Spring Boot 3.3.4, Java 21, `0.0.1-SNAPSHOT` | Web, Validation, Actuator, Data JPA, PostgreSQL runtime, H2 test, Security/OAuth2, AMQP, Spring Retry, AWS SDK SQS 2.31.26 |
| Productos | `backend/productos-service` | 8082 | Spring Boot 3.3.4, Java 21, `0.0.1-SNAPSHOT` | Igual que pedidos salvo el dominio |
| Rabbit admin | `backend/rabbitmq-admin-service` | 8083 | Spring Boot 3.3.4, Java 21, `0.0.1-SNAPSHOT` | Web, Validation, Actuator, Security, OAuth2 Resource Server, tests |
| Frontend | `frontend/pedidos360-web` | 4200 desarrollo | Angular `^22.1.0`, CLI/build `^22.1.7`, TypeScript `~6.0.2` | `oidc-client-ts ^3.5.0`, RxJS `~7.8.0`, Vitest `^4.1.12` |

Fuentes: los cuatro `backend/*/pom.xml` y `frontend/pedidos360-web/package.json`.

Observación: las versiones administradas por el parent Spring Boot no aparecen fijadas individualmente en los POM. No se debe inferir una versión exacta de Spring AMQP, Spring Security o Hibernate sin resolver el árbol Maven.

## 3. Arquitectura actual

```text
Angular :4200
   │ OIDC / Bearer JWT
   ▼
BFF :8080  ── RestClient ──► pedidos-service :8081 ── PostgreSQL
   │                         └─ RabbitMQ / SQS publisher y Rabbit consumers
   └──────── RestClient ──► productos-service :8082 ─ PostgreSQL
                             └─ RabbitMQ / SQS publisher y Rabbit consumers

rabbitmq-admin-service :8083 ── RabbitMQ Management HTTP API
```

El BFF no accede directamente a la base de datos. Los dos servicios de dominio sí usan JPA/PostgreSQL. Los microservicios se ejecutan desde el host; `docker-compose.yml` no los convierte en contenedores.

## 4. BFF, JWT y autorización

### BFF

`backend/bff-service/src/main/java/cl/duoc/pedidos360/bff/config/SecurityConfig.java` configura un OAuth2 Resource Server stateless. Las reglas observadas son:

- públicos: `/api/health`, Actuator health/info, `OPTIONS` y GET de productos;
- autenticados: escrituras de productos y todas las rutas de pedidos;
- resto: autenticado.

El decoder usa el JWKS configurado y agrega validación de issuer y audience cuando esas propiedades están presentes. En `application-local.properties` se configuran los valores de Keycloak; en `application-aws.properties`, `AZURE_JWKS_URI`, `AZURE_ISSUER_URI` y `AZURE_API_AUDIENCE` se inyectan por entorno, pero issuer/audience tienen valores vacíos por defecto.

`BffClientConfig.java` y `BearerTokenPropagationInterceptor.java` configuran `RestClient`, con timeout documentado de conexión de 3 s y lectura de 5 s, y propagan el bearer del `SecurityContext` a los downstream.

### Servicios internos

`pedidos-service` y `productos-service` tienen `SecurityConfig` propio. En modo seguro exigen JWT salvo health/OPTIONS; en perfil local se observa `pedidos360.security.require-auth=false`, modo permisivo explícito. Sus decoders construidos desde JWKS no reproducen en el código revisado la validación explícita de issuer/audience del BFF.

Esto exige pruebas de extremo a extremo: un GET público de productos en el BFF puede llegar sin bearer a un downstream que esté en modo seguro. También debe revisarse el aislamiento de pedidos: `PedidoController` admite consultas por usuario proporcionado en la petición y la autenticación por sí sola no demuestra autorización por propietario.

Para Kafka, la identidad JWT no debe propagarse automáticamente a eventos salvo que exista una decisión de seguridad y contrato: los eventos actuales contienen `usuarioId`, y los headers/claims pueden contener datos sensibles. Kafka debe usar credenciales de broker, ACL y TLS/SASL en ambientes reales; no debe depender del JWT de usuario para autenticarse ante Kafka.

## 5. RabbitMQ, SQS y proveedores

### RabbitMQ

El valor por defecto es `messaging.provider=rabbitmq`. En ambos dominios se localizan configuraciones `RabbitMQConfig`, publishers y consumers condicionados a RabbitMQ.

Topología declarada por Spring, con nombres definidos en `RabbitMQConfig.java`:

- direct exchange: `pedidos360.direct.exchange`;
- topic exchange: `pedidos360.topic.exchange`;
- dead-letter exchange: `pedidos360.dlx`;
- colas directas heredadas de eventos/errores por dominio;
- colas de dominio `pedidos360.pedidos.cola`, `pedidos360.productos.cola`, `pedidos360.auditoria.cola` y sus DLQ;
- binding topic de pedidos `pedidos.pedido.#`, binding de productos equivalente en la configuración de productos y auditoría `#`;
- eventos normales publicados al exchange directo y al topic; errores quedan fuera del topic según los publishers revisados.

Los consumidores incluyen `PedidoEventConsumer`, `PedidosColaConsumer`, `AuditoriaEventConsumer`, y equivalentes de productos. Los métodos `@RabbitListener` validan/registran mensajes y los handlers manuales usan `basicAck`; ante fallo después de los reintentos usan `basicNack(..., requeue=false)`. La política de `RetryTemplate` revisada es de 3 intentos y backoff fijo de 500 ms. También hay propiedades de listener RabbitMQ en los perfiles/base; se debe tomar la configuración efectiva del perfil al ejecutar.

`rabbitmq-admin-service` usa la Management API, requiere `ROLE_ADMIN` para `/admin/**` y no es un componente Kafka.

### SQS / ElasticMQ

Pedidos y productos tienen adaptadores SQS:

- `pedidos-service/.../messaging/SqsEventPublisher.java` y `SqsConfig.java`;
- `productos-service/.../messaging/SqsProductoEventPublisher.java` y `SqsConfig.java`.

`docker-compose.yml` incorpora ElasticMQ `softwaremill/elasticmq-native:1.6.11` en `127.0.0.1:9324`. El cliente SQS observado apunta al endpoint local y usa configuración de credenciales local. Se localizaron publishers SQS, pero los consumers principales localizados son `@RabbitListener`; no se debe asumir paridad de consumo, fan-out o DLQ entre ambos proveedores.

La selección actual por `messaging.provider` es excluyente para publishers/listeners. Por eso Kafka no debe introducirse simplemente como otro valor si el objetivo es coexistir con RabbitMQ: ese cambio apagaría los beans RabbitMQ condicionados. La activación Kafka debe ser una capacidad independiente, opt-in y con estados de entrega separados.

## 6. Eventos, AFTER_COMMIT y riesgos de entrega

### Pedidos

`PedidoServiceImpl` publica eventos internos tras crear, actualizar o cancelar:

- `pedido.creado`;
- `pedido.actualizado`;
- `pedido.cancelado`.

La eliminación física no registra evento en el código revisado. `PedidoDomainEventListener` escucha con `AFTER_COMMIT`, construye `PedidoEvent` y delega al `EventPublisher` activo. El payload observado incluye `eventId`, `eventType`, `eventVersion`, `occurredAt`, `pedidoId`, estado, usuario, total y `correlationId`.

### Productos

`ProductoServiceImpl` publica:

- `producto.creado`;
- `producto.stock.actualizado` cuando cambia stock;
- `producto.actualizado` cuando no cambia stock.

La eliminación lógica no registra evento en el código revisado. `ProductoDomainEventListener` realiza el equivalente para `ProductoEvent`.

### Riesgos

1. Tras el commit, un fallo del proceso o del broker puede dejar el evento confirmado en BD pero no publicado; el listener captura la excepción y la registra.
2. El mismo publisher puede enviar al exchange directo y al topic en llamadas separadas; puede haber publicación parcial.
3. El eventId se genera en el objeto de integración actual; para una futura entrega por dos destinos debe persistirse una identidad estable antes del relé/reintento.
4. Kafka no debe recibir un segundo envío independiente desde el listener si se agrega una outbox, porque produciría duplicados no controlados.

## 7. Docker Compose, puertos y persistencia

`docker-compose.yml` define una red externa `pedidos360-network`, por lo que esa red debe existir antes de levantar el compose si Docker Compose no la crea en el entorno usado.

| Componente | Imagen/tecnología | Puerto host | Persistencia/nota |
|---|---|---:|---|
| PostgreSQL | `postgres:16-alpine` | `127.0.0.1:55432` → 5432 | volumen `postgres_data` |
| RabbitMQ nodo 1 | `rabbitmq:4.2-management` | AMQP 5672, UI 15672 | volumen `rabbitmq_data` |
| RabbitMQ nodo 2 | `rabbitmq:4.2-management` | host 5673/15673 → contenedor 5672/15672 | volumen `rabbitmq2_data` |
| Keycloak | `quay.io/keycloak/keycloak:26.2` | host 8180 → 8080 | realm importado desde `infra/keycloak` |
| ElasticMQ | `softwaremill/elasticmq-native:1.6.11` | 9324 | configuración `infra/elasticmq/elasticmq.conf` |
| BFF | host | 8080 | no está en Compose |
| Pedidos | host | 8081 | no está en Compose |
| Productos | host | 8082 | no está en Compose |
| Admin RabbitMQ | host | 8083 | no está en Compose |

El perfil local documenta PostgreSQL en el host/puerto del Compose mediante variables; debe comprobarse que `DB_PORT=55432` esté efectivamente presente, porque el puerto publicado no es el estándar 5432. En AWS el datasource se parametriza con `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME` y `DB_PASSWORD`. La estrategia observada es `ddl-auto=update` en configuración AWS; no equivale a migraciones versionadas.

No hay servicio Kafka en Compose actualmente.

## 8. Tests existentes y resultado de esta auditoría

### Inventario observado

- Tests Maven en `backend/*/src/test` para BFF, administración, pedidos y productos.
- Tests de listeners, publishers, ACK/NACK, topología/DLQ y seguridad; también hay tests etiquetados `postgres` excluidos por defecto en pedidos y productos mediante Surefire.
- Frontend declara `npm test` (`ng test --watch=false`) y `npm run build`.

El README contiene una tabla histórica con resultados fechados 2026-10-25: BFF 22, admin 28, pedidos 69, productos 69, frontend 9 y smoke OIDC 6. Es evidencia documental previa, no una ejecución de esta auditoría.

### Comandos realmente ejecutados

Se intentó, en paralelo, ejecutar:

```powershell
backend/bff-service/.\mvnw.cmd test
backend/rabbitmq-admin-service/.\mvnw.cmd test
backend/pedidos-service/.\mvnw.cmd test
backend/productos-service/.\mvnw.cmd test
frontend/pedidos360-web/npm test -- --run
frontend/pedidos360-web/npm run build
```

> Los wrappers Maven se invocaron desde cada directorio como ``.\mvnw.cmd test``; el frontend se intentó con ``npm test -- --run`` y ``npm run build``.

Resultados observados:

| Suite | Resultado actual | Motivo |
|---|---|---|
| `bff-service` Maven | **No ejecutada** | `JAVA_HOME not found in your environment` |
| `rabbitmq-admin-service` Maven | **No ejecutada** | `JAVA_HOME not found in your environment` |
| `pedidos-service` Maven | **No ejecutada** | `JAVA_HOME not found in your environment` |
| `productos-service` Maven | **No ejecutada** | `JAVA_HOME not found in your environment` |
| Frontend tests | **No ejecutados** | `ng` no se reconoce como comando; dependencias/CLI no disponibles en el entorno |
| Frontend build | **No ejecutado** | `ng` no se reconoce como comando |

Posteriormente se localizó JDK **21.0.12.1** y se ejecutaron `mvnw.cmd -q test` en cada módulo, con pedidos y productos secuenciales. BFF y admin terminaron con código 0 (sin conteo por modo silencioso); pedidos ejecutó 69 pruebas, 0 fallos y 10 errores; productos 69 pruebas, 0 fallos y 11 errores. Los errores fueron conexiones rechazadas a RabbitMQ en `127.0.0.1:5672`. Los tests etiquetados `postgres` permanecieron excluidos. `docker compose config --services` y `docker compose config --quiet` terminaron correctamente, pero `docker ps` falló por falta de conexión al daemon. No se verificó salud ni conectividad real de contenedores.

## 9. Arquitectura y archivos que deberán modificarse para Kafka

No se deben modificar todavía para esta tarea. Son el mapa de impacto esperado:

### Cambios de build

- `backend/pedidos-service/pom.xml` y `backend/productos-service/pom.xml`: dependencia Spring Kafka compatible con el BOM de Spring Boot 3.3.4, más dependencias de test si se usa broker real.
- No es necesario añadir Kafka al BFF ni a `rabbitmq-admin-service` para la primera fase, salvo que se decida que alguno publique/consuma eventos.

### Eventos y persistencia

- `PedidoServiceImpl.java` y `ProductoServiceImpl.java`: registrar evento/outbox en la misma transacción del agregado.
- `PedidoDomainEvent.java`, `PedidoEvent.java`, `ProductoDomainEvent.java`, `ProductoEvent.java`: contrato versionado, eventId estable, fecha y correlación.
- Nuevas clases de entidad/repositorio/relé Kafka y migración de esquema: aún **no existen**; deben diseñarse e implementarse, no presumirse existentes.
- `PedidoDomainEventListener.java` y `ProductoDomainEventListener.java`: migración coordinada para que no haya publicación duplicada entre listener actual y relé outbox.

### Adaptadores actuales que deben conservarse

- `pedidos-service/.../messaging/EventPublisher.java`, `RabbitEventPublisher.java`, `SqsEventPublisher.java`;
- `productos-service/.../event/ProductoPublisher.java`, `ProductoEventPublisher.java`, `.../messaging/SqsProductoEventPublisher.java`;
- configuraciones RabbitMQ y consumers existentes.

Kafka debe añadirse como canal separado, sin eliminar RabbitMQ, SQS ni sus pruebas.

### Configuración/infraestructura

- `backend/pedidos-service/src/main/resources/application*.properties`;
- `backend/productos-service/src/main/resources/application*.properties`;
- `docker-compose.yml`, `.env.example` y documentación/scripts de operación, solo para un broker Kafka opcional y variables externas.

No debe cambiarse la autenticación JWT del BFF para introducir Kafka. Sí debe documentarse la separación entre credenciales JWT de usuario y autenticación ACL/TLS/SASL del broker.

### Tests

Ampliar los tests de ambos dominios con transacción/outbox, entrega independiente por destino, duplicados, reintentos, caída del broker, serialización, particionamiento por ID y DLT. Los tests RabbitMQ, SQS, BFF, seguridad y frontend deben permanecer como regresión.

## 10. Conclusión y recomendación

La integración segura es incremental: primero establecer una línea base ejecutable; después añadir Kafka opcional y aislado; luego introducir outbox transaccional y un relé con estado de entrega por RabbitMQ/SQS y Kafka; finalmente validar consumidores Kafka en sombra antes de darles efectos de negocio.

No se recomienda:

- reemplazar `messaging.provider=rabbitmq` por `kafka`;
- eliminar RabbitMQ o sus consumers;
- publicar Kafka directamente desde un segundo `AFTER_COMMIT` sin outbox;
- suponer que SQS implementa los consumers/fan-out de Rabbit;
- afirmar que las cifras históricas del README son pruebas actuales.

El diseño detallado por fases, criterios de aceptación, rollback, seguridad y archivos está en [`01-plan-implementacion.md`](01-plan-implementacion.md).
