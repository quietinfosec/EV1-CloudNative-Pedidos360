# Estabilización parcial — 2026-11-11

## Protección

Rama `stabilize/kafka-recovery-20261111`, commit local de recuperación `260c4e0`; sin push. El checkpoint conserva fuentes y documentación anteriores; `.env`, `target`, `node_modules` y archivos `.log` no se incluyeron. Las referencias históricas a logs ignorados pueden no existir en otro clon.

## Infraestructura real

- Se creó la red externa y volúmenes RabbitMQ/PostgreSQL/Kafka porque no existían; no se usaron volúmenes anteriores ni se detuvo el broker de carga preexistente en `29094`.
- PostgreSQL 16 y ElasticMQ healthy; Kafka normal y Kafka UI healthy. Keycloak respondió HTTP 200 en discovery OIDC después de iniciar. RabbitMQ dos nodos confirmados por `cluster_status` como running.
- Al principio `join-cluster.sh` falló por CRLF. Convertido a LF y añadido `.gitattributes`. El chequeo inicial también encontraba el nodo primario en el texto de diagnóstico sin que estuviera en el clúster: se cambió a buscar el nombre entre comillas en el formato JSON. Antes del reset se añadió un requisito explícito `RABBITMQ_ALLOW_NODE_RESET=true`; **se habilitó solo para el nodo 2 recién creado**, no para volúmenes preexistentes. El estado posterior mostró ambos nodos. Una nueva instalación requiere decisión explícita de reset para unir nodo 2; el reset destruye datos de ese nodo.
- El healthcheck RabbitMQ superó temporalmente su timeout de 5 s bajo carga y volvió a healthy. Se aumentó a 15 s en Compose; el efecto de la nueva configuración no se ha validado en contenedores recreados.
- `scripts/kafka-up.ps1` creó los cinco topics normales, verificando 3 particiones RF1, Kafka y UI healthy, listeners host/internos; se trata de brokers de laboratorio sin TLS/ACL y UI sin autenticación.
- `scripts/demo-up.sh` ya no elimina contenedores de otro proyecto: falla indicando el conflicto.

## Tests 2026-11-11

Java 21.0.12.1, ejecuciones secuenciales con RabbitMQ local real, desde `backend/pedidos-service`:

| Comando | Resultado |
|---|---|
| `mvnw.cmd -B -f pom.xml test` | 72 tests, 0 fallos, 0 errores, 0 skipped, BUILD SUCCESS. |
| `mvnw.cmd -B -f ../productos-service/pom.xml test` | 69 tests, 0 fallos, 0 errores, 0 skipped, BUILD SUCCESS. |
| `ANALYTICS_E2E=true`, `KAFKA_BOOTSTRAP_SERVERS=localhost:29094`, `mvnw.cmd -B -f ../pedidos-analytics-service/pom.xml -Dtest=KafkaE2ETest test` | 1 test, 0 fallos, 0 errores, 0 skipped, BUILD SUCCESS. Productor sintético, topics propios en broker de carga; no verifica API ni PostgreSQL. |

Los tests PostgreSQL etiquetados siguen excluidos en la suite estándar. Los informes Surefire están bajo cada `target/surefire-reports`; los logs completos de ejecución son temporales del harness. Se realizaron estas pruebas antes de unir los nodos RabbitMQ; validan el nodo 1 real, no failover.

## Dependencias frontend

`npm audit --omit=dev` encontró 2 vulnerabilidades altas (Angular router y zod); los advisories router describen SSR y el proyecto debe evaluarse según despliegue real. Auditoría completa: 15 (5 moderadas, 7 altas, 3 críticas), incluidos paquetes de build/dev. `npm audit fix --dry-run` propone cambios amplios y no se aplicó. Dos intentos específicos de actualización Angular (router individual y paquetes coordinados) fallaron con ERESOLVE por peers de Angular; no se forzó la resolución ni se modificó el lockfile. Sin actualización efectiva, siguen pendientes corrección controlada y regresión frontend.

## Estado pendiente

E2E autenticado BFF→PostgreSQL→Kafka→consumidor/auditoría no ejecutado. No se implementaron outbox transaccional ni deduplicación de Streams; Kafka after-commit todavía puede perder mensajes. No se completó auditoría JWT, actualización frontend, pruebas de reinicio, recuperación, DLT y replay; no existe replay seguro. No se ejecutó regresión completa de todos los módulos en esta fecha. Las garantías de RF1 y seguridad local no son aptas para producción. No se realizó push.
