# Kafka HA local

El Compose `docker-compose.kafka-ha.yml` levanta un clúster KRaft de tres brokers/controladores y Kafka UI bajo el proyecto `pedidos360-kafka-ha`. Usa una red propia y tres volúmenes separados; no se combina con el Compose principal. Los puertos publicados solo escuchan en `127.0.0.1`.

| Servicio | Variable | Puerto del host por defecto |
|---|---|---:|
| Broker 1 | `KAFKA_HA_BROKER_1_PORT` | 19094 |
| Broker 2 | `KAFKA_HA_BROKER_2_PORT` | 19095 |
| Broker 3 | `KAFKA_HA_BROKER_3_PORT` | 19096 |
| Kafka UI | `KAFKA_HA_UI_PORT` | 19085 |

Si se cambia un puerto de broker, cambia también su listener externo anunciado en `localhost`. Kafka UI usa los tres listeners internos (`kafka-ha-1:9092`, `kafka-ha-2:9092`, `kafka-ha-3:9092`). Los healthchecks consultan la API de Kafka y `/actuator/health` de la UI, respectivamente.

## Arranque y verificación (PowerShell)

```powershell
docker compose -f docker-compose.kafka-ha.yml up -d --wait --wait-timeout 600
docker compose -f docker-compose.kafka-ha.yml ps
Invoke-RestMethod http://127.0.0.1:19085/actuator/health
Invoke-RestMethod http://127.0.0.1:19085/api/clusters/pedidos360-kafka-ha/brokers | Format-Table id, host, port, inSyncPartitions
$topics = 'pedidos.eventos', 'productos.eventos', 'pedidos.eventos.DLT', 'productos.eventos.DLT'
foreach ($topic in $topics) {
    docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --create --if-not-exists --topic $topic --partitions 3 --replication-factor 3
    docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --describe --topic $topic
}
```

`--if-not-exists` no modifica topics previos: `--describe` debe mostrar `PartitionCount: 3`, `ReplicationFactor: 3` y los tres brokers en ISR para cada partición. Para detener solo HA sin eliminar volúmenes: `docker compose -f docker-compose.kafka-ha.yml stop`.

## Evidencia (2026-11-25, Docker Desktop)

Se ejecutó `up` únicamente sobre el Compose HA. La espera inicial de 240 s venció durante el arranque; después, `docker compose -f docker-compose.kafka-ha.yml ps` mostró los cuatro servicios `healthy` y el endpoint de salud publicado devolvió `{"status":"UP"}`. La API de Kafka UI (`/api/clusters/pedidos360-kafka-ha/brokers`) devolvió los IDs `1`, `2`, `3`, cada uno con `partitions: 12`, `inSyncPartitions: 12` y `partitionsLeader: 4`.

Resumen de `kafka-topics.sh --describe` (líderes por orden de partición 0–2):

| Topic | Particiones | RF | Líderes | ISR de cada partición |
|---|---:|---:|---|---|
| `pedidos.eventos` | 3 | 3 | 2, 3, 1 | 1, 2, 3 |
| `productos.eventos` | 3 | 3 | 2, 3, 1 | 1, 2, 3 |
| `pedidos.eventos.DLT` | 3 | 3 | 3, 1, 2 | 1, 2, 3 |
| `productos.eventos.DLT` | 3 | 3 | 1, 2, 3 | 1, 2, 3 |

Los cuatro topics mostraron `min.insync.replicas=2`. `docker compose config` también confirmó que los puertos alternativos de los brokers (`29094`–`29096`) coinciden con sus listeners externos anunciados y que el puerto alternativo de la UI (`29085`) se publica correctamente en la configuración renderizada. No se simuló la caída de un broker.
