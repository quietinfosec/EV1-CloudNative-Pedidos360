# Inspección de infraestructura, solo lectura

Fecha: 2026-11-09. Instantánea, no garantía de estado posterior. No se iniciaron ni detuvieron recursos, no se borraron datos ni se usaron credenciales. La salida completa de `docker compose config` se omite porque contiene valores sensibles; solo se resumen campos no sensibles.

## Compose, contenedores y red

- `docker compose config`: configuración válida; servicios `elasticmq`, `keycloak`, `postgres`, `rabbitmq`, `rabbitmq2` y `rabbitmq2-join`; red externa `pedidos360-network`. Puertos locales configurados: 9324, 8180, 55432, 5672, 15672, 5673 y 15673. Healthchecks configurados para ElasticMQ, PostgreSQL y ambos RabbitMQ; no se observó healthcheck de Keycloak.
- `docker compose ps -a`: sin contenedores del proyecto principal.
- `docker compose -f docker-compose.kafka-ha.yml config --services`: `kafka-ha-1`, `kafka-ha-2`, `kafka-ha-3`; `docker compose -f docker-compose.kafka-ha.yml ps -a`: sin contenedores. La configuración declara tres brokers, puertos locales 19094–19096 y replicación predeterminada 3; no se comprobó HA en ejecución.
- `docker compose -f docker-compose.kafka-load.yml ps -a`: `pedidos360-kafka-load-kafka-load-1`, imagen `apache/kafka:3.9.1`, `Up (healthy)`, `127.0.0.1:29094->9094/tcp`. El servicio usa perfil `test`; por ello `docker compose -f docker-compose.kafka-load.yml config --services` sin perfil no muestra servicios.
- `docker ps -a --format "table {{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}"`: únicamente aparece el broker de carga anterior.
- `docker network ls`: redes `bridge`, `host`, `none` y `pedidos360-kafka-load_kafka-load`; no aparece la red externa principal.
- `docker network inspect pedidos360-kafka-load_kafka-load --format 'Name={{.Name}} Driver={{.Driver}} Containers={{range $k,$v := .Containers}}{{$v.Name}} {{end}}'`: driver `bridge`, único contenedor `pedidos360-kafka-load-kafka-load-1`.
- `docker inspect pedidos360-kafka-load-kafka-load-1 --format 'State={{.State.Status}} Health={{.State.Health.Status}} Networks={{range $k,$v := .NetworkSettings.Networks}}{{$k}} {{end}} Ports={{json .NetworkSettings.Ports}}'`: `running`, `healthy`, red de carga, puerto publicado solo en loopback.

## Broker de carga

Comandos dentro del contenedor `pedidos360-kafka-load-kafka-load-1`, con bootstrap `localhost:9092`:

- `/opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list` y `--describe`: cinco topics `lab.load.*` (pedidos analytics, pedidos eventos y su DLT, productos eventos y su DLT), cuatro topics `lab.resilience.*` (dos originales y sus DLT), más `__consumer_offsets`. Los cinco de carga tienen 3 particiones, factor de replicación 1; los cuatro de resiliencia tienen 1 partición, factor 1. Sus líderes e ISR observados son el broker 1. `__consumer_offsets`: 50 particiones, factor 1. No existe redundancia de broker en esta instantánea.
- `/opt/kafka/bin/kafka-configs.sh --bootstrap-server localhost:9092 --entity-type topics --describe --all`: topics de carga con `cleanup.policy=delete`, `retention.ms=86400000` y `retention.bytes=1073741824` (límite por partición); topics de resiliencia con `cleanup.policy=delete`, `retention.ms=604800000`, `retention.bytes=-1`; `__consumer_offsets` usa `cleanup.policy=compact`. La eliminación efectiva depende de segmentos, no necesariamente ocurre exactamente al cumplir el umbral.
- `/opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --list` y `--describe --all-groups`: cuatro grupos de resiliencia, sin miembros activos; dos grupos `consumer` con offset actual/final 4/4 en su topic original y dos grupos `check` con 2/2 en su DLT. Lag observado 0 para los cuatro. No se infiere actividad de otros consumidores a partir de esta instantánea.

## RabbitMQ

No se ejecutó prueba independiente: `docker ps -a` y `docker compose ps -a` no mostraron RabbitMQ activo. No se levantó ningún servicio para realizarla. No se comprobó la disponibilidad de un RabbitMQ externo ajeno a Docker.
