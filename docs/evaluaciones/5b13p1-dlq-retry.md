# 5B.13P.1 — DLQ, reintentos y publisher confirms

## Reproducción aislada

Desde la raíz del repositorio (PowerShell, JDK 21, Maven 3.9.9 en caché):

```powershell
$env:JAVA_HOME = "$env:LOCALAPPDATA\Temp\opencode\pedidos-jdk21\jdk-21.0.13.1+2"
$mvn = "$env:USERPROFILE\.m2\wrapper\dists\apache-maven-3.9.9-bin\33b4b2b4\apache-maven-3.9.9\bin\mvn.cmd"
& scripts/demo/test-spring-amqp.ps1 -DlqRetry -Maven $mvn
```

El selector `-DlqRetry` usa la guarda académica de `-Business`: valida Docker local, identidad Compose y puerto loopback; crea un `demo.business.<guid>` exclusivo con H2 en memoria por módulo, y verifica la eliminación del vhost y la identidad del contenedor al salir. No se usa `/academico` ni el broker original.

## Resultado — 30-11-2026, 06:05 UTC

**PASS: 14/14**, 7 por módulo (4 productor/servicio, 2 consumidor y 1 DLQ de dominio), sin fallos, errores ni omitidos. RabbitMQ académico `rabbit1` (`rabbit-node1`), `127.0.0.1:18687`; vhost `demo.business.e5e8efa0ae5e4acb8367d91227108293`. Guarda final: `post=unchanged isolated_vhost_removed=true`.

| Origen | eventId observado en DLQ | Intervalos entre fallos |
|---|---|---|
| `pedidos.eventos.queue` | `2f6249de-09d7-4d7d-b842-da10447029a6` | 504 y 503 ms |
| `productos.eventos.queue` | `abc0ecca-bc88-423f-aafb-babaaa69968b` | 515 y 504 ms |
| `pedidos360.pedidos.cola` | `52f588cc-ff7f-41a2-ba12-bdb69e430c2c` | No aplica: NACK directo |
| `pedidos360.productos.cola` | `d1c950b0-6bec-4f40-9aaa-83e8affac08e` | No aplica: NACK directo |

En las cuatro rutas: `body_identical=true reason=rejected count=1`. `PedidoService.crear` y `ProductoService.crear`: `broker_confirm=ack`. XML locales: `backend/{pedidos,productos}-service/target/surefire-reports/TEST-*{ServiceRabbit,ConsumerRabbit,Dlq}IntegrationTests.xml`.

## Qué comprueba cada ruta

| Exchange | Routing key | Origen → DLQ | Consumidor |
|---|---|---|---|
| `pedidos360.direct.exchange` | `pedido.creado` | `pedidos.eventos.queue` → `pedidos.eventos.dlq` | Listener de negocio Pedidos |
| `pedidos360.direct.exchange` | `producto.creado` | `productos.eventos.queue` → `productos.eventos.dlq` | Listener de negocio Productos |
| `pedidos360.topic.exchange` | `pedidos.pedido.creado` | `pedidos360.pedidos.cola` → `pedidos360.pedidos.dlq` | Listener exclusivo del test: NACK directo sin requeue |
| `pedidos360.topic.exchange` | `productos.producto.creado` | `pedidos360.productos.cola` → `pedidos360.productos.dlq` | Listener exclusivo del test: NACK directo sin requeue |

Los cuatro casos contrastan cuerpo completo byte a byte, `messageId` igual al `eventId` del fixture, y una sola entrada `x-death` con `reason=rejected`, cola original, exchange, routing key y `count=1`. Origen y DLQ se comprueban vacíos después de retirar el mensaje. Los dos casos directos además leen el `eventId` del JSON y confirman que el `eventType` inválido se conserva. Los casos de dominio no acreditan retry de un listener productivo de esas colas. La cola de auditoría y las colas de errores no son destinos DLQ verificados en este lote.

En ambos listeners de negocio, un `RetryListener` de prueba mide con `System.nanoTime()` los tres fallos de la misma entrega usando el `RetryTemplate` real: dos intervalos de aproximadamente 500 ms, antes del rechazo final. Son **tres intentos totales**, no tres reintentos más un intento inicial. El `count=1` de RabbitMQ cuenta el dead-letter, no los intentos de aplicación. El caso válido comprueba consumo y ausencia de dead-letter; por sí solo no captura la llamada `basicAck` del canal.

Cada prueba de creación llama al servicio real usando el canal dedicado de `RabbitTemplate.invoke`, con confirms `simple` activados solo en test y `waitForConfirmsOrDie(5000)`. Después verifica el mensaje real en la cola de negocio. El confirm del broker no equivale a un ACK de consumidor ni acredita todos los tipos de publicación. Estas pruebas no configuran confirms en producción ni pretenden acreditar un E2E unificado.
