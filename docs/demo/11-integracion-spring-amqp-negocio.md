# 5B.13N — Integración Spring AMQP de Negocio

## Resultado: PARTIAL (Pendiente de ajuste de puerto)

Se han identificado 12 tests de integración de negocio (6 Pedidos, 6 Productos) diseñados para validar la publicación y consumo con el RabbitMQ académico.

- **Estado**: La suite de tests de negocio se encuentra preparada, pero actualmente falla con `EOFException` al intentar conectar.
- **Causa raíz**: Los tests de integración están configurados para conectar al puerto `5672` (interno del contenedor), en lugar del puerto `18687` expuesto en el laboratorio académico.
- **Acción requerida**: Ajustar la configuración de `spring.rabbitmq.port` en los perfiles de test de integración para utilizar `18687`. No se ha realizado el cambio para evitar alterar las configuraciones base antes de una revisión autorizada.
