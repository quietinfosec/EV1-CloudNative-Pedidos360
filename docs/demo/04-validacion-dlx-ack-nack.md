# 5B.13L — Validación DLX, ACK y NACK

**Resultado: PASS.** Ejecución `2026-11-30T01:34:04.162017Z` en `/academico`, prefijo `p360.5b13l.f94d9eff4c6547b9a775b60d2e5c8854`.

Identidad verificada: proyecto `pedidos360-rabbitmq-academic`, servicio `rabbit1`, contenedor `4e5dfddaba64707e39b85a2c35d807039025375dc97909d882c82f3f8426470f`, en ejecución desde `2026-11-29T07:06:24.254605603Z`. Diagnóstico: `Interface: [::], port: 5672, protocol: amqp, purpose: AMQP 0-9-1 and AMQP 1.0`.

| Caso | Evidencia observada |
| --- | --- |
| `basic.ack` | Tras confirmar la entrega, tanto la cola principal como la DLQ estaban vacías. |
| `basic.nack(requeue=true)` | La cola principal devolvió el mismo ID y contenido con `redelivered=true`, sin `x-death`; se confirmó con ACK y ambas colas quedaron vacías. |
| `basic.nack(requeue=false)` | La DLQ recibió el mismo ID y contenido, con exchange DLX y clave `dead`. Una entrada `x-death`: `reason=rejected`, `count=1`, cola y exchange originales del ensayo y clave original `test`. Tras ACK en la DLQ, ambas colas quedaron vacías. |

El publicador usa confirmaciones y publicaciones `mandatory`; el consumidor usa confirmación manual. Las comprobaciones fallidas producen un código de salida distinto de cero. No se ejecutaron purgas ni borrados; se dejó declarada la [topología](03-topologia-rabbitmq.md) del ensayo.

## Segunda ejecución: topic y negativos

`2026-11-30T01:37:36.978628Z`, prefijo `p360.5b13l.984a705775804d2dab616d923f91d04e`: repitió ACK, reentrega y DLQ. El exchange topic entregó con `demo.ok` al binding `demo.*` y recibió ACK. Una clave sin binding produjo retorno `mandatory`; el exchange inexistente cerró solo el canal de prueba con 404. No se ensayó rechazo sobre una cola sin DLX ni se forzó un broker equivocado. La reentrega no equivale a reintentos Spring.

## Repetir desde PowerShell

Con Docker, Python en el host y el contenedor académico ya en ejecución:

```powershell
$deps = Join-Path $env:TEMP 'opencode\5b13l-pika'
python -m pip install --target $deps pika==1.3.2
$env:PYTHONPATH = $deps
& .\scripts\demo\rabbitmq-5b13l.ps1
```

El script carga Pika y el ensayo en memoria en el Python ya presente en el contenedor. No instala dependencias en el contenedor ni imprime credenciales. Cada ejecución declara nombres nuevos; no reutiliza los de esta evidencia.
