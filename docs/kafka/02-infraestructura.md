# Infraestructura Kafka local

## Alcance y estado

Esta etapa añadió infraestructura **opcional de desarrollo**; el pipeline Java se incorporó posteriormente y está documentado en [04-pipeline-e2e.md](04-pipeline-e2e.md). RabbitMQ/SQS se conservan y la publicación Kafka está desactivada por defecto. No se implementó outbox ni DLT automático.

## Arquitectura

```text
Aplicaciones host actuales ───── RabbitMQ / PostgreSQL (sin cambios)

Cliente Kafka host ── localhost:9094 ──► EXTERNAL ┐
Kafka UI / contenedores ── kafka:9092 ──► INTERNAL ├─ Kafka KRaft : un broker/controller
                                      CONTROLLER ┘  volumen kafka_data
Navegador ── localhost:8085 ──► Kafka UI ── kafka:9092
```

- Perfil optativo `kafka`; no se inicia con `docker compose up -d` sin perfil.
- Broker `apache/kafka:3.9.1`, modo combinado KRaft, node ID 1, sin ZooKeeper; datos en volumen `kafka_data`.
- Listener `INTERNAL://kafka:9092` para clientes en `pedidos360-network`; listener `EXTERNAL://localhost:9094` anunciado para clientes en el host; controller interno `9093`. El host solo publica loopback.
- `KAFKA_PORT` cambia el puerto publicado y anunciado del host; `KAFKA_UI_PORT` cambia el puerto de UI. Valores de ejemplo en `.env.example`. Modificar las variables del proceso o `.env` antes de arrancar/recrear el servicio; no duplicar el puerto con otro proceso.
- Kafka UI `provectuslabs/kafka-ui:v0.7.2` en `http://localhost:8085` por defecto, conectada al listener interno.
- Healthchecks configurados para broker y UI. Un único broker y factor de replicación 1 no proporcionan alta disponibilidad. PLAINTEXT y UI sin autenticación son **solo para desarrollo local**; no exponerlos ni usarlos en producción.
- Se desactiva autocreación de topics: los scripts los crean explícitamente.

## Topics

`scripts/kafka-up.*` crea con `--if-not-exists` y verifica:

| Topic | Particiones | Replicación |
|---|---:|---:|
| `pedidos.eventos` | 3 | 1 |
| `productos.eventos` | 3 | 1 |
| `pedidos.eventos.DLT` | 3 | 1 |
| `productos.eventos.DLT` | 3 | 1 |
| `pedidos.analytics` | 3 | 1 |

Los DLT se crean con tres particiones para permitir correspondencia con los topics principales; son solo topics vacíos hasta implementar una política de errores. Si ya existen con otro número de particiones o factor de replicación, el script falla al verificar; no los modifica ni borra. Reconciliar manualmente tras estudiar los datos; Kafka no permite reducir particiones de un topic existente.

## Comandos

Desde la raíz, con Docker Desktop y daemon en ejecución:

```powershell
# Opcional: copiar configuración de ejemplo sin sobrescribir un .env existente
# Copy-Item .env.example .env
.\scripts\kafka-up.ps1
.\scripts\kafka-status.ps1
.\scripts\kafka-down.ps1
```

En Git Bash/Linux:

```bash
bash scripts/kafka-up.sh
bash scripts/kafka-status.sh
bash scripts/kafka-down.sh
```

Los scripts de inicio crean la red externa `pedidos360-network` si no existe, arrancan únicamente `kafka` y `kafka-ui`, esperan sus healthchecks, crean topics y comprueban configuración. Detener solo hace `stop`; no elimina contenedores, red o volúmenes ni detiene RabbitMQ/PostgreSQL. Repetir inicio, estado y parada no debe borrar mensajes. La comprobación de topics usa el listener interno desde el contenedor. Los scripts muestran configuración de listeners, pero mostrarla no prueba conectividad desde el host.

Demo existente: `DEMO_WITH_KAFKA=1 bash scripts/demo-up.sh` inicia Kafka además de la demo; sin la variable conserva el comportamiento habitual. La demo deja contenedores en marcha al terminar. El script ya no usa `--remove-orphans`, para no borrar los contenedores Kafka opcionales.

Inspección manual (ejecutar desde la raíz):

```powershell
docker compose --profile kafka config --quiet
docker compose --profile kafka ps
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic pedidos.eventos
```

Comprobar los topics con `--describe`, líderes y réplicas; probar cliente Kafka real desde host usando `localhost:9094` y desde la red Docker usando `kafka:9092`, incluyendo metadata (conectar solo por TCP no comprueba direcciones anunciadas). No enviar mensajes de prueba a topics con datos reales; usar un topic de prueba temporal aislado y solo eliminarlo con autorización. Verificar además salud de RabbitMQ y PostgreSQL con `docker compose ps` y sus herramientas habituales.

## Validación de esta implementación

| Comprobación | Resultado observado |
|---|---|
| `docker compose config --quiet` | Correcto, código 0. |
| `docker compose --profile kafka config --quiet` | Correcto, código 0. |
| `docker compose --profile kafka config --services` | Lista incluye `kafka`, `kafka-ui` y los servicios previos. |
| `docker compose --profile kafka ps` | No ejecutable: daemon Docker Desktop no disponible (`dockerDesktopLinuxEngine`, archivo no encontrado). |
| Topics, particiones, salud y conectividad real de listeners | **Pendientes**: no se ha podido arrancar el broker ni comprobar UI o clientes contra él. |
| Sintaxis PowerShell de scripts | Parser de PowerShell: tres scripts sin errores. |
| Sintaxis Bash | No comprobada: el `bash` disponible intenta WSL sin `/bin/bash`. |
| Puertos 8085/9094 | `netstat -ano -p tcp` no mostró listeners coincidentes en este host en el momento de revisión; podría cambiar antes del arranque. |

### Validación pendiente con Docker activo

1. Ejecutar `kafka-up` dos veces y comprobar que ambas finalizan correctamente sin alterar topics existentes.
2. Ejecutar `docker compose --profile kafka ps` y `kafka-status`, verificar broker y UI `healthy`, cinco topics, tres particiones y RF 1.
3. Comprobar metadata desde un cliente real en host y desde otro contenedor, incluyendo listener anunciado, y acceso a UI.
4. Comprobar que RabbitMQ y PostgreSQL siguen operativos; repetir demo con y sin `DEMO_WITH_KAFKA=1`.
5. Ejecutar `kafka-down` dos veces y volver a iniciar: verificar persistencia de topics y que RabbitMQ/PostgreSQL no se detienen.

No ejecutar `docker compose down -v` para esta verificación: eliminaría volúmenes y datos locales. La imagen y los healthchecks son configuraciones propuestas cuyo comportamiento en ejecución queda pendiente de comprobar en este entorno.
