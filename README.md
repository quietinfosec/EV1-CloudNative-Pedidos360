# Pedidos360 — Plataforma Cloud Native

Pedidos360 gestiona pedidos y productos. Angular consume el BFF Spring Boot, que valida JWT y enruta a los servicios de dominio. Los servicios usan PostgreSQL/JPA y pueden capturar eventos con Transactional Outbox. Kafka alimenta auditoría y analítica; RabbitMQ es una ruta de mensajería distinta. El despliegue AWS es una arquitectura documentada, no un E2E validado.

## Estructura

| Ruta | Contenido |
|---|---|
| `backend/` | BFF, Pedidos, Productos, consumidor Kafka, analítica, Kafka Admin, RabbitMQ Admin y laboratorio de carga. Tests Maven por módulo. |
| `frontend/pedidos360-web/` | Angular, OIDC/PKCE, pruebas y perfiles de build. |
| `docker-compose*.yml`, `infra/` | Entorno local, laboratorios Kafka KRaft y ZooKeeper separados, RabbitMQ académico, PostgreSQL y configuración cloud. |
| `scripts/` | Operación local, inspección y pruebas reproducibles. |
| `docs/` | Arquitectura, evidencias históricas, matrices y entrega. |

## Inicio local

Requisitos: JDK 21, Maven 3.9 o wrapper del módulo, Node compatible con Angular 22 (consultar `package.json` y el lockfile), npm y Docker Compose v2. Revisar los puertos, proyecto Compose, perfiles y variables de `.env.example` antes de levantar servicios. Usar `.env` local no versionado, con valores de laboratorio exclusivos; nunca exponer, reutilizar o publicar credenciales ni JWT. No usar el broker base para pruebas que purgan colas o modifican tópicos.

- **Compose:** desde la raíz, `docker compose config --quiet` valida sintaxis/configuración; `docker compose config --services` permite revisar el alcance. En una máquina de desarrollo autorizada y con puertos libres, `docker compose up -d` inicia los servicios del Compose base. No ejecutar este arranque sobre laboratorios ajenos.
- **Backend:** desde el módulo Spring correspondiente, `mvn spring-boot:run` inicia el servicio con la configuración efectiva del entorno. Configurar JDBC, mensajería e issuer/audience antes de iniciar; no iniciar módulos en puertos ya ocupados. Para compilar sin ejecutar suites, `mvn -f backend/pedidos-service/pom.xml -DskipTests package` es un ejemplo de selector por módulo.
- **Frontend:** desde `frontend/pedidos360-web`, `npm ci`, `npm start`, `npm test` y `npm run build`. Revisar `angular.json` para los perfiles y `src/environments` para la URL de API; un build local no equivale a despliegue cloud.
- **Kafka aislado:** seguir las guías de KRaft y ZooKeeper. Kafka UI se documenta en `127.0.0.1:19085` y `127.0.0.1:19185`, respectivamente, cuando los correspondientes laboratorios están activos. No son el mismo clúster.
- **RabbitMQ académico:** usar el procedimiento aislado, no el broker original. Management del nodo 1: `http://127.0.0.1:15687` si el mapeo está activo. No asumir HA a partir del healthcheck.
- **Kafka Admin:** configuración y API; escucha local por defecto en 19285. Validar JWT y consultar `GET /api/kafka/brokers`; mutaciones solo sobre laboratorio identificado y tópico desechable.
- **Pruebas:** seleccionar clases Maven con `mvn -f backend/<módulo>/pom.xml '-Dtest=<Clase>' test`. No lanzar toda la suite contra bases o brokers compartidos. Los comandos de arriba describen la ejecución; consultar los reportes para determinar cuáles se validaron en cada entorno.

## Entrega EP5/EP6

El [estado de integración](docs/entrega-final/BLOQUEO_INTEGRACION.md) describe un corte histórico previo a la integración. Las guías, matrices e informe EP5/EP6 están presentes en este repositorio; su presencia no acredita que sus pruebas o despliegues sigan vigentes. Consulta la [auditoría local](docs/auditoria-tecnica-2026-12-05.md) para el estado comprobado.

- Informe final, resumen para el equipo y matriz EP5 / matriz EP6.
- Rollback y AFTER_COMMIT, DLQ y retries, rebalanceo y guion académico.
- AWS/A2 **BLOCKED**: no se acredita E2E autenticado, JPA contra RDS, Angular desplegado ni integración completa de Gateway. El historial Git conserva el README anterior con referencias de fases iniciales; no se interpreta como estado actual.
