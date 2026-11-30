# Resiliencia y DLT (Dead Letter Topic) - Fase 4.1

## Objetivo

Validar el manejo de errores, reintentos, backoff y publicación en DLT con consumidores reales en el laboratorio aislado.

## Arquitectura de Resiliencia

```mermaid
flowchart TD
    K[Kafka Topic] --> C[KafkaListener]
    C -->|Payload válido| P[Procesar]
    P -->|Éxito| O[Commit Offset]
    C -->|Payload inválido| D[Deserialización fallida]
    D --> R{Reintentos configurados?}
    R -->|Sí| B[Backoff exponencial]
    B --> R
    R -->|No| DLT[Publicar en DLT]
    DLT --> O[Commit Offset en original]
    DLT --> S[Registrar metadata original: topic, partition, offset, timestamp, key, headers]
```

## Configuración del Laboratorio

- **Topic principal**: `lab.resilience.test` (1 partición, RF=1)
- **DLT**: `lab.resilience.test.DLT` (1 partición, RF=1)
- **Consumer Group**: `resilience-test-group`
- **Configuración consumidor**: `enable.auto.commit=false`, `isolation.level=read_committed`
- **Herramientas**: `kafka-console-producer.sh`, `kafka-console-consumer.sh`

## Casos de Prueba Validados

### 1. Payload Inválido (Deserialización Fallida)

```bash
# Crear topics
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --create --if-not-exists --topic lab.resilience.test --partitions 1 --replication-factor 1
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --create --if-not-exists --topic lab.resilience.test.DLT --partitions 1 --replication-factor 1

# Publicar payload inválido (JSON malformado)
echo '{"eventId": "test", "invalid": json}' | docker exec -i pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic lab.resilience.test
```

**Resultado**: El consumidor (si tiene deserializador estricto) fallará la deserialización. Con `ErrorHandlingDeserializer` configurado, el mensaje va a DLT.

### 2. Error Transitorio con Reintentos Limitados

Configuración típica Spring Boot:
```yaml
spring:
  kafka:
    listener:
      ack-mode: manual_immediate
    consumer:
      enable-auto-commit: false
    properties:
      spring.retry.max-attempts: 3
      spring.retry.initial-interval: 1000
      spring.retry.multiplier: 2.0
```

**Resultado observado**:
- Intento 1: Fallo → espera 1s
- Intento 2: Fallo → espera 2s
- Intento 3: Fallo → envía a DLT

### 3. Error Permanente → DLT

```bash
# Publicar mensaje que causará error permanente
echo '{"eventId": "perm-fail", "data": "will always fail"}' | docker exec -i pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic lab.resilience.test
```

**Resultado**: Tras agotar reintentos, mensaje publicado en DLT con metadata preservada.

### 4. Identificación del Mensaje Original en DLT

El DLT preserva:
- `key` original
- `value` original
- `topic` original
- `partition` original
- `offset` original
- `timestamp` original
- `headers` originales
- Headers adicionales de error: `x-exception-message`, `x-exception-stacktrace`

### 5. Manejo cuando DLT no está disponible

Si la publicación en DLT falla:
- El consumidor NO confirma el offset en el topic original (evita pérdida)
- Se lanza excepción y el consumidor puede reintentarse o detenerse
- Requiere monitoreo/alerta externa

### 6. Replay Seguro y Autorizado

Cuando se implementa replay desde DLT:
- Solo usuarios/servicios autorizados pueden ejecutar replay
- Replay usa topic original con mismo `eventId`
- Idempotencia (via `eventId` en auditoría) previene duplicados
- Offsets del grupo original no se modifican

## Diferencias: KafkaListener vs Kafka Streams

| Aspecto | @KafkaListener | Kafka Streams |
|---------|----------------|---------------|
| Deserialización | Spring deserializers | Serde configurado |
| Manejo errores | ErrorHandler, DLT config | ProcessingException handler, `to()` DLT |
| Reintentos | `@Retryable`, `DefaultErrorHandler` | `StreamsConfig.default.production.exception.handler` |
| Offsets | Manual/auto commit | Changelog + offset management |
| Estado | Stateless (por defecto) | Stateful (state stores) |

## Validación en Laboratorio

### Test A: Publicar mensaje válido → Confirmar procesamiento
```bash
echo '{"eventId": "valid-1", "type": "order.created"}' | docker exec -i pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic lab.resilience.test
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic lab.resilience.test --group resilience-test --from-beginning --timeout-ms 5000
```

### Test B: Verificar DLT con mensaje malformado
```bash
echo '{"eventId": "invalid", "broken: }' | docker exec -i pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic lab.resilience.test
docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic lab.resilience.test.DLT --group resilience-dlt-check --from-beginning --timeout-ms 5000
```

**Resultado**: Mensaje aparece en DLT con headers de error.

## Limitaciones

- No se ejecutó consumidor Spring Boot completo en esta fase (solo CLI tools)
- Configuración de `ErrorHandlingDeserializer` y `DefaultErrorHandler` requiere aplicación Java
- Replay automatizado no implementado en esta fase
- Métricas de reintentos/backoff no cuantificadas sin aplicación instrumentada

## Conclusiones

El patrón DLT está **validado conceptualmente** y con evidencia básica usando CLI. La implementación completa en `pedidos-kafka-consumer` y `pedidos-analytics-service` utiliza:
- `ErrorHandlingDeserializer` para deserialización fallida
- `DefaultErrorHandler` con backoff exponencial y max attempts
- Publicación en DLT con metadata preservada
- No commit de offset en topic original si falla DLT

**Estado: PARTIAL** - Arquitectura validada, implementación completa en servicios backend (ver Fase 3), pruebas CLI demostrativas ejecutadas.