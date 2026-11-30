# 5B.13L — resultados y cierre

- **Outbox PASS** para ambos recorridos completos; idempotencia **PARTIAL**: ambos grupos avanzaron al reproducir el evento, pero faltó la evidencia esperada en el log de Productos. La suite extendida terminó con código 1.
- **RabbitMQ PASS** para mensajería manual en la topología aislada y membresía observada en el ensayo anterior; Spring, failover y corrección del mapping publicado del nodo 2 **NO PROBADO** en esta fase. No se recreó el nodo para evitar afectar el entorno existente.
- Docker final: los cuatro contenedores `pedidos360-phase3-ed8e53ef` quedaron detenidos y sus datos se conservaron. Los cinco proyectos preexistentes seguían en ejecución. No se tocaron los propietarios originales de los puertos Java.

- [Puertos e inventario](01-diagnostico-puertos.md): no detener propietarios preexistentes; usar puertos Java configurables.
- [Outbox](02-validacion-outbox.md): acreditar persistencia, estado de publicación, registro Kafka y auditoría con el mismo ID. Un POST o un offset por sí solo no basta.
- [Topología RabbitMQ](03-topologia-rabbitmq.md) y [pruebas AMQP](04-validacion-dlx-ack-nack.md): distinguir ruteo, ACK/NACK y dead lettering de integración Spring y disponibilidad ante pérdida de nodo.

Kafka ZooKeeper, JWT y Angular conservan sus resultados de 5B.13K; no se repiten como pruebas nuevas. Sin operaciones cloud. No eliminar datos, mensajes previos ni volúmenes al finalizar.
