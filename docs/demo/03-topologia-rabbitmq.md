# 5B.13L — Topología RabbitMQ académica

La prueba usa exclusivamente el contenedor existente `rabbit-node1`. Antes de ejecutar el cliente, el script comprueba que está en ejecución y que sus etiquetas Compose identifican el proyecto `pedidos360-rabbitmq-academic`, el servicio `rabbit1` y el archivo `docker-compose.rabbitmq-academic.yml`. Luego confirma el listener AMQP con `rabbitmq-diagnostics -q listeners`. La ejecución usa el ID inspeccionado, no vuelve a resolver el nombre del contenedor.

El cliente corre dentro de ese contenedor y conecta a `127.0.0.1:5672`, vhost `/academico`, mediante AMQP 0-9-1. No depende de los puertos publicados al host ni conecta al broker original. No se recrearon ni reiniciaron servicios; no hubo operaciones AWS.

Cada ejecución genera un prefijo `p360.5b13l.<uuid>` (`P`) y declara solo estos recursos no durables:

```text
Publicador → P.x (direct) ── test ──→ P.q
                                     │ NACK requeue=false
                                     ▼
             P.dlq ←── dead ── P.dlx (direct)
```

La cola `P.q` define `x-dead-letter-exchange=P.dlx` y `x-dead-letter-routing-key=dead`. Las colas del ensayo quedan vacías al aprobar y no se purgan ni eliminan; la topología queda declarada para inspección. El ensayo no valida clustering, alta disponibilidad ni integración de la aplicación.

Véase [validación y evidencia](04-validacion-dlx-ack-nack.md).
