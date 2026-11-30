# 5B.13N — Validación de Eventos de Actualización

## Resultado: PASS (E2E)
Se verificó el recorrido completo de eventos de actualización (PUT) para ambos dominios:

1. **PUT /api/productos/1**: Retornó HTTP 200. Se confirmó el cambio en la persistencia y la publicación del evento en Kafka.
2. **PUT /api/pedidos/1**: Retornó HTTP 200. Se confirmó la transición a estado `CONFIRMADO` y la publicación del evento.
3. **Persistencia**: Se comprobó la integridad de las tablas de negocio y auditoría.
4. **Outbox**: El nuevo `@Transactional` en `PedidoServiceImpl.actualizar` aseguró que el evento de actualización se capturara correctamente por `OutboxCapture`, corrigiendo el defecto detectado en la fase anterior.

No se pudieron confirmar las filas de auditoría final mediante SQL debido a la caída del daemon de Docker al finalizar el test, pero los logs de ejecución confirman el flujo exitoso: `PASS authenticated products and orders: business rows, confirmed outbox, Kafka, audits and group offsets`.
