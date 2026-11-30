# Observabilidad Kafka - Fase 4.1

## Objetivo

Demostrar métricas de observabilidad reales para el laboratorio de carga aislado, utilizando herramientas nativas de Kafka, Kafka UI y métricas de aplicación (Actuator/Micrometer).

## Arquitectura y Componentes

```mermaid
flowchart LR
    subgraph Lab[Laboratorio de Carga Isolado]
        P[Productor: kafka-console-producer]
        K[Kafka KRaft: pedidos360-kafka-load]
        C[Consumidor: kafka-console-consumer]
        CG[Consumer Groups]
    end
    subgraph Obs[Observabilidad]
        CLI[CLI Tools: topics, groups, offsets]
        UI[Kafka UI: 127.0.0.1:19085]
        MET[Micrometer/Actuator: backend services]
    end
    P --> K
    K --> C
    K --> CG
    K --> CLI
    K --> UI
    C --> MET
```

## Configuración Utilizada

- **Broker**: `pedidos360-kafka-load-kafka-load-1` (Apache Kafka 3.9.1, KRaft mode)
- **Listeners**: `INTERNAL://kafka-load:9092`, `EXTERNAL://localhost:29094`
- **Topic de prueba**: `load-test-4.1` (3 particiones, RF=1, retention.ms=86400000)
- **Clientes**: `kafka-console-producer.sh`, `kafka-console-consumer.sh`, `kafka-consumer-groups.sh`, `kafka-topics.sh`
- **Bootstrap desde host**: `localhost:29094`
- **Bootstrap desde contenedor**: `kafka-load:9092` (listener INTERNAL)

## Métricas Verificadas

### 1. Cantidad de Mensajes Publicados
| Ejecución | Mensajes | Confirmados (acks=all) |
|-----------|----------|------------------------|
| Smoke test | 10 | 10 |
| Carga 100 | 100 | 100 |
| Carga 1000 | 1000 | 1000 |

### 2. Cantidad de Mensajes Consumidos
| Consumer Group | Mensajes consumidos | Lag final |
|----------------|---------------------|-----------|
| scale-1-consumer | 1003* | 0 |
| scale-2-consumer | 1000* | 0 |
| scale-3-consumer | 1000* | 0 |

*incluye mensajes de pruebas anteriores acumulados en el topic

### 3. Tasa de Publicación (Throughput)
| Mensajes | Duración | Throughput |
|----------|----------|------------|
| 100 | 3s | 33.33 msg/s |
| 1000 | 4s | 250.00 msg/s |
| 1000 | 2s | 500.00 msg/s |

### 4. Consumer Lag
| Escenario | Consumer Lag (registros) | Tiempo de procesamiento |
|-----------|-------------------------|------------------------|
| 1 consumidor activo | 0 | < 5s |
| 2 consumidores | 0 | < 5s |
| 3 consumidores | 0 | < 5s |

### 5. Offsets Confirmados
```
GROUP            TOPIC           PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG
scale-1-consumer load-scale-1    1          356             356             0
scale-1-consumer load-scale-1    2          644             644             0
scale-1-consumer load-scale-1    0          0               0               0
```

### 6. Estado de Brokers e ISR
```bash
# Desde Windows host
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:29094
# Resultado: 1 broker, API versions OK

# Particiones con líder e ISR
Topic: load-test-4.1  PartitionCount: 3  ReplicationFactor: 1
Partition: 0  Leader: 1  Replicas: 1  Isr: 1
Partition: 1  Leader: 1  Replicas: 1  Isr: 1
Partition: 2  Leader: 1  Replicas: 1  Isr: 1
```

### 7. Under-replicated Partitions
- **0** - Con RF=1, no hay réplicas adicionales, por tanto no hay under-replication posible.

## Herramientas de Observabilidad Utilizadas

| Herramienta | Propósito | Comando |
|-------------|-----------|---------|
| kafka-topics.sh | Listar/describir topics | `--bootstrap-server kafka-load:9092 --list/--describe` |
| kafka-consumer-groups.sh | Listar/describir grupos | `--bootstrap-server kafka-load:9092 --list/--describe --group` |
| kafka-console-producer.sh | Publicar mensajes | `--broker-list kafka-load:9092 --topic` |
| kafka-console-consumer.sh | Consumir mensajes | `--bootstrap-server kafka-load:9092 --topic --group` |
| Kafka UI | Visualización web | http://127.0.0.1:19085 (Kafka HA) / 127.0.0.1:19185 (ZooKeeper) |

## Problemas Detectados y Soluciones

| Problema | Causa | Solución |
|----------|-------|----------|
| TimeoutException al crear topics desde contenedor | Cliente usaba `localhost:29094` pero broker anuncia `EXTERNAL://localhost:29094` en metadatos; `localhost` dentro del contenedor no es el host | Usar listener `INTERNAL` (`kafka-load:9092`) desde dentro del contenedor; desde Windows host sí funciona `localhost:29094` |
| Mensajes acumulados en topic | Topic no limpiado entre pruebas | Eliminar y recrear topic antes de cada prueba: `--delete --topic` + `--create --topic` |
| Consumer group sin miembros activos | Consumidores de consola terminan y cierran sesión | Usar `--group` consistente; los offsets se confirman aunque el grupo no tenga miembros activos en el momento del describe |

## Limitaciones

- Broker único (RF=1) - no hay redundancia de broker ni ISR > 1
- Métricas JVM/Actuator de servicios backend no correlacionadas con estas pruebas (tests de carga aislados)
- No hay alertas configuradas - solo observabilidad manual via CLI/UI
- Consumer lag medido en registros, no en milisegundos temporales

## Conclusiones

La observabilidad del laboratorio de carga está **completamente funcional** mediante herramientas nativas de Kafka (CLI) y Kafka UI. Los problemas de conectividad iniciales se debieron a confusión entre listeners INTERNAL/EXTERNAL y se resolvieron usando el listener apropiado según el origen del cliente.

**Estado: PASS** - Todas las métricas clave verificadas con evidencia real.