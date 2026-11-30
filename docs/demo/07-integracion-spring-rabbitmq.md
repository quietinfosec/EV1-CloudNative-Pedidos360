# 07. Integración aislada de Spring AMQP con RabbitMQ académico

El módulo de prueba `scripts/demo/spring-amqp` usa `RabbitAdmin` y `RabbitTemplate` contra el RabbitMQ existente del proyecto Compose `pedidos360-rabbitmq-academic`. No carga los servicios de Pedidos360 ni usa el RabbitMQ original.

## Reproducción (Windows PowerShell)

Con Docker Desktop local, el Compose académico ya iniciado, JDK 21 en `JAVA_HOME` y las dependencias Maven en caché, ejecutar desde la raíz:

```powershell
.\scripts\demo\test-spring-amqp.ps1 -Node rabbit1
# Si Maven no está en PATH, agregar: -Maven 'C:\ruta\a\mvn.cmd'
```

El script usa Maven offline (`-o`) y valida daemon local, contenedor activo, proyecto, servicio, ruta del Compose y publicación exacta del puerto en loopback. Comprueba ID y fecha de inicio antes y después de Maven. Lee las credenciales de la configuración del contenedor ya validado, solo en memoria, y limita la salida a evidencia sin credenciales. Si no coincide la identidad, no intenta conectar.

La prueba declara dos colas exclusivas y efímeras con UUID en `/academico`. Confirma dos publicaciones en el exchange por defecto, recibe con ACK manual, rechaza el segundo mensaje con `basicNack(..., requeue=false)` y verifica el mismo cuerpo en DLQ, con `x-first-death-reason=rejected` y la cola de origen esperada. Confirma la recepción de DLQ y comprueba ambas colas vacías. Las colas exclusivas desaparecen al cerrar la conexión; no se ejecutan órdenes de borrado, purga, reinicio o recreación.

## Evidencia observada

RabbitMQ 3.13.7, Maven 3.9.9 offline y Microsoft JDK 21.0.13.1; resultado en `rabbit1`:

```text
COMPOSE_GUARD project=pedidos360-rabbitmq-academic service=rabbit1 host=127.0.0.1 port=18687 container=4e5dfddaba64707e39b85a2c35d807039025375dc97909d882c82f3f8426470f 2026-11-29T07:06:24.254605603Z
AMQP_EVIDENCE utc=2026-11-30T01:46:20.950335800Z node=rabbit1 port=18687 vhost=/academico source=demo.spring-amqp.5d76b89d-72b9-4f15-a432-c36a685ae022.source dlq=demo.spring-amqp.5d76b89d-72b9-4f15-a432-c36a685ae022.dlq confirms=2 ack_source=1 nack_requeue_false=1 dead_letter_reason=rejected ack_dlq=1 source_empty=true dlq_empty=true
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
COMPOSE_GUARD post=unchanged
```

Una consulta de solo lectura posterior (`rabbitmqctl -q list_queues -p /academico name`, filtrada por `demo.spring-amqp.*`) encontró **0** colas de la prueba.

## Alcance: segundo nodo

El intento adicional con `-Node rabbit2` superó la guarda, pero Maven terminó con código `1`: `AmqpIOException` con causa `EOFException` en la primera declaración de cola. El contenedor existente `40ab4d528cc8c47a482468baf3a0e16225e79512cd81632a491aaa2018430f30` publicaba `127.0.0.1:18688 → 5673/tcp`, mientras `rabbitmq-diagnostics -q listeners` reportó AMQP en `5672`, no en `5673`. No se alteró la configuración ni se recreó el contenedor. La evidencia positiva se limita a `rabbit1`; no prueba failover ni alta disponibilidad.
