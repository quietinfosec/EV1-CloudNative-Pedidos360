# Kafka: tuning y pruebas de carga aisladas

## Resumen y seguridad

Se realizaron **ocho ejecuciones reales** el 2026-11-09 sobre un broker de laboratorio aislado, sin invocar servicios de pedidos ni modificar PostgreSQL o topics existentes de Pedidos360. Se generaron exclusivamente mensajes sintéticos sin datos personales en `lab.load.pedidos.eventos`. No se cambió el productor de negocio para adoptar el tuning: los resultados son exploratorios y no justifican extrapolación a producción.

Infraestructura: `docker-compose.kafka-load.yml`, perfil `test`, imagen `apache/kafka:3.9.1`, un broker KRaft, volumen y red propios, `127.0.0.1:29094`, cluster ID `TG9hZFRlc3RDbHVzdGVyMQ`. Se confirmó `healthy` por `docker compose ... ps`; `kafka-cluster.sh cluster-id` devolvió ese ID. `kafka-topics.sh --describe` verificó tres particiones, RF 1 y líder/ISR 1 para el topic de prueba. El software rechaza endpoints distintos de localhost:29094/127.0.0.1:29094, IDs de clúster diferentes, brokers anunciados no locales y topics ajenos a `lab.load.*`. Estos controles reducen el riesgo, **pero no demuestran por sí solos que un servicio sea seguro o no productivo**; es obligatorio verificar manualmente el destino.

Cliente Java Kafka 3.9.0, OpenJDK 21.0.12.1, Windows/Docker Desktop 29.2.1; CPU reportada Intel Core i7-1165G7, 8 procesadores lógicos. No se capturaron límites asignados a Docker, estado de CPU/disco o métricas de red, por lo que no se afirma que las condiciones fueran constantes.

## Configuraciones comparadas

| Parámetro | Baseline | Optimizado candidato |
|---|---:|---:|
| `batch.size` | 16384 | 32768 |
| `linger.ms` | 0 | 20 |
| `compression.type` | none | snappy |
| `enable.idempotence` | true | true |
| `acks` | all | all |

Ambas configuraciones mantienen la misma garantía de ACK/idempotencia para que la comparación se centre en batching y compresión. En RF 1, `acks=all` espera la ISR configurada, aquí una sola réplica: no equivale a replicación ni tolera caída del único broker.

## Método

El programa `backend/kafka-load-lab` verifica identidad del clúster y existencia previa del topic, crea un consumidor lento con grupo único y `auto.offset.reset=latest`, espera asignación/posiciones iniciales, y produce N mensajes sintéticos con claves distribuidas entre 1000 identificadores. El consumidor aplica demora de **10 ms por registro** y no confirma offsets. Las ejecuciones se hicieron secuencialmente en el mismo topic, una por combinación, baseline seguido de optimizado para cada tamaño. Un solo ensayo por combinación, sin calentamiento explícito ni aleatorización; el orden y cachés pueden sesgar los resultados.

El productor espera todos los callbacks (máximo 180 segundos), cuenta aciertos y errores, y mide:

- **Throughput:** callbacks exitosos divididos por tiempo desde el inicio del bucle de envío hasta el último callback; no es throughput de consumo ni de la API.
- **p50/p95/p99:** método nearest-rank, tiempo desde justo antes de `send` hasta callback exitoso, incluyendo posible tiempo de espera de `send`; excluye callbacks fallidos. No mide latencia extremo a extremo.
- **Lag:** suma de `endOffsets - position` local por partición una vez terminados los callbacks; puede muestrearse un poco después de terminar el productor e incluir tráfico concurrente. No son offsets confirmados, el consumidor no confirma, ni se comprueba aquí su recuperación posterior.

## Resultados observados

CSV y Markdown individuales con UUID de ejecución: [`resultados-carga-20261109/`](resultados-carga-20261109/). Todos los envíos retornaron callback exitoso; errores 0. Unidades: throughput eventos/s, latencias ms, lag offsets.

| N | Perfil | Éxitos | Errores | Duración s | Eventos/s | p50 | p95 | p99 | Lag local |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 100 | baseline | 100 | 0 | 0.178954 | 558.804 | 32.256 | 37.553 | 37.935 | 99 |
| 100 | optimizado | 100 | 0 | 0.256060 | 390.534 | 78.122 | 81.912 | 85.879 | 99 |
| 1000 | baseline | 1000 | 0 | 0.074436 | 13434.306 | 10.570 | 14.870 | 16.837 | 997 |
| 1000 | optimizado | 1000 | 0 | 0.227597 | 4393.739 | 12.943 | 36.476 | 36.803 | 997 |
| 10000 | baseline | 10000 | 0 | 0.209136 | 47815.844 | 37.483 | 56.502 | 58.343 | 9988 |
| 10000 | optimizado | 10000 | 0 | 0.359011 | 27854.292 | 10.247 | 24.340 | 35.141 | 9988 |
| 100000 | baseline | 100000 | 0 | 1.075212 | 93004.923 | 347.717 | 430.347 | 446.625 | 99926 |
| 100000 | optimizado | 100000 | 0 | 0.612103 | 163371.277 | 10.595 | 19.842 | 23.871 | 99972 |

Los offsets finales observados por `kafka-get-offsets.sh` fueron 74202, 71992 y 76006, total **222200**, igual a los eventos confirmados de las ocho ejecuciones desde offsets iniciales 0. Esto comprueba posiciones finales en el topic aislado, no consumo íntegro ni unicidad de negocio.

### Interpretación y decisión

En estas muestras únicas, el candidato fue más lento en throughput para 100, 1000 y 10000; para 100000 alcanzó aproximadamente **1,76 veces** el throughput baseline, con p99 menor (23,871 frente a 446,625 ms). Con 10000 tuvo menor p99 pese a menor throughput. `linger.ms=20` puede penalizar lotes pequeños o tráfico escaso; Snappy y lotes mayores pueden reducir bytes/requests pero consumen CPU y dependen de la compresibilidad. No se midieron bytes, CPU, compresión, variación, durabilidad durante fallos ni tiempos sostenidos; no se puede atribuir causalmente la diferencia a una configuración concreta ni recomendar desplegarla en producción basándose en esta única corrida. Repetir varias rondas aleatorizadas, warm-up, payload/tasa representativos, medidas de CPU/red/disco y SLOs antes de decidir. Mantener la configuración actual del productor de negocio hasta entonces.

## Retención

Los topics se crearon por primera vez con `retention.ms=86400000` y `retention.bytes=1073741824` por partición. `kafka-configs.sh --describe` confirmó esos overrides reales y el default del broker para bytes `-1`. No se esperaron 24 horas ni se generaron segmentos suficientes para activar el umbral: **no se ha probado expiración ni eliminación por tamaño**. No reducir retención en un topic con datos para «probarla»: puede borrar información. Un ensayo de expiración debe usar un topic nuevo y exclusivo, observar log-start-offset antes/después del intervalo y tener en cuenta segmentos y frecuencia de limpieza; nunca aplicarlo a producción.

## Reproducción

En PowerShell, desde la raíz, con JDK 21 y Docker activo:

```powershell
.\scripts\kafka-load-up.ps1
.\scripts\kafka-load-status.ps1
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-cluster.sh cluster-id --bootstrap-server kafka-load:9092
```

Verificar manualmente ID, puerto, contenedor, topic y su retención; scripts solo crean topics que faltan, no cambian existentes. Compilar usando el wrapper de pedidos desde ese directorio:

```powershell
cd backend/pedidos-service
.\mvnw.cmd -f ..\kafka-load-lab\pom.xml test package
cd ../..
```

Crear un directorio nuevo para evidencia (los archivos no se sobrescriben) y ejecutar dos modos para cada N. Ejemplo:

```powershell
java -jar backend/kafka-load-lab/target/kafka-load-lab-1.0.0.jar --bootstrap localhost:29094 --lab ensayo --topic lab.load.pedidos.eventos --count 1000 --mode baseline --csv resultados/1000-baseline.csv --markdown resultados/1000-baseline.md --delay-ms 10
java -jar backend/kafka-load-lab/target/kafka-load-lab-1.0.0.jar --bootstrap localhost:29094 --lab ensayo --topic lab.load.pedidos.eventos --count 1000 --mode optimized --csv resultados/1000-optimized.csv --markdown resultados/1000-optimized.md --delay-ms 10
```

Repetir para `100`, `1000`, `10000`, `100000`, con rutas únicas. El programa no crea directorios, topics ni modifica retención. Los archivos CSV/Markdown se crean con `CREATE_NEW`; cualquier fallo de callbacks se registra y produce salida no exitosa, siempre que haya podido capturarse el resultado. No se eliminan topics ni volúmenes. Para detener solo este broker: `docker compose -f docker-compose.kafka-load.yml --profile test stop kafka-load`.

## Pruebas de implementación

Con JDK 21, desde `backend/pedidos-service`, `mvnw.cmd -f ..\kafka-load-lab\pom.xml test package` finalizó `BUILD SUCCESS`: **3 tests, 0 fallos, 0 errores** (validación de aislamiento, límites, configuración y percentiles). `docker compose -f docker-compose.kafka-load.yml --profile test config --quiet` pasó y ambos scripts PowerShell pasaron el parser sintáctico. Los tests unitarios no sustituyen las ocho ejecuciones reales anteriores. El broker de laboratorio quedó activo con datos sintéticos y retención configurada; no se realizó limpieza destructiva.
