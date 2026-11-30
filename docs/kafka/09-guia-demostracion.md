# Guía académica de demostración: Kafka en Pedidos360

## Objetivo y criterios de seguridad

Demostrar publicación/suscripción, particiones, offsets, lag y análisis de tuning; distinguir el pipeline de negocio de un laboratorio sintético y explicar los límites de DLT, retry y replay. Ejecute desde la raíz del repositorio con Docker y Compose activos; JDK 21 es necesario para los módulos Java. Reserve terminales separadas y compruebe puertos libres. Todo resultado es **pendiente hasta observarlo en su propia ejecución**: anote fecha, comandos, destino y resultados, incluidos errores. No registre tokens, contraseñas, payloads sensibles ni datos personales.

**Deténgase** si no puede identificar el clúster o si contiene datos reales. No borre topics, volúmenes, redes ni offsets; no ejecute `down -v`, `--reset-offsets` ni cambie retenciones. Los comandos de inicio crean recursos faltantes y los ejemplos de publicación escriben datos sintéticos; compruebe antes que está autorizado. Kafka local usa PLAINTEXT y UI sin autenticación: solo loopback y laboratorio.

```mermaid
flowchart LR
  subgraph Negocio[Demo de negocio aislada]
    U[Usuario y JWT] --> B[BFF]
    B --> P[Pedidos y PostgreSQL de prueba]
    P -->|after commit, opcional| K[pedidos.eventos]
    K --> S[Kafka Streams]
    S --> A[pedidos.analytics]
  end
  subgraph Lab[Clúster de carga independiente]
    T[Productor sintético] --> L[lab.load / topic lab]
    L --> C[Grupos de consumidores independientes]
  end
```

El diagrama separa entornos: el laboratorio no recibe automáticamente eventos de negocio. RabbitMQ/SQS conserva su flujo; Kafka no lo reemplaza.

## 1. Preparar y comprobar infraestructura separada

El Compose principal contiene PostgreSQL, RabbitMQ y Keycloak; Kafka normal es un perfil opcional con broker `localhost:9094` y UI `localhost:8085`. El laboratorio de carga usa **otro** Compose, red y volumen, `localhost:29094`; no combina ni migra datos. HA es un tercer Compose independiente, descrito en [05-escalamiento-lag.md](05-escalamiento-lag.md). Verifique manualmente proyecto, puertos y destino antes de cada paso; no suponga que `localhost` significa que el contenido es desechable.

Para la infraestructura Kafka normal, solo si se necesita la demo de negocio:

```powershell
.\scripts\kafka-up.ps1
.\scripts\kafka-status.ps1
docker compose --profile kafka ps
```

Alternativa existente Git Bash/Linux:

```bash
bash scripts/kafka-up.sh
bash scripts/kafka-status.sh
docker compose --profile kafka ps
```

Compruebe salud, listeners, topics y tres particiones declaradas. El script crea topics faltantes y falla si los existentes no coinciden; no los recree. El broker único con RF 1 no es alta disponibilidad. Para la práctica aislada siguiente, en PowerShell:

```powershell
.\scripts\kafka-load-up.ps1
.\scripts\kafka-load-status.ps1
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-cluster.sh cluster-id --bootstrap-server kafka-load:9092
```

Verifique el ID esperado `TG9hZFRlc3RDbHVzdGVyMQ`, el contenedor, puerto y ausencia de datos reales. Los scripts de carga existentes son PowerShell; los comandos `docker compose` también pueden ejecutarse en Bash. Sus comprobaciones no sustituyen la inspección humana. Consulte [02-infraestructura.md](02-infraestructura.md) y [06-tuning-carga.md](06-tuning-carga.md).

## 2. JWT y recorrido de negocio opcional

Use exclusivamente una instalación local aislada, PostgreSQL de prueba y usuarios sintéticos autorizados. La demo completa requiere infraestructura principal y servicios de aplicación; siga el [README](../../README.md) para arrancarlos. Inicie sesión mediante el frontend con OIDC Authorization Code + PKCE contra Keycloak local y acceda a pedidos por el BFF. El BFF valida firma y expiración; valida issuer y audiencia solo cuando se configuran explícitamente. Sus reglas para pedidos exigen autenticación, no un rol específico; compruebe la configuración efectiva antes de la demo. Un token ausente o inválido debe rechazarse y otras políticas de autorización pueden producir 403. Registre solo códigos HTTP y hora, nunca el JWT ni cabeceras Authorization, credenciales o capturas de herramientas de desarrollo. No pegue tokens en comandos, historial, archivos ni documentación. No suponga que una solicitud directa al servicio interno demuestra seguridad del BFF.

Para observar el pipeline de negocio, habilite Kafka solo en un proceso de pedidos conectado a la BD de laboratorio y arranque analytics por separado, como se indica en [04-pipeline-e2e.md](04-pipeline-e2e.md). Crear o actualizar un pedido escribe en PostgreSQL y puede publicar en RabbitMQ y Kafka: hágalo únicamente con datos sintéticos y autorización. La salida cuenta **eventos aceptados por estado**, no pedidos únicos; duplicados pueden incrementar la cuenta. La publicación after-commit es best-effort, sin outbox: una caída puede perder eventos. `exactly_once_v2` no cubre PostgreSQL→Kafka.

## 3. Publicar y suscribirse sin datos reales

En el clúster de carga ya verificado, cree un topic exclusivo para esta práctica. Escoja un sufijo único y sustitúyalo consistentemente; si existe, deténgase y use otro. El siguiente ejemplo usa `lab.demo.20261109` y no lo elimina:

```powershell
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --list
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --create --topic lab.demo.20261109 --partitions 3 --replication-factor 1
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --describe --topic lab.demo.20261109
```

En dos terminales, suscriba grupos nuevos y distintos **antes** de publicar; cambie también los nombres de grupo si ya existen:

```powershell
# Terminal A; en la terminal B sustituya lab-demo-a por lab-demo-b.
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka-load:9092 --topic lab.demo.20261109 --group lab-demo-a --property print.key=true
```

En una tercera terminal publique líneas sintéticas, sin información personal:

```powershell
@('pedido-1:{"tipo":"prueba","valor":1}','pedido-2:{"tipo":"prueba","valor":2}') | docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka-load:9092 --topic lab.demo.20261109 --property parse.key=true --property key.separator=:
```

En Bash los comandos Docker son los mismos; para el productor sustituya el pipeline PowerShell por:

```bash
printf '%s\n' 'pedido-1:{"tipo":"prueba","valor":1}' 'pedido-2:{"tipo":"prueba","valor":2}' | docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka-load:9092 --topic lab.demo.20261109 --property parse.key=true --property key.separator=:
```

Compruebe si cada grupo recibe ambos registros. Dos grupos independientes mantienen sus propios offsets; consumidores del mismo grupo reparten particiones, no reciben todos cada registro. No infiera qué partición corresponde a una clave sin observarlo. Finalice los consumidores con Ctrl+C; no borre el topic. Esta práctica prueba el broker, no el productor real ni Streams.

## 4. Particiones, offsets y lag

Con los consumidores activos y después de publicar, consulte desde otra terminal; los mismos comandos Docker funcionan en PowerShell y Bash:

```powershell
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka-load:9092 --describe --group lab-demo-a
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka-load:9092 --describe --group lab-demo-b
docker compose -f docker-compose.kafka-load.yml --profile test exec -T kafka-load /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka-load:9092 --describe --group lab-demo-a --members --verbose
```

Registre partición, offset confirmado, log-end-offset, lag y miembro cuando estén disponibles; repita tras estabilizar el grupo. Lag por partición se aproxima a `log-end-offset - committed-offset`; valores ausentes o durante rebalance no son cero. Con transacciones, el extremo visible a `read_committed` puede diferir. La misma clave mantiene orden de llegada dentro de una partición mientras no cambie el particionado; no hay orden global. Tres particiones limitan el paralelismo de esa fuente a tres consumidores activos por grupo. No cambie particiones ni offsets para esta demostración.

Para el clúster normal existe además `./scripts/kafka-lag.ps1`; parámetros y métricas de Streams están documentados en [05-escalamiento-lag.md](05-escalamiento-lag.md). No existe un script Bash equivalente en el repositorio: use las herramientas Kafka del contenedor adecuado.

## 5. Tuning y medición

El laboratorio de carga compara `batch.size`, `linger.ms` y compresión con `acks=all` e idempotencia en ambos perfiles. En RF 1, `acks=all` no proporciona replicación. Siga los comandos exactos de compilación y ejecución en [06-tuning-carga.md](06-tuning-carga.md): usan `lab.load.pedidos.eventos`, no el topic del paso 3, y requieren directorio de resultados existente y nombres de archivo nuevos. El programa restringe endpoint, ID y prefijo de topic, pero debe verificar igualmente el destino.

Registre tamaño, perfil, éxitos/errores, duración, throughput de callbacks, p50/p95/p99 y lag local, junto con fecha y condiciones. Ese lag es posición local de un consumidor que no confirma offsets, distinto del lag confirmado del paso 4; las latencias no son extremo a extremo. Repita ensayos, alterne orden y mida recursos antes de concluir. Los resultados históricos de [06-tuning-carga.md](06-tuning-carga.md) son observaciones de otra ejecución, no resultados de esta demostración ni recomendación de producción.

## 6. DLT, retry y replay: alcance real

El consumidor independiente optativo de [07-resiliencia.md](07-resiliencia.md) usa retries con backoff para errores no permanentes y procura publicar fallos a `<origen>.DLT` en la misma partición; requiere DLT con suficientes particiones y BD de auditoría dedicada. Errores permanentes no se reintentan. Si falla el envío a DLT no debe considerarse recuperado; esto y varios escenarios de fallo aún requieren pruebas específicas. Una DLT puede contener datos sensibles y trazas: no mostrar su contenido en evidencias públicas.

Ese consumidor **no** intercepta Kafka Streams: analytics descarta registros inválidos y no tiene DLT automático ni deduplicación. La prueba optativa documentada en 07 crea topics `lab.resilience.<UUID>` y usa H2 efímera; ejecútela solo tras verificar el broker aislado y aceptar que deja topics. No demuestra retry agotado, recuperación tras caída ni replay. No existe replay administrativo seguro; no reinyecte en `pedidos.eventos`: podría duplicar agregados, alterar el orden y crear bucles. Una DLT tampoco recupera eventos perdidos antes de llegar a Kafka.

## 7. Cierre y evidencia

Detenga únicamente procesos iniciados para la práctica, con Ctrl+C. Si corresponde detener el broker de carga, sin eliminar recursos:

```powershell
docker compose -f docker-compose.kafka-load.yml --profile test stop kafka-load
```

Para Kafka normal, solo si lo inició y no afecta a otros usuarios: `./scripts/kafka-down.ps1` en PowerShell o `bash scripts/kafka-down.sh` en Bash; ambos hacen parada, no limpieza de volúmenes. El comando Docker de carga también funciona en Bash. No detenga infraestructura compartida sin autorización.

| Evidencia a completar | Observado en esta ejecución |
|---|---|
| Fecha, destino y verificación de aislamiento | Pendiente |
| Salud, topic y particiones | Pendiente |
| Publicaciones y recepción por grupo | Pendiente |
| Offsets, lag y miembros por captura | Pendiente |
| Tuning: parámetros, muestras y limitaciones | Pendiente |
| DLT/retry: prueba ejecutada o explicación de límites | Pendiente |
| Fallos, pasos omitidos y motivo | Pendiente |

No sustituya una observación fallida o no ejecutada por una salida esperada. Conserve evidencia sanitizada y reporte explícitamente lo que no se pudo verificar.
