# Rebalanceo Kafka — PASS local (30-11-2026)

Laboratorio de carga `pedidos360-kafka-load-kafka-load-1`, Kafka 3.9.1, broker 1 en loopback 29094, clúster `TG9hZFRlc3RDbHVzdGVyMQ`. Precheck por `docker inspect`, `kafka-broker-api-versions.sh`, `kafka-topics.sh --describe` y `kafka-consumer-groups.sh --list` en `kafka-load:9092`: ya existían grupos de lag, analítica y resiliencia; ninguno se usó. Tópico y grupo exclusivos `demo-rebalance-eab25e29-cc5d-4a72-a916-be050cd4e1d3`: 3 particiones, RF1, líder e ISR `[1]` en cada una.

| UTC | Asignación | Confirmado / final / lag, por partición |
|---|---|---|
| 07:05:46.873 | c1:P0, c2:P1, c3:P2 | sin commit / 0 / no definido |
| 07:05:47.673 | Igual; lote A drenado | 2 / 2 / 0 |
| 07:05:47.681 | Inicio del cierre controlado de c3 | Sin cambios de datos |
| 07:05:49.398 | c1:P0,P1; c2:P2 | 2 / 2 / 0 |
| 07:05:49.555 | Igual; lote B publicado, antes de consumir | 2 / 4 / 2 |
| 07:05:50.096 | Igual; lote B drenado | 4 / 4 / 0 |
| 07:05:52.001 | c1:P0, c2:P1, c3:P2 con ID nuevo | 4 / 4 / 0 |

12 producidos y 12 consumidos, comparación exacta de partición, offset e ID de fixture, sin duplicados observados. El [registro original](5b13p1-rebalance.txt) contiene cada ID de miembro y registro. El cierre tardó ~1,72 s hasta observar el grupo estable con dos miembros. Los clientes se cerraron y una consulta posterior de tópicos y grupos no encontró los recursos del ensayo.

## Reproducción

Validar primero identidad y publicación loopback del laboratorio de carga; no ejecutar contra el broker base. Con JDK 21 y dependencias locales:

```powershell
$r = "$env:USERPROFILE/.m2/repository"
$cp = "$r/org/apache/kafka/kafka-clients/3.9.1/kafka-clients-3.9.1.jar;$r/org/slf4j/slf4j-api/2.0.16/slf4j-api-2.0.16.jar"
& "$env:JAVA_HOME/bin/java.exe" -cp $cp scripts/demo/KafkaRebalance.java
```

Alcance: salida ordenada, `RangeAssignor`, commits síncronos y datos sintéticos; no acredita failover de broker, semántica exactly-once bajo caída abrupta, réplicas de negocio ni cloud.
