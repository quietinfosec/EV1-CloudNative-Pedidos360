# Kafka Admin Service

Módulo independiente `backend/kafka-admin-service` (Java 21, Spring Boot 3.3.4). Usa un único Kafka AdminClient compartido y OAuth2 Resource Server. El administrador RabbitMQ es una referencia para separar HTTP, autorización y acceso a infraestructura, pero su cliente AMQP no se reutiliza. Los AdminClient encontrados en el laboratorio de carga y en tests son utilidades de esos contextos, no una API reutilizable.

## Seguridad y permisos

El emisor debe incluir un claim superior `roles` como arreglo de cadenas: `KAFKA_READ` permite consultas y `ADMIN` permite consultas y mutaciones. No se infieren roles a partir de scopes ni se aceptan roles de un token sin firma válida. El Resource Server valida firma, emisor, audiencia y vigencia; una petición sin credenciales válidas recibe `401` y un rol insuficiente, `403`.

## Entorno local

| Variable | Uso |
|---|---|
| `KAFKA_ADMIN_BOOTSTRAP_SERVERS` | Un solo clúster: KRaft `localhost:19094,localhost:19095,localhost:19096` o ZooKeeper `localhost:19194,localhost:19195,localhost:19196`. El broker local `localhost:9094` se recomienda solo para lectura. |
| `KAFKA_ADMIN_EXPECTED_CLUSTER_ID` | ID obtenido independientemente del laboratorio autorizado; vacío por defecto, bloquea escritura. |
| `KAFKA_ADMIN_DELETE_ENABLED` | `false` por defecto. |
| `KAFKA_ADMIN_JWT_ISSUER` | Emisor de confianza, debe coincidir exactamente con `iss`. |
| `KAFKA_ADMIN_JWT_JWK_SET_URI` | Endpoint JWKS de confianza; usar HTTPS fuera de un fixture local. |
| `KAFKA_ADMIN_JWT_AUDIENCE` | Audiencia específica de la API, obligatoria. |
| `KAFKA_ADMIN_PORT` | `19285` por defecto, escucha sólo en loopback. |

No publicar el puerto ni usar listeners Kafka PLAINTEXT fuera del laboratorio. JWT no protege conexiones directas a Kafka; para un despliegue compartido se requieren ACL, autenticación y cifrado de Kafka, además de TLS y controles en la red de la API.

```powershell
mvn -f backend/kafka-admin-service/pom.xml verify
mvn -f backend/kafka-admin-service/pom.xml spring-boot:run
```

`GET /actuator/health` requiere autenticación; el estado de Spring no reemplaza `GET /api/kafka/brokers` como comprobación de conectividad.

## Integración reproducible

Ejecutar `mvn -f backend/kafka-admin-service/pom.xml -Dtest=RealKafkaAdminTest test` con `KAFKA_ADMIN_IT_ISOLATED=true`, `KAFKA_ADMIN_IT_BOOTSTRAP_SERVERS` y `KAFKA_ADMIN_IT_EXPECTED_CLUSTER_ID`. Obtener el ID independientemente: `kafka-cluster.sh cluster-id` para KRaft o `zookeeper-shell ... get /cluster/id` para ZooKeeper. No apuntar al broker principal. El test genera un par de claves efímero y sirve sólo la clave pública en un JWKS loopback; prueba el filtro JWT real mediante MockMvc y usa Kafka real. Sólo intenta borrar el tópico sintético que creó y cuyo ID verificó.

## Resultados de Fase 2 — 29 de noviembre de 2026

| Comprobación | Resultado |
|---|---|
| `docker compose config --quiet` para ambos laboratorios y sintaxis Bash/PowerShell | PASS |
| Java 21, Maven 3.9.9, `mvn -B -ntp verify` (contenedor en la red de cada laboratorio) | PASS: 6 pruebas por clúster, 0 fallos, 0 errores, 0 omitidas |
| Smoke administrativo con JWT RS256, MockMvc y Kafka real | PASS en KRaft y ZooKeeper: consulta de brokers y grupos, creación, descripción, offsets inicial/final, cambio de retención, ampliación y borrado del tópico sintético verificado por ID |
| Autorización, entrada inválida y fallo Kafka | PASS: 401 sin bearer o con JWT inválido, 403 para lector en mutación, 400 para particiones inválidas y 504 ante timeout simulado |
| Lag con offsets confirmados de un grupo sintético; HTTP sobre socket con IdP externo; broker local RF1 | NO EJECUTADO: no forman parte de la evidencia anterior |

La primera ejecución de seguridad falló por el orden de validación del DTO y un mock del overload incorrecto de `describeCluster`. La repetición posterior a las correcciones pasó en ambos laboratorios. El smoke fue en proceso (MockMvc), no una prueba de exposición HTTP ni de despliegue cloud.
