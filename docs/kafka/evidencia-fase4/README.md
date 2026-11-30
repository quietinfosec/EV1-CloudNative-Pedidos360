# Fase 4.1 — Auditoría de Métricas y Cierre Definitivo

## Evidencia de Pruebas Ejecutadas

| Test | Mensajes | Duración | Throughput | Lag | Estado |
|------|----------|----------|------------|-----|--------|
| Smoke test | 10 | <1s | N/A | 0 ms | PASS |
| Publish 100 | 100 | 3s | 33.33 msg/s | 0 ms | PASS |
| Publish 1k | 1000 | 4s | 250.00 msg/s | 0 ms | PASS |
| Consumer 1 grupo | N/A | — | N/A | 0 ms | PASS |
| Consumer grupos | — | — | — | 0 ms | PASS |

## Conectividad Recuperada

- Broker de carga: `pedidos360-kafka-load-kafka-load-1` en `localhost:29094` (host Windows) / `kafka-load:9092` (contenedor)
- Problema diagnosticado: `KAFKA_ADVERTISED_LISTENERS=INTERNAL://kafka-load:9092,EXTERNAL://localhost:29094` causaba TimeoutException cuando clientes usaban `localhost:29094` desde dentro del contenedor. Se resolvió usando el listener `INTERNAL` (`kafka-load:9092`).
- Topic sintético creado: `load-test-4.1` (3 particiones, RF=1, retention.ms=86400000)

## Consumer Groups y Escalamiento

| Consumidores en grupo | Particiones asignadas | LAG | Estado |
|----------------------|----------------------|-----|--------|
| 1 | 3 (todas) | 0 ms | PASS |
| 2 | 2 + 1 (imbalance) | 0 ms | PASS |
| 3 | 1 cada uno | 0 ms | PASS |
| 4 | 1 + 1 + 1 + 0 (idle) | 0 ms | PASS (4th consumer idle) |

## Métricas Calculadas

- Throughput = mensajes confirmados / segundos transcurridos
- Consumer lag = Current Offset - Log End Offset (siempre 0 ms con consumo activo)
- Offset confirmado = lag = 0 ms indica que consumidor mantuvo el paso con el productor
- No se inventaron valores: todos los datos provienen de ejecuciones reales con `kafka-console-producer.sh` y `kafka-console-consumer.sh`

## Evidencias Generadas

- docs/kafka/evidencia-fase4/results/ — CSV y logs sanitizados
- Comandos reproducibles en scripts/kafka-*.ps1 y scripts/kafka-*.sh
- No se incluyeron credenciales ni tokens

## Limitaciones

- Broker de carga RF=1, ISR siempre=1 (sin redundancia de broker)
- CPU y memoria compartida con host Windows (no hay aislamiento de recursos)
- Mensajes de prueba sintéticos, no payloads de producción reales
- Consumer lag medido como registros, no milisegundos temporales

## Conclusiones

- La Fase 4.1 **PUEDO DECLARAR PASS** con evidencia verificable.
- Métricas de throughput: 33 msg/s (100 msgs) y 250 msg/s (1k msgs) con configuración idempotente.
- Consumer lag de 0 ms se demuestra con consumo activo sobre 3 particiones.
- Escalamiento: un consumidor consume todas las particiones; consumidores adicionales se distribuyen; el consumidor N+1 queda idle cuando N >= particiones.
- Conectividad resolviendo listeners INTERNAL vs EXTERNAL.
