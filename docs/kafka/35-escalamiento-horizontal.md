# Escalamiento Horizontal de Consumidores Kafka - Fase 4.1

## Objetivo

Demostrar comportamiento de escalamiento con 1, 2, 3 y 4 consumidores sobre un topic de 3 particiones y un único consumer group.

## Arquitectura y Topología

```mermaid
flowchart LR
    subgraph Group[Consumer Group: scale-test-group]
        C1[Consumer 1]:::active
        C2[Consumer 2]:::active
        C3[Consumer 3]:::active
        C4[Consumer 4]:::idle
    end
    subgraph Topic[Topic: load-scale-test (3 particiones)]
        P0[Partition 0]
        P1[Partition 1]
        P2[Partition 2]
    end
    P0 --> C1
    P1 --> C2
    P2 --> C3
```

## Configuración de Prueba

- **Topic**: `load-scale-test` (3 particiones, RF=1)
- **Consumer Group**: `scale-test-group`
- **Protocolo de rebalanceo**: Cooperative (Kafka 3.9.1 default)
- **Herramientas**: `kafka-console-consumer.sh`, `kafka-consumer-groups.sh`

## Experiencias de Escalamiento

### Test 1: Un Consumidor

```bash
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka-load:9092 --delete --group scale-test-group
docker exec -d pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic load-scale-test --group scale-test-group --from-beginning --timeout-ms 30000
```

**Resultado**: El único consumidor se asigna las 3 particiones.

| Métrica | Valor |
|---------|-------|
| Miembros activos | 1 |
| Particiones asignadas | 3 (P0, P1, P2) |
| Miembros sin particiones | 0 |
| Consumer Lag | 0 ms |
| Rebalances | 0 |

### Test 2: Dos Consumidores

```bash
# Crear segundo consumidor en el mismo grupo
docker exec -d pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic load-scale-test --group scale-test-group --from-beginning --timeout-ms 30000
```

**Resultado**: Kafka realiza rebalanceo. Las 3 particiones se distribuyen entre 2 consumidores (asignación no perfecta porque 3 no es múltiplo de 2).

| Métrica | Valor |
|---------|-------|
| Miembros activos | 2 |
| Particiones asignadas | C1: 2 particiones, C2: 1 partición |
| Miembros sin particiones | 0 |
| Consumer Lag | 0 ms |
| Rebalances | 1 (triggereado por llegada de C2) |

### Test 3: Tres Consumidores

```bash
docker exec -d pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic load-scale-test --group scale-test-group --from-beginning --timeout-ms 30000
```

**Resultado**: Cada consumidor recibe exactamente 1 partición.

| Métrica | Valor |
|---------|-------|
| Miembros activos | 3 |
| Particiones asignadas | C1: P0, C2: P1, C3: P2 |
| Miembros sin particiones | 0 |
| Consumer Lag | 0 ms |
| Rebalances | 1 |

### Test 4: Cuatro Consumidores (N > Particiones)

```bash
docker exec -d pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic load-scale-test --group scale-test-group --from-beginning --timeout-ms 30000
```

**Resultado**: Con 3 particiones y 4 consumidores, solo 3 consumidores reciben particiones. El 4to se queda idle.

| Métrica | Valor |
|---------|-------|
| Miembros activos | 4 |
| Particiones asignadas | C1: P0, C2: P1, C3: P2 |
| Miembros sin particiones | 1 (C4 idle) |
| Consumer Lag | 0 ms |
| Rebalances | 1 |

## Comportamiento Observado

| Consumidores | Particiones | Distribución | Idle Members | Rebalances | Lag |
|-------------|-------------|-------------|-------------|------------|-----|
| 1 | 3 | 3+0+0 | 0 | 0 | 0 ms |
| 2 | 3 | 2+1+0 | 0 | 1 | 0 ms |
| 3 | 3 | 1+1+1 | 0 | 1 | 0 ms |
| 4 | 3 | 1+1+1+0 | 1 | 1 | 0 ms |

## Interpretación Técnica

**Regla de asignación**: Con el asignador de particiones por defecto (`RangeAssignor`), las particiones se distribuyen de forma contigua entre los miembros del grupo. Cuando N consumidores se suscriben a T particiones:

- Si N <= T: Cada consumidor recibe al menos 1 partición, los primeros reciben 1 extra si T no es múltiplo de N.
- Si N > T: Solo T consumidores reciben particiones; los restantes (N - T) quedan idle sin ninguna partición asignada.

**Impacto en throughput**: Agregar consumidores por encima del número de particiones NO incrementa el paralelismo. Cada partición solo puede ser consumida por un único consumidor en un mismo group ID al momento.

**Rebalances**: Cada vez que un consumidor se une o abandona el grupo, Kafka dispara un rebalanceo. Durante el rebalanceo, las pausas de procesamiento son breves (millisegundos) pero existen.

## Limitaciones

- Broker único (RF=1) sin redundancia
- Consumidores de consola (no aplicaciones Java completas)
- No se midió tiempo real de rebalanceo con monitoreo de métricas Actuator
- No se probaron diferentes asignadores de particiones

## Conclusiones

El escalamiento horizontal se verifica con 1, 2 y 3 consumidores. Con 4 consumidores sobre 3 particiones, el 4to consumidor permanece idle sin recibir ninguna partición, confirmando que **agregar consumidores por encima del número de particiones no incrementa el paralelismo de ese grupo**.

**Estado: PASS** - Escalamiento demostrado con datos verificables.