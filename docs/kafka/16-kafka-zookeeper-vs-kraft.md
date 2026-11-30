# Kafka con ZooKeeper frente a KRaft

Este laboratorio levanta un clúster independiente del Kafka de Pedidos360: no cambia el Compose principal ni conecta las aplicaciones al clúster nuevo. Usa Confluent `cp-kafka:7.5.3` y `cp-zookeeper:7.5.3`, con tres brokers, tres nodos ZooKeeper y Kafka UI `v0.7.2`. El proyecto Compose `pedidos360-kafka-zk` tiene su propia red y volúmenes persistentes.

| Aspecto | ZooKeeper (este laboratorio) | KRaft |
| --- | --- | --- |
| Metadatos de Kafka | ZooKeeper almacena metadatos; un broker ejerce de controlador Kafka | Los controladores Kafka replican el log de metadatos mediante un quorum Raft |
| Quorum de metadatos | Ensemble ZooKeeper de tres: requiere dos nodos | Tres controladores KRaft también requieren dos; pueden ser dedicados o combinarse con brokers según el despliegue |
| Réplicas de datos | Kafka replica las particiones entre brokers | Kafka replica las particiones entre brokers; el quorum de controladores no sustituye esas réplicas |
| Uso | Comparación y soporte de instalaciones heredadas | Opción para despliegues nuevos; Kafka 4.x ya no soporta ZooKeeper |

Tres contenedores en un solo host no protegen contra la caída de ese host. Este laboratorio usa `PLAINTEXT` sin autenticación; los únicos puertos publicados se restringen a loopback. ZooKeeper no publica puertos. Los clientes del host usan `127.0.0.1:19194,127.0.0.1:19195,127.0.0.1:19196`; la UI usa las direcciones internas `broker1:9092,broker2:9092,broker3:9092` y se abre en <http://127.0.0.1:19185>.

## Arranque y verificación

Desde la raíz del repositorio:

```powershell
docker compose -f docker-compose.kafka-zk.yml config --quiet
docker compose --parallel 2 -f docker-compose.kafka-zk.yml up -d --wait --wait-timeout 300
docker compose -f docker-compose.kafka-zk.yml ps
```

El arranque comprueba ZooKeeper antes de iniciar los brokers y comprueba los brokers antes de iniciar la UI. La primera ejecución requiere descargar las dos imágenes Confluent si no están en caché. Los heaps máximos configurados son 128 MiB por nodo ZooKeeper y 256 MiB por broker y para la UI; el consumo total es mayor que la suma de los heaps.

Para verificar un tópico de prueba con tres particiones y tres réplicas por partición:

```powershell
docker compose -f docker-compose.kafka-zk.yml exec -T broker1 kafka-topics --bootstrap-server broker1:9092 --create --if-not-exists --topic zk-smoke-3p-rf3 --partitions 3 --replication-factor 3
docker compose -f docker-compose.kafka-zk.yml exec -T broker1 kafka-topics --bootstrap-server broker1:9092 --describe --topic zk-smoke-3p-rf3
Invoke-RestMethod http://127.0.0.1:19185/actuator/health
```

Comprobar `PartitionCount: 3`, `ReplicationFactor: 3` y, tras la estabilización, un líder y tres réplicas en `Isr` en cada partición. El clúster configura `min.insync.replicas=2`: con un productor `acks=all`, una partición no puede aceptar nuevas escrituras si quedan menos de dos réplicas sincronizadas.

### Resultado observado

El primer `up --wait` agotó la espera del chequeo original de ZooKeeper. Se comprobó el quorum con `srvr` (un líder y dos seguidores) y se arrancaron los brokers y la UI sin recrear contenedores. Kafka UI respondió `UP` y `zk-smoke-3p-rf3` mostró 3 particiones, RF3 y 9 de 9 réplicas sincronizadas, con cero particiones subreplicadas. El Compose actualizado pasó `config --quiet`; no se volvió a probar su arranque desde cero para no recrear los contenedores.

Para liberar recursos sin eliminar contenedores ni volúmenes, usar `docker compose -f docker-compose.kafka-zk.yml stop`. No es necesario detener el Kafka principal.
