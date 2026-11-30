# Kafka: escalamiento, lag y tolerancia a fallos

## Estado de las comprobaciones (2026-11-09)

**No se han ejecutado pruebas de concurrencia, rebalances, lag, throughput ni fallos reales.** `docker compose --profile kafka ps` y `docker compose -f docker-compose.kafka-ha.yml ps` terminaron con código 1: Docker Desktop no pudo conectar con `npipe:////./pipe/dockerDesktopLinuxEngine` (archivo no encontrado). No hay evidencia de brokers, particiones, ISR, offsets o asignaciones reales en esta ejecución. Las secciones de procedimiento son instrucciones pendientes, no resultados.

Validaciones reales realizadas:

| Comando o prueba | Resultado |
|---|---|
| `docker compose --profile kafka config --quiet` | código 0: sintaxis/configuración Compose aceptada, no acredita arranque. |
| `docker compose -f docker-compose.kafka-ha.yml config --quiet` | código 0; `config --services` lista `kafka-ha-1`, `kafka-ha-2`, `kafka-ha-3`. |
| `docker compose --profile kafka ps` y `docker compose -f docker-compose.kafka-ha.yml ps` | código 1: daemon no disponible. |
| Parser PowerShell de `scripts/kafka-lag.ps1` y `scripts/kafka-retention.ps1` | ambos sin errores sintácticos; no probados contra broker. |
| Maven analytics, JDK 21: `..\pedidos-service\mvnw.cmd` invocado desde directorio pedidos-service con `-f ..\pedidos-analytics-service\pom.xml test` | 3 tests: 2 ejecutados, 0 fallos/errores, 1 omitido (E2E Kafka opt-in). La prueba de observabilidad comprueba el registro del listener, no métricas HTTP reales. En Windows aparecieron avisos de permisos del directorio temporal RocksDB. |
| Maven pedidos: `mvnw.cmd '-Dtest=PedidoKafkaEventListenerTests,PedidoDomainEventListenerTests,PedidoServiceTests' -q test` | código 0, 15 pruebas seleccionadas; mocks, no prueba de broker. |

## Configuración implementada

- Laboratorio habitual `docker-compose.yml`: broker único RF 1; scripts existentes declaran inicialmente 3 particiones para `pedidos.eventos`, `productos.eventos` y `pedidos.analytics`, además de DLT. **Esto es configuración declarada, no verificación del broker existente**. Los scripts fallan si los topics existentes difieren; nunca los recrean ni cambian el número de particiones.
- Analytics: `KAFKA_STREAMS_THREADS` configura `num.stream.threads` (1 por defecto); `KAFKA_STREAMS_REPLICATION_FACTOR` configura replicación de topics internos de Streams (1 por defecto; usar 3 solo en clúster de tres brokers). `KAFKA_STREAMS_APPLICATION_ID` determina el grupo y almacenes del pipeline. Mismo ID = instancias de una aplicación cooperando; IDs distintos = grupos y estados independientes que procesan el mismo flujo y publican al mismo topic de salida: **no ejecutar dos grupos analytics sobre salida compartida sin aislarla**, pues duplica resultados.
- Actuator/Micrometer: `KafkaStreamsMicrometerListener` registra métricas Streams en Micrometer; `health`, `info`, `metrics`, `prometheus` en `127.0.0.1:8087`, configurable con `MANAGEMENT_SERVER_PORT`. El servidor de aplicación escucha `127.0.0.1:8086`, configurable con `ANALYTICS_SERVER_PORT`. No se ha validado exposición HTTP o nombres reales de métricas. Estas rutas no están protegidas por autenticación y son solo loopback local; no exponerlas públicamente.
- Productor Kafka de pedidos: `acks=all` e idempotencia activada explícitamente. **No sustituye outbox**: la publicación sigue siendo best-effort después del commit.
- `scripts/kafka-lag.ps1`: consulta descripción de topics, offsets/lag y miembros/asignaciones del grupo sin producir ni modificar offsets. `scripts/kafka-retention.ps1`: consulta overrides y solo cambia retención con `-Apply` explícito. Ambos usan el contenedor del broker local del Compose normal; para HA usar comandos del archivo HA de abajo.

## Laboratorio de concurrencia y rebalance: pendiente

Ejecutar únicamente sobre un entorno local aislado y con datos de prueba autorizados. No reiniciar offsets, borrar o recrear topics con datos. `kafka-up` crea topics faltantes, pero si ya existen comprueba su configuración sin alterarlos. Activar publicación del servicio y generar pedidos reales de prueba como en `04-pipeline-e2e.md`; cada POST/PUT crea o modifica datos en PostgreSQL, por lo que debe usarse una BD de laboratorio.

1. Verificar inicialmente salud y particiones:

```powershell
.\scripts\kafka-up.ps1
docker compose --profile kafka ps
.\scripts\kafka-status.ps1
```

2. Ejecutar analytics en terminal dedicada, desde `backend/pedidos-service`, con JDK 21 y el servicio Kafka iniciado. Repetir con `KAFKA_STREAMS_THREADS=1`, `2` y `3` en turnos, deteniendo limpiamente el proceso anterior y dejando estable el grupo antes de cada medición:

```powershell
$env:KAFKA_BOOTSTRAP_SERVERS='localhost:9094'
$env:KAFKA_STREAMS_APPLICATION_ID='pedidos-analytics-service'
$env:KAFKA_STREAMS_THREADS='1' # repetir con 2 y 3
.\mvnw.cmd -f ..\pedidos-analytics-service\pom.xml spring-boot:run
```

Capturar stdout de Streams y desde raíz consultar `.\scripts\kafka-lag.ps1 -Group pedidos-analytics-service -Topics pedidos.eventos,pedidos.analytics`. El grupo Streams puede incluir topics internos; el script muestra el grupo completo. Recolectar `--state` además de miembros para observar rebalances:

```powershell
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --group pedidos-analytics-service --state
```

Comparar los tiempos y miembros reales, no suponer distribución exacta. Con tres particiones de fuente, hasta tres tareas pueden procesar esa fuente en paralelo; la topología también tiene repartición y stores con tareas propias. Un cuarto hilo no añade paralelismo a la misma partición de fuente. Distribución de claves por estado y skew pueden limitar throughput.

3. Para observar rebalance de procesos, ejecutar dos instancias del **mismo** application ID en terminales separadas, cada una con puertos `ANALYTICS_SERVER_PORT` y `MANAGEMENT_SERVER_PORT` distintos y directorios de estado separados si comparten host (`spring.kafka.streams.state-dir` vía configuración Spring); capturar miembros antes, durante y después de detener limpiamente una instancia y de reiniciarla. **No borrar estado ni reiniciar offsets.** Confirmar logs y `--members --verbose`, no inferir resultados de las particiones. Usar valores de puertos libres.

4. Dos grupos independientes: observar el grupo Streams real y, en un **topic de pruebas aislado**, ejecutar dos consumidores de consola con IDs de grupo distintos y `--consumer-property isolation.level=read_committed`. Registrar con `--describe --group` offsets de cada uno y demostrar que avanzar uno no modifica el otro. No usar un segundo grupo de analytics contra `pedidos.analytics` compartido. La creación opcional de topic de prueba se hace solo si no existe y sin borrar posteriormente:

```powershell
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --create --if-not-exists --topic lab.observabilidad --partitions 3 --replication-factor 1
# En dos terminales independientes, sustituir <grupo> por lab-a y lab-b:
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic lab.observabilidad --group <grupo> --consumer-property isolation.level=read_committed
```

El topic aislado no recibe automáticamente datos reales. Para una prueba de negocio end-to-end usar una copia aislada de laboratorio y eventos reales autorizados, sin afectar topics existentes. Si se usan consumidores de consola para grupos independientes, el resultado prueba comportamiento del broker, no la aplicación de negocio.

## Offsets, lag, throughput y métricas

```powershell
.\scripts\kafka-lag.ps1 -Group pedidos-analytics-service -Topics pedidos.eventos,pedidos.analytics
Invoke-RestMethod http://127.0.0.1:8087/actuator/metrics
Invoke-WebRequest http://127.0.0.1:8087/actuator/prometheus
```

Guardar dos capturas con hora UTC, al inicio y al final del mismo intervalo, una vez estable el grupo. Por partición: lag aproximado = log-end-offset − committed-offset de la misma partición; sumar solo filas del topic que se analiza. Con transacciones y `read_committed`, el extremo visible puede diferir del log end; durante rebalance hay valores no disponibles. Una tasa aproximada de consumo confirmada es `sum(delta committed offsets)/segundos`; offsets no equivalen siempre exactamente a registros de negocio (retención, transacciones y saltos), por lo que contrastar con contadores de procesamiento Micrometer del cliente y el tiempo real. No presentar esas estimaciones como throughput medido hasta tener capturas. `KafkaStreamsMicrometerListener` expone las métricas que suministre el cliente Kafka, con nombres/tags dependientes de versión; consultar `/actuator/metrics` para descubrirlas. No se añadieron contadores de negocio adicionales.

## Retención: tiempo y tamaño

El clúster HA aislado establece por defecto **168 horas y 1 GiB por partición** (`KAFKA_HA_RETENTION_HOURS`, `KAFKA_HA_RETENTION_BYTES`). Kafka elimina por segmentos según sus políticas; los límites no son una promesa instantánea exacta. Changelogs compactados y políticas de cleanup específicas requieren revisión propia. Estas opciones no migran ni modifican el clúster de un broker existente.

Para el broker existente, inspeccionar primero; configurar solo con aprobación explícita y después de respaldar/verificar necesidad de los datos:

```powershell
.\scripts\kafka-retention.ps1 -Topics pedidos.eventos,pedidos.analytics
# Potencialmente destructivo: aplicar únicamente a topics de laboratorio autorizados.
.\scripts\kafka-retention.ps1 -Topics lab.observabilidad -RetentionMs 604800000 -RetentionBytes 1073741824 -Apply
```

Ambos criterios pueden provocar expiración, no actúan como garantía de conservar todos los datos por siete días; tamaño es por partición, no por topic. Un override por topic prevalece sobre el default del broker; el script describe overrides y no necesariamente valores efectivos heredados. Aplicar retención a varios topics no es atómico y puede borrar segmentos de datos existentes. No aplicar en producción sin política, autorización y plan de recuperación. No se aplicó retención a ningún topic durante esta tarea.

## Cluster opcional de tres brokers: preparado, no probado

`docker-compose.kafka-ha.yml` es un Compose **independiente**, con proyecto, red y volúmenes propios, sin combinarlo con el clúster normal ni usar sus scripts. Tres brokers/controladores KRaft usan puertos host `19094`, `19095`, `19096` y direcciones internas `kafka-ha-{1,2,3}:9092`. RF por defecto 3, `min.insync.replicas=2`, offsets y transacciones RF 3 con ISR transaccional mínimo 2. Healthchecks y retención están configurados, pero no probados en ejecución. No migra datos existentes; no reutiliza volúmenes del broker normal.

```powershell
docker compose -f docker-compose.kafka-ha.yml up -d
docker compose -f docker-compose.kafka-ha.yml ps
# Solo en este cluster nuevo: crear el topic si falta, sin alterar uno existente.
docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --create --if-not-exists --topic pedidos.eventos --partitions 3 --replication-factor 3
docker compose -f docker-compose.kafka-ha.yml exec -T kafka-ha-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-ha-1:9092 --describe --topic pedidos.eventos
```

Crear también `pedidos.analytics` con el mismo comando y RF/particiones; describir ambos y verificar líderes, replicas e ISR **antes** de producir. Para clientes host configurar `KAFKA_BOOTSTRAP_SERVERS=localhost:19094,localhost:19095,localhost:19096`, `KAFKA_STREAMS_REPLICATION_FACTOR=3` y usar un `KAFKA_STREAMS_APPLICATION_ID` propio de este cluster. El productor actual usa `acks=all`; mantener idempotencia y observar resultados de envío. Si el topic ya existe, `--if-not-exists` no cambia RF: inspeccionar y no recrear. Para detener sin borrar datos usar `docker compose -f docker-compose.kafka-ha.yml stop`; no usar `down -v`.

Con RF 3, min ISR 2 y `acks=all`, las escrituras requieren al menos dos réplicas ISR. En condiciones sanas puede tolerarse la pérdida de un broker, sujeto a elección de líder y a que las réplicas necesarias estén en ISR; con menos de dos ISR se rechazan escrituras en vez de aceptar menor durabilidad. Tres controladores necesitan mayoría de dos. No se han ejecutado pruebas de caída ni validado tiempos de recuperación. Tres brokers en un mismo host comparten fallo de máquina/disco/red/energía: **no constituyen alta disponibilidad de producción**. PLAINTEXT, puertos locales y falta de ACL/TLS son solo de laboratorio. `acks=all` no hace atómica la operación PostgreSQL–Kafka ni elimina el riesgo actual de pérdida tras commit.
