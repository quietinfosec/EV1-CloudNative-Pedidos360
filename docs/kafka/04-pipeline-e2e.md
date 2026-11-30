# Pipeline Kafka Streams de pedidos

## Estado y alcance

Se implementó el flujo de código, **pero no se ha validado de extremo a extremo con brokers y PostgreSQL reales** en este entorno: el daemon Docker no estaba disponible. `PedidoKafkaEventListener` publica eventos reales del servicio de pedidos; `pedidos-analytics-service` procesa su JSON. La publicación Kafka está desactivada por defecto y es adicional a RabbitMQ/SQS. No hay operaciones de PostgreSQL en analytics ni nuevas escrituras en BD.

```text
POST/PUT pedido → transacción JPA → PedidoDomainEvent → AFTER_COMMIT
                                    ├─ publisher RabbitMQ/SQS existente
                                    └─ Kafka optativo: key=pedidoId → pedidos.eventos
                                          → deserializar/validar/filtrar
                                          → agrupar por estado (repartición)
                                          → state store + changelog
                                          → pedidos.analytics (key=estado)
```

Se omite `pedidos.alertas`: no se encontró una regla de negocio verificable que justifique una alerta. La cancelación también se publica en Kafka cuando ocurre, pero el pipeline solo agrega `pedido.creado` y `pedido.actualizado`. El DELETE físico no genera evento actualmente.

## Contrato, procesamiento y semántica

- Entrada `pedidos.eventos`, tres particiones, RF 1 en desarrollo. La clave es el ID de pedido decimal como texto. El productor publica un `PedidoEvent` JSON con `eventId`, `eventVersion`, `eventType`, `occurredAt`, `pedidoId`, `estado`, `usuarioId`, `total` y `correlationId`. Rabbit y Kafka comparten identificador y fecha para un mismo evento interno. `occurredAt` usa `LocalDateTime` sin zona horaria: no interpretarlo como UTC sin un contrato adicional.
- La topología DSL utiliza SerDes JSON tipados, ignora propiedades adicionales y acepta versión 1, UUID válido, fecha, ID positivo, clave igual al ID, estado del enum existente y tipo creado/actualizado. JSON malformado, valores nulos, otras versiones/tipos, claves o estados inválidos se descartan con warning sin payload. **No se envían a DLT**; no existe recuperación de esos registros.
- `groupBy(estado)` crea repartición por estado. La agregación materializada `eventos-por-estado` cuenta **eventos aceptados**, no pedidos únicos ni número actual de pedidos en un estado. Una actualización PENDIENTE→CONFIRMADO incrementa ambos contadores históricos; una repetición del mismo `eventId` vuelve a contar. La salida `pedidos.analytics` incluye `estado`, `cantidadEventos`, el `eventId`, `pedidoId`, `eventType`, `occurredAt` y `correlationId` del último evento procesado para ese estado; no copia `usuarioId` ni el total. La salida es una actualización acumulativa por clave, no una lista de entidades.
- State store y changelog gestionados por Kafka Streams; el application ID por defecto es `pedidos-analytics-service`. Se requiere permiso de crear topics internos de repartición y changelog aun cuando la autocreación general de topics del broker esté desactivada. En local el broker está configurado con factores internos de 1. No borrar estos topics ni cambiar el ID en entornos con datos sin plan de recuperación: un ID nuevo crea otra aplicación y puede reprocesar desde el inicio.
- `exactly_once_v2` se aplica al procesamiento y salida de Streams, **no** a la transacción PostgreSQL→Kafka ni a duplicados ya publicados. Consumidores de salida deben usar `isolation.level=read_committed` para ignorar transacciones abortadas. La caché está deshabilitada para emitir cada actualización de tabla.
- La clave estable garantiza asignación a la misma partición mientras no cambie el particionado, y orden de llegada a Kafka dentro de esa partición; **no garantiza orden de commits de transacciones concurrentes** ni lo corrige tras la repartición por estado. No hay secuencia/versionado del agregado.
- Publicación after-commit best-effort: errores se registran, pero una caída entre commit y envío o una indisponibilidad puede perder eventos. No hay outbox, recuperación durable ni deduplicación. Las cifras son operativas orientativas, no una fuente contable ni inventario exacto. Para garantías fuertes implementar outbox transaccional, versiones y deduplicación como se propone en `01-plan-implementacion.md`.
- `correlationId` se conserva si existe, pero el flujo actual de `PedidoServiceImpl` lo registra como `null`; no se inventa uno. El payload de entrada contiene identificador de usuario: usar solo datos de prueba en local y aplicar ACL, cifrado y política de retención antes de producción.

## Topics

| Topic | Uso | Creación local |
|---|---|---|
| `pedidos.eventos` | Fuente de eventos reales de pedidos | `scripts/kafka-up.*`, tres particiones, RF 1 |
| `pedidos.analytics` | Actualizaciones agregadas por estado | `scripts/kafka-up.*`, tres particiones, RF 1 |
| `pedidos.eventos.DLT` | Existe por infraestructura anterior; **sin conexión al pipeline** | `scripts/kafka-up.*` |
| Topics internos | Repartición y changelog de Streams | Gestionados por Streams con su application ID |

## Puesta en marcha local

Requiere JDK 21, Docker Desktop activo, infraestructura PostgreSQL/RabbitMQ/Keycloak de la demo y topics existentes. Desde la raíz en PowerShell:

```powershell
.\scripts\kafka-up.ps1
# En otra terminal, mantener las variables para el proceso pedidos-service:
$env:KAFKA_PUBLISH_ENABLED='true'
$env:KAFKA_BOOTSTRAP_SERVERS='localhost:9094'
Set-Location backend/pedidos-service
.\mvnw.cmd spring-boot:run
```

En otra terminal, desde `backend/pedidos-service`, usando el wrapper Maven existente:

```powershell
$env:KAFKA_BOOTSTRAP_SERVERS='localhost:9094'
.\mvnw.cmd -f ..\pedidos-analytics-service\pom.xml spring-boot:run
```

El módulo analytics también puede ejecutarse con Maven instalado desde su directorio. Arrancar el resto de la demo como normalmente; si ya se ejecuta pedidos-service, reiniciarlo con la bandera para habilitar Kafka. No usar datos productivos. La infraestructura se detiene con `scripts/kafka-down.ps1`, que no borra volúmenes.

Ejemplo de petición **de prueba** con el perfil local permisivo del servicio interno, solo contra una BD local desechable:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/pedidos -ContentType 'application/json' -Body '{"usuario":"demo-local","total":12500.00,"estado":"PENDIENTE"}'
```

Para actualizar, usar el ID devuelto con `PUT http://localhost:8081/api/pedidos/{id}` y un cuerpo equivalente con el nuevo estado. Consultar salida con un consumidor que respete transacciones:

```powershell
docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic pedidos.analytics --from-beginning --property print.key=true --consumer-property isolation.level=read_committed
```

Ejemplo **ilustrativo**, no resultado observado; el formato de fecha JSON puede ser texto o arreglo según Jackson:

```json
{"estado":"PENDIENTE","cantidadEventos":1,"eventId":"13f7243b-134b-4d96-8ebd-a4df3d820ae1","pedidoId":1,"eventType":"pedido.creado","occurredAt":"2026-01-01T12:00:00","correlationId":null}
```

## Pruebas y resultados reales

Fecha: 2026-11-09. JDK 21.0.12.1; wrapper existente de pedidos. Desde `backend/pedidos-service`:

```powershell
.\mvnw.cmd '-Dtest=PedidoKafkaEventListenerTests,PedidoDomainEventListenerTests,PedidoServiceTests' test
.\mvnw.cmd -q -f ..\pedidos-analytics-service\pom.xml test
```

| Prueba | Resultado observado | Alcance |
|---|---|---|
| Pedido: tres clases seleccionadas | 15 pruebas, 0 fallos, 0 errores | Productor con KafkaTemplate simulado, listener Rabbit simulado y servicio; no verifica despacho transaccional real ni broker. |
| `AnalyticsTopologyTest` | 1 prueba, 0 fallos, 0 errores | `TopologyTestDriver`: validación, filtro, agrupación, store, trazabilidad y registros incorrectos. No es broker real. |
| `KafkaE2ETest` | 1 omitida | Opt-in `ANALYTICS_E2E=true`; usa broker real desechable, producer Kafka de prueba y topics/ID únicos; **no invoca API ni productor real de pedidos-service**. |
| Docker / pipeline real | No ejecutado | `docker compose --profile kafka ps` no pudo conectar al daemon `dockerDesktopLinuxEngine`. No hay resultado real para topics, broker, PostgreSQL o RabbitMQ en esta ejecución. |

El test Streams mostró mensajes de permisos del directorio temporal en Windows pero terminó con código 0. Para ejecutar el test Kafka optativo **solo sobre un broker desechable**, establecer `ANALYTICS_E2E=true`, `KAFKA_BOOTSTRAP_SERVERS` y ejecutar el comando Maven de analytics. El test crea topics únicos y conserva tanto esos topics como los internos; no elimina recursos.

### Pendiente para verificar el requisito end-to-end completo

Con Docker disponible, iniciar Kafka/RabbitMQ/PostgreSQL aislados y la aplicación real, habilitar la bandera, crear y actualizar un pedido por HTTP, comprobar el evento por key/ID en Kafka y la salida analytics con `read_committed`, y verificar que RabbitMQ mantiene sus entregas y que se hicieron solo las escrituras de negocio previstas en PostgreSQL. También ejecutar el test optativo, verificar restauración de store, orden bajo concurrencia y fallo/reinicio de Kafka. Ninguna de estas comprobaciones se declara completada.
