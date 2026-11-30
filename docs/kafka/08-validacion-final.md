# Validación integral final — Pedidos360 Kafka

**Fecha:** 2026-11-09. **Revisión:** `be8c9b100d3e0b59095546e283a127b42ef37d0f` (`main`) más modificaciones locales **sin commit**. No es una certificación de producción. `PASS` exige una prueba realizada dentro del alcance descrito; `FAIL` significa requisito no cumplido o prueba ejecutada fallida; `BLOCKED` significa no ejecutado o evidencia insuficiente. No se borraron datos. Se descargaron imágenes RabbitMQ y Keycloak para preparar el E2E; no se iniciaron sus contenedores. Las instantáneas reflejan el momento de ejecución, no necesariamente el estado posterior.

## Resumen ejecutivo

**Dictamen: NO APROBADO como validación integral ni para producción.** Se ejecutaron los tests Maven de siete módulos y la suite frontend; pedidos y productos fallaron al no existir RabbitMQ activo. El Kafka de carga estaba saludable y fue inspeccionado, pero no el Kafka del Compose normal, PostgreSQL, Keycloak ni RabbitMQ. El E2E autenticado completo no se ejecutó; el replay seguro no está implementado. El productor Kafka usa `AFTER_COMMIT` best-effort sin outbox y analytics no deduplica, por lo que existen pérdida y duplicación posibles.

```mermaid
flowchart LR
 UI[Angular OIDC] -->|Bearer| BFF[BFF]
 BFF --> PED[Pedidos JPA]
 PED --> DB[(PostgreSQL)]
 PED -->|AFTER_COMMIT| R[RabbitMQ o SQS]
 PED -.->|opt-in, best-effort| K[pedidos.eventos]
 K --> A[Streams: cuenta eventos]
 K -.-> C[Consumidor de auditoría opt-in]
 C -.-> D[DLT]
```

Líneas son arquitectura implementada, **no prueba de ejecución**. El consumidor DLT es independiente y no protege Streams. Ver [10-arquitectura-final.md](10-arquitectura-final.md).

## Matriz de cumplimiento por guía/fase

| Guía | Estado | Evidencia o brecha |
|---|---|---|
| 00 auditoría | BLOCKED, parcial | Se contrastaron áreas de POM, código y Compose; no se probó toda la arquitectura. La foto histórica anterior a Kafka no es estado actual. |
| 01 plan incremental | FAIL, entrega completa | Coexistencia configurada; outbox e idempotencia Streams no implementados. |
| 02 infraestructura | BLOCKED | `config --quiet` pasa; broker normal y UI no están activos. Solo Kafka carga está healthy. |
| 03 | BLOCKED | No existe `docs/kafka/03-*.md`; no inventar guía o contenido. |
| 04 pipeline | BLOCKED | `TopologyTestDriver` pasa; E2E API autenticada → commit → Kafka → efecto no ejecutado. |
| 05 escala/lag | BLOCKED | Configuración de hilos y métricas; falta ejecución actual 1/2/3, rebalance, reinicio y HA. |
| 06 tuning/carga | PASS, solo evidencia histórica local | Ocho cargas sintéticas de 2026-11-09 en `resultados-carga-20261109`; no son benchmark productivo ni nueva ejecución de validación final. |
| 07 resiliencia | FAIL, incompleta | DLT y deduplicación parcial del consumidor de auditoría; replay seguro inexistente, sin outbox ni DLT Streams. Test broker previo limitado en 07. |
| 08–10 validación/demo/arquitectura | BLOCKED, parcial | Documentos generados, pero las validaciones y el E2E solicitados no se completaron. |

## Suites de compilación y pruebas

JDK 21.0.12.1; directorio `backend/pedidos-service`; wrapper `./mvnw.cmd -B -f <pom> test`, módulos de dominio secuenciales. La fase `test` compila código y pruebas, no equivale a `package` para todos los módulos. No se ejecutó `clean`; los totales se tomaron de XML actualizados y logs de cada ejecución, no de informes antiguos. Los tests etiquetados `postgres` se excluyen por defecto en pedidos/productos.

| Módulo | Tests | Failures | Errors | Skipped | Estado | Evidencia |
|---|---:|---:|---:|---:|---|---|
| pedidos-service | 72 | 0 | 10 | 0 | FAIL | log (referencia no incluida), conexión RabbitMQ rechazada |
| productos-service | 69 | 0 | 11 | 0 | FAIL | log (referencia no incluida), conexión RabbitMQ rechazada |
| bff-service | 22 | 0 | 0 | 0 | PASS | log (referencia no incluida) |
| rabbitmq-admin-service | 28 | 0 | 0 | 0 | PASS | log (referencia no incluida), no prueba un broker real |
| pedidos-analytics-service | 3 | 0 | 0 | 1 | PASS parcial | log (referencia no incluida); E2E Kafka opt-in omitido en suite predeterminada |
| pedidos-kafka-consumer | 2 | 0 | 0 | 1 | PASS parcial | log (referencia no incluida); broker opt-in omitido en suite predeterminada |
| kafka-load-lab | 3 | 0 | 0 | 0 | PASS | log (referencia no incluida) |

El resumen de seis ejecuciones con tiempos y rutas XML está en [`evidencias-final/backend/resumen.txt`](evidencias-final/backend/resumen.txt); Rabbit admin se ejecutó por separado. El test real de consumidor opt-in había pasado antes en esta misma fecha en un clúster aislado/H2, como recoge [07-resiliencia.md](07-resiliencia.md), pero no convierte el E2E de negocio en PASS.

### Frontend

`frontend/pedidos360-web`: Node `v24.16.0`, npm `11.13.0`; ejecutados `npm ci`, `npm run build`, `npm test`, todos código 0. Build correcto; **3 archivos y 9 tests aprobados**. `npm ci` reportó **15 vulnerabilidades: 5 moderadas, 7 altas, 3 críticas**; instalación correcta no implica seguridad aprobada. No se ejecutó `npm audit fix` ni instalación global. Evidencias: `frontend/` (referencia no incluida). Priorizar `npm audit` y revisión de lockfile con correcciones controladas.

## Infraestructura observada y mensajería

[Inspección de solo lectura](evidencias-final/infra/inspeccion.md): `docker compose config` válido; principal sin contenedores ni red externa, PostgreSQL/RabbitMQ/Keycloak no verificados. HA de tres brokers solo configuración, sin contenedores. Broker de carga `apache/kafka:3.9.1` en `127.0.0.1:29094` healthy; cinco topics `lab.load.*` con 3 particiones RF1; cuatro topics `lab.resilience.*` con 1 partición RF1; líder/ISR 1. `retention.ms=86400000` y `retention.bytes=1073741824` por partición observados para carga; expiración efectiva no probada. Grupos de resiliencia inspeccionados sin miembros activos, offsets 4/4 y 2/2, lag 0: instantánea, no prueba de rebalance o procesamiento bajo carga.

**RabbitMQ independiente:** BLOCKED. No estaba activo y no se levantó infraestructura con nombres/volúmenes compartidos. Los 10 y 11 errores Maven registran conexión rechazada; no prueban que la configuración Rabbit sea incorrecta ni demuestran que siga funcionando. No hay prueba de SQS/ElasticMQ.

**E2E autenticado:** BLOCKED. Se intentó planificar su ejecución, pero el broker de carga ya activo compartía recursos y no se podía asegurar aislamiento de CPU/E/S sin ventana autorizada. No se obtuvo token ni se arrancaron nuevas dependencias. Detalles y procedimiento completo aislado: [evidencia E2E](evidencias-final/e2e/resultado.md). Ninguna llamada de API autenticada, commit, key Kafka y efecto de auditoría se afirma verificada.

## Matriz detallada PASS / FAIL / BLOCKED

| Requisito | Estado | Resultado verificable / trabajo restante |
|---|---|---|
| Compilación y suites completas | FAIL | Dos suites de dominio terminaron con errores; `test` compila, no acredita paquete final de todos. |
| Frontend ci/build/tests | PASS | `npm ci`, build y 9 tests código 0; 15 vulnerabilidades separadamente FAIL de seguridad. |
| Compose/health/red/puertos | PASS parcial | Configuración válida y broker de carga healthy; resto BLOCKED por no activo. |
| PostgreSQL real | BLOCKED | No se conectó a instancia PostgreSQL. |
| Kafka normal, UI y topics de negocio | BLOCKED | No ejecutados; topics observados son `lab.load.*`/`lab.resilience.*`. |
| Kafka sintético particiones/RF/retención/offsets | PASS parcial | Broker de carga inspeccionado; 3 particiones y RF1 en topics load; offsets y overrides observados. No prueba retención efectiva. |
| Keys/grupos/lag reales | PASS parcial | Grupos de pruebas previas, lag 0; no prueba key de evento de negocio. |
| E2E autenticado API→DB→Kafka→efecto | BLOCKED | No se ejecutó, ver evidencia E2E. |
| RabbitMQ de forma independiente | BLOCKED | No activo; dos suites afectadas. |
| Duplicación secuencial y DLT | PASS parcial histórico | Prueba real Kafka/H2 documentada en 07; no es ejecución de la suite predeterminada actual. |
| Fallo temporal, reintentos agotados, DLT inaccesible, offsets seguros | BLOCKED | No se ejecutaron inyecciones de fallos ni comparación de offsets. |
| Reinicio, rebalance, 1/2/3 consumidores, grupos independientes | BLOCKED | Sin prueba de ejecución actual; no inferir de configuración. |
| Consumidor lento y tuning | PASS parcial histórico | CSV de 06 muestran mediciones en laboratorio; lag es posición local, no offset confirmado. |
| Replay seguro | FAIL | No hay inspección/replay administrativo implementado; replay a topic compartido puede inflar analytics. |
| JWT/OAuth y protección admin | BLOCKED / FAIL seguridad | No se probó identidad end-to-end; issuer/audience opcionales en BFF AWS, decoder interno sin validación explícita de ambos. |
| Secretos y dependencias | BLOCKED / FAIL seguridad | No se realizó escaneo exhaustivo; npm reportó vulnerabilidades, UI Kafka local sin autenticación. No afirmar ausencia de secretos. |
| Scripts Windows/Git Bash | PASS parcial | Parser PS de siete scripts y `bash -n` pasaron; no se probaron ciclos completos. `demo-up.sh` puede eliminar contenedores con nombres fijos de otro proyecto: no ejecutar sin revisión. |
| HA/ISR/failover | BLOCKED | Compose aislado de tres brokers existe; no se ejecutaron failover ni quorum. |

## Hallazgos prioritarios y acciones

1. **Crítico — entrega:** `PedidoKafkaEventListener.java` envía asíncronamente tras commit y solo registra errores. Introducir outbox en la misma transacción de negocio y relé durable por destino; no confundir ACK Kafka con atomicidad DB/broker.
2. **Alto — duplicación y errores:** `AnalyticsTopology.java` descarta JSON inválido, no usa DLT y cuenta cada evento, incluidos duplicados; `exactly_once_v2` no deduplica mensajes ya publicados. Evitar replay al topic de negocio hasta resolver deduplicación y reconciliación.
3. **Alto — resiliencia parcial:** auditoría idempotente solo por `eventId` en BD dedicada; no detecta contenido distinto para igual ID ni se probó carrera PostgreSQL. Error prolongado puede ir a DLT; falta una operación autenticada y auditable de inspección/replay. DLT puede contener PII y trazas.
4. **Alto — seguridad:** BFF valida issuer/audience solo si se configuran; en AWS pueden quedar vacíos; decoder interno no añade ambos validadores explícitos. Perfil local permisivo, UI Kafka sin autenticación, PLAINTEXT y ausencia de ACL/TLS son solo laboratorio. Analytics Actuator en loopback no tiene autenticación. Revisar permisos por propietario, SSO real y escaneo de secretos antes de producción. JWT no es credencial Kafka.
5. **Alto — dependencias frontend:** 3 vulnerabilidades críticas y 7 altas reportadas por npm; revisar `npm audit` sin aplicar arreglos masivos ciegos.
6. **Operación:** `scripts/demo-up.sh` puede ejecutar `docker rm -f` contra contenedores con nombres fijos pertenecientes a otro proyecto; no usar indiscriminadamente. Scripts `kafka-up.*` operan sobre una red externa compartida y topic existente; validar destino antes de uso.
7. **Versión y artefactos:** Java 21 / Spring Boot 3.3.4; tres módulos nuevos Kafka y `docs/kafka/` están sin rastrear en Git, y siete archivos versionados modificados. Revisar diff y archivos completos antes de commit; no borrar trabajo ni incluir `.env`, tokens, datos o `target`/`node_modules`. No se identificó POM raíz y falta `docs/kafka/03-*.md`; no se presume que un archivo ausente sea un defecto funcional.
8. **Carga:** `06-tuning-carga.md` muestra una sola muestra por configuración; para 100000 el candidato superó baseline, pero no justifica promoción. No medir estabilidad, CPU/red ni E2E limita conclusiones.

## Reproducción y evidencia

- Maven: desde `backend/pedidos-service`, JDK21 en `JAVA_HOME`, `./mvnw.cmd -B -f ../<modulo>/pom.xml test` para cada módulo; secuenciar pedidos y productos por cola compartida. Repetir integración de dominios solo con RabbitMQ **aislado y autorizado**. Para `postgres` retirar la exclusión de Surefire según POM y utilizar una BD de prueba separada.
- Frontend: `cd frontend/pedidos360-web; npm ci; npm run build; npm test` (instala dependencias locales, no globales).
- Infra: `docker compose --profile kafka config --quiet`, `docker compose --profile kafka ps`, `docker compose -f docker-compose.kafka-load.yml --profile test ps`; los comandos y observaciones de topics/grupos/retención están en [inspección](evidencias-final/infra/inspeccion.md).
- Scripts: evidencia en [`scripts-validacion.md`](evidencias-final/scripts-validacion.md); parser/sintaxis no equivale a prueba funcional. Se cambió `KafkaE2ETest` para conservar sus topics de prueba, y se actualizó su documentación, respetando la prohibición de borrar datos.
- Pruebas broker previas y carga: [07](07-resiliencia.md), [06](06-tuning-carga.md) y [CSV](resultados-carga-20261109/); no son sustitutos del E2E actual.
- Demostración segura: [09-guia-demostracion.md](09-guia-demostracion.md); arquitectura: [10-arquitectura-final.md](10-arquitectura-final.md). No guardar tokens ni secretos en logs. No usar `docker compose down -v`, purgas, resets de offset o replay en datos existentes.
