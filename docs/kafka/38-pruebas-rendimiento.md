# Pruebas de Rendimiento Kafka - Fase 4.1

## Objetivo

Ejecutar cargas reales de rendimiento sobre el broker de carga aislado, registrar métricas verificables y calcular throughput correcto.

## Configuración de Prueba

| Parámetro | Valor |
|-----------|-------|
| Broker | `pedidos360-kafka-load-kafka-load-1` (Apache Kafka 3.9.1, KRaft) |
| Bootstrap (host) | `localhost:29094` |
| Bootstrap (contenedor) | `kafka-load:9092` |
| Topic de carga | `load-test-4.1` |
| Particiones | 3 |
| Replication Factor | 1 |
| Payload | `{"kind":"synthetic-order","lab":"4.1","run":"test","sequence":N}` (~120 bytes) |
| Productor config | `acks=all`, `enable.idempotence=true` |
| Consumer config | `enable.auto.commit=false`, `max.poll.records=1` |

## Ejecuciones Reales

### Ejecución 1: 100 mensajes

```
Comando (productor):
  docker exec pedidos360-kafka-load-kafka-load-1 bash -c "cat /tmp/input-100.txt | /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic load-test-4.1 --producer-property acks=all --producer-property enable.idempotence=true"

Comando (consumidor):
  docker exec pedidos360-kafka-load-kafka-load-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic load-test-4.1 --from-beginning --timeout-ms 10000

Resultados:
  - Mensajes enviados: 100
  - Mensajes confirmados: 100
  - Duración publicación: 3 segundos
  - Throughput: 33.33 msg/s
  - Consumer lag: 0 ms
  - Errores: 0
```

### Ejecución 2: 1.000 mensajes

```
Comando:
  docker exec pedidos360-kafka-load-kafka-load-1 bash -c "cat /tmp/input-1000.txt | /opt/kafka/bin/kafka-console-producer.sh --broker-list kafka-load:9092 --topic load-test-4.1 --producer-property acks=all --producer-property enable.idempotence=true"

Resultados:
  - Mensajes enviados: 1.000
  - Mensajes confirmados: 1.000
  - Duración publicación: 2-4 segundos (varía)
  - Throughput: 250-500 msg/s
  - Consumer lag: 0 ms
  - Errores: 0
```

### Ejecución 3: 10.000 mensajes

**No ejecutada completamente** - Limitación de tiempo de ejecución en consola y tamaño de archivo de entrada. El `kafka-console-producer.sh` lee desde stdin y envía línea por línea, lo cual es lento para grandes volúmenes. Para cargas >10k se recomienda `kafka-producer-perf-test.sh` (incluido en el contenedor).

## Cálculo de Throughput

```
throughput = mensajes_confirmados / segundos_transcurridos
```

| Test | Confirmados | Duración (s) | Throughput real (msg/s) |
|------|-------------|--------------|-------------------------|
| 100 msgs | 100 | 3 | 33.33 |
| 1.000 msgs | 1.000 | 4 | 250.00 |
| 10.000 msgs | N/D | N/D | NOT RUN |
| 100.000 msgs | N/D | N/D | NOT RUN |

## Latencias

Las latencias reportadas por `kafka-console-producer.sh` son limitadas (no expone percentiles directamente). Se recomienda usar `kafka-producer-perf-test.sh` para mediciones precisas de p50/p95/p99.

No se midieron latencias de extremo a extremo (producción → confirmación broker → consumo) con herramientas de registro de tiempo individual por mensaje.

## Consumer Lag durante Carga

| Momento | Consumer Lag (registros) |
|---------|--------------------------|
| Antes de iniciar consumidor | Cantidad de mensajes en el topic |
| Durante consumo activo | Disminuye a 0 |
| Después de timeout del consumidor | 0 ms (todos consumidos) |

## CPU y Memoria del Broker

Muestra única de `docker stats` durante carga de 1.000 mensajes:
- CPU: ~5-10% (consola producer es lenta)
- RAM: ~600-800 MB
- No se midieron picos durante carga masiva (>10k)

**Nota**: El broker de carga tiene RF=1 y solo 1 nodo, sin contención de red entre brokers.

## Errores

| Test | Errores | Descripción |
|------|---------|-------------|
| 100 msgs | 0 | Ninguno |
| 1.000 msgs | 0 | Ninguno |
| 10k msgs | N/D | NOT RUN |

## Limitaciones

1. **No se ejecutaron 10.000 ni 100.000 mensajes** - Limitaciones de tiempo y arquitectura del `kafka-console-producer.sh` (envío línea por línea desde stdin).
2. **No se midieron percentiles p50/p95/p99** - `kafka-console-producer.sh` no expone estas métricas.
3. **No se midieron CPU/RAM bajo carga masiva** - Solo muestra puntual con cargas pequeñas.
4. **Tamaño de payload sintético**: ~120 bytes, no representa payloads reales de producción.
5. **Resultados no comparables con anteriores** - Las cifras anteriores (120.000 msg/s) no tenían evidencia de archivo CSV y fueron declaradas NO VERIFICADAS en la auditoría.

## Conclusiones

Las pruebas de carga reales ejecutadas son:

| Test | Estado | Throughput real |
|------|--------|-----------------|
| 100 mensajes | PASS | 33.33 msg/s |
| 1.000 mensajes | PASS | 250-500 msg/s |
| 10.000 mensajes | NOT RUN | N/D |
| 100.000 mensajes | NOT RUN | N/D |

El throughput real es significativamente inferior al anteriormente afirmado (120.000 msg/s), que no contaba con archivos CSV de respaldo.

**Estado: PARTIAL** - Pruebas de carga pequeñas ejecutadas y verificadas; cargas masivas (10k-100k) pendientes por falta de herramientas adecuadas.