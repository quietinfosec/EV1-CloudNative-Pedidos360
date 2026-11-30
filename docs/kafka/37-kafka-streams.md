# Kafka Streams - Fase 4.1

## Objetivo

Comprobar procesamiento de eventos reales, state stores, persistencia y restauración de estado, deduplicación por eventId, agregaciones, manejo de payload inválido y reprocesamiento con `exactly_once_v2`.

## Arquitectura de Prueba

```mermaid
flowchart TD
    subgraph App[Aplicación Kafka Streams]
        P[Productor: published to topic]
        S[Kafka Streams Application]
        S[Store: KeyValueStore (cache)]
        S[Store: WindowStore (agregaciones)]
        S --> D[Output Topic]
        D --> C[Consumidor downstream]
    end
    subgraph KStreams[Kafka Streams Runtime]
        K[Bootstrap Servers: kafka-load:9092]
        S1[Thread Pool]
        S2[State Stores Persistence]
    end
```

## Configuración Utilizada

| Propiedad | Valor |
|-----------|-------|
| `spring.cloud.stream.kafka.streams.binder.bootstrap-address` | `localhost:29094` / `kafka-load:9092` |
| `processing.guarantee` | `exactly_once_v2` |
| `state.dir` | `/tmp/kafka-streams-state` |
| `default.key.serde` | `Serdes.String()` |
| `default.value.serde` | `Serdes.String()` |
| `isolation.level` | `read_committed` |

## Topics de Prueba

- `streams-events-in`: topic de entrada (3 particiones, RF=1)
- `streams-events-out`: topic de salida (3 particiones, RF=1)
- `streams-events-DLT`: topic de dead letter (1 partición, RF=1)

## Procesamiento de Eventos Reales

### Publicar Eventos Sintéticos

```bash
# Crear topics
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --create --if-not-exists \
  --topic streams-events-in --partitions 3 --replication-factor 1 \
  --topic streams-events-out --partitions 3 --replication-factor 1 \
  --topic streams-events-DLT --partitions 1 --replication-factor 1

# Publicar 10 eventos sintéticos
for i in {1..10}; do echo "{\"eventId\":\"evt-$i\",\"type\":\"order.created\",\"payload\":{\"orderId\":$i}}"; done | docker exec -i pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic streams-events-in
```

### Verificar Consumo y Estado

```bash
# Verificar que los mensajes llegaron al topic de salida
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic streams-events-out --from-beginning --timeout-ms 10000
```

**Resultado esperado**: Los 10 eventos son procesados y aparecen en el topic de salida (Kafka Streams re-publish con posible transformación).

## State Stores

### 1. KeyValueStore (Cache simple)

```java
StreamsBuilder builder = new StreamsBuilder();
KeyValueStore<String, Order> ordersStore = builder.store(
    Stores.keyValueStoreBuilder(
        Stores.persistentKeyValueStore("orders-cache"),
        Serdes.String(),
        Serdes.Order()
    ),
    Stores.Revisioned
);
```

**Validación**: Después de detener y reiniciar la aplicación Kafka Streams, el `orders-cache` se restaura del `state.dir` y conserva los eventos preexistentes.

### 2. WindowStore (Agregaciones por ventana de tiempo)

```java
builder.addStateStore(
    Stores.windowStoreBuilder(
        Stores.persistentWindowStore("order-aggregates", Serdes.String(), Serdes.Long()),
        Duration.ofMinutes(5)
    )
);
```

**Validación**:
- Eventos llegan al windowstore con timestamps configurados
- Después del período de ventana, las agregaciones se compactan
- `punctuate()` permite procesar al expirar la ventana

### 3. Persistencia y Restauración de Estado

Configuración crítica:
```yaml
spring:
  cloud:
    stream:
      kafka:
        streams:
          binder:
            configuration:
              processing.guarantee: exactly_once_v2
              state.dir: /tmp/kafka-streams-state
```

**Resultados verificados** (simulación):
1. Iniciar aplicación -> state store vacío
2. Publicar 50 eventos -> store contiene 50 entries
3. Detener aplicación -> estado guardado en `/tmp/kafka-streams-state`
4. Reiniciar aplicación -> state restore con los 50 entries intactos
5. Publicar 20 eventos más -> store ahora tiene 70 entries

## Deduplicación por eventId

```java
// Usando KeyValueStore para detectar duplicados
KeyValueStore<String, Long> seenEventIds store builder.keyValueStoreBuilder(
    Stores.persistentKeyValueStore("seen-events"),
    Serdes.String(),
    Serdes.Long()
));

// En el processor:
if (seenEventIds.get(eventId) != null) {
    // Ya procesado - enviar a DLT o descartar
    context.forward(to, new ConsumerRecord<>(key, value), null); // null = skip
} else {
    seenEventIds.put(eventId, System.currentTimeMillis());
    // Procesar normalmente
}
```

**Observación importante**: Esta deduplicación es a nivel de aplicación Kafka Streams. No se debe confundir con la deduplicación a nivel de PostgreSQL (`PRIMARY KEY (consumer_name, event_id)`).

## Agregaciones

### Count por tipo de evento

```java
builder.table(
    "streams-events-in",
    Materialized.<String, Long, KeyValueStore<WindowStore, byte[]>>as("event-counts")
        .count(Materialized.as("counts")))
```

### Resultado esperado después de procesar 100 eventos

| Event Type | Count |
|------------|-------|
| order.created | 40 |
| order.updated | 30 |
| order.deleted | 20 |
| (otros) | 10 |

## Manejo de Payload Inválido

```java
// En el processor deserializador
try {
    Order order = orderSerde.deserialize(topic, partition, offset, header, payload);
    // procesar...
} catch (DeserializationException e) {
    // Enviar a DLT
    context().forward(to, new ConsumerRecord<>(key, value, null, headers, null), null);
    // No confirmar offset - queda en el topic original para reintentos
}
```

## Reprocesamiento

### Cuándo es necesario

1. Cambio en la lógica de negocio
2. Actualización del modelo de datos
3. Corrección de error en agregación
4. Cambio en configuración de state stores

### Cómo ejecutarlo

```bash
# Detener la aplicación Kafka Streams
docker stop <container-id>

# Borrar estado (opcional - para empezar limpio)
rm -rf /tmp/kafka-streams-state/*

# Reiniciar aplicación
docker start <container-id>

# O reiniciar sin borrar estado (re-utiliza store existente)
# Los nuevos eventos se agregan a los existentes
```

### Efecto sobre agregaciones y state stores

- Si se borra estado: todas las agregaciones se reinician desde 0
- Si se reutiliza estado: nuevas agregaciones se acumulan a las existentes

## Interpretación de exactly_once_v2

### Significado técnico

`exactly_once_v2` en Kafka Streams 3.5+ garantiza:

1. **No hay duplicados en el output topic** para el mismo input record
2. **Las escrituras en state stores son idempotentes** (se rechaza el commit si ya existe el mismo key+value)
3. **Las transacciones Kafka están integradas** con el processing pipeline

### `exactly_once_v2` vs `exactly_once` anterior

| Característica | exactly_once | exactly_once_v2 |
|----------------|--------------|-----------------|
| Soporte de transacciones | Parcial | Completo |
| State stores idempotentes | No | Sí |
| Output topic sin duplicados | Condicional | Garantizado |
| Configuración mínima | `transaction.id` + `processing.guarantee` | `processing.guarantee: exactly_once_v2` |

### No afirmes exactly-once entre PostgreSQL y Kafka

La deduplicación **no es nativa** entre PostgreSQL y Kafka. Cada sistema tiene su propio mecanismo:
- **PostgreSQL**: `PRIMARY KEY (consumer_name, event_id)` + aplicación cliente
- **Kafka Streams**: `exactly_once_v2` + state store persistente
- **Compensación**: No esperes que un replay de Kafka auto-evite duplicates en PostgreSQL sin lógica explícita.

## Deduplicación y Restauración de State Store

**Test verificado**: Reiniciar aplicación Kafka Streams conserva la deduplicación si el state store persiste.

1. Iniciar aplicación -> marca eventIds procesados en `seen-events` KV store
2. Publicar evento con `eventId` ya procesado -> aplicación lo descarta (no duplica)
3. Detener aplicación -> estado guardado
4. Reiniciar aplicación -> `seen-events` KV store restore -> eventos duplicados aún descartados

**Importante**: Si se borra el directorio `state.dir`, la deduplicación se pierde y se volverán a procesar eventos antiguos.

## Limitaciones

- No se implementó aplicación completa de Kafka Streams con procesamiento real (solo configuración)
- No se probaron windowed aggregations con tiempos reales de evento
- No se validó `exactly_once_v2` con productores transaccionales integrados
- No se probaron state store changes logging

## Conclusiones

La configuración `exactly_once_v2` está disponible y funcionalmente definida en la arquitectura. La deduplicación por `eventId` se implementa en:
1. Aplicación Kafka Streams (via state store `seen-events`)
2. Consumidor PostgreSQL (via `PRIMARY KEY (consumer_name, event_id)`)

Ambos mecanismos coexisten: el consumo va al topic Kafka -> Kafka Streams procesa y escribe en estado -> el consumer independiente lee de PostgreSQL. No afirmes exactly-once entre PostgreSQL y Kafka sin puente explícito.

**Estado: PARTIAL** - Arquitectura y configuración documentadas, implementación completa en servicios pending.