# Fase 3.1 — evidencia E2E autenticada

Ensayo Windows del 29 de noviembre de 2026 con `scripts/phase3-e2e.ps1` y `docker-compose.phase3-e2e.yml`. Se usaron instancias desechables de PostgreSQL, Kafka, Keycloak y RabbitMQ (compatibilidad), puertos loopback, grupos y topics únicos. Sin acceso al RabbitMQ original, AWS ni datos existentes. Esta evidencia omite tokens, contraseñas y cabeceras privadas.

## Creación autenticada: PASS (`01091557`)

- Sin JWT, `GET /api/productos` y `GET /api/pedidos` por BFF y directamente en sus respectivos servicios: **401** en los cuatro casos.
- Con JWT real de Keycloak, ambos `POST` por BFF: **201**, ID de negocio `1` en cada tabla, y `X-Correlation-ID` devuelto igual al enviado. Se verificaron stock `20` y precio `12.34` para el producto, y estado `PENDIENTE` y total `12.34` para el pedido.

| Flujo | `eventId` | `correlationId` | Outbox confirmada | Auditoría |
|---|---|---|---|---|
| Productos | `9179fbfe-3aa3-4a9a-b0ea-fc9102720151` | `137414b3-afec-4fb5-87a2-11e33770b32e` | `KAFKA`, `RABBIT_DIRECT`, `RABBIT_TOPIC`: `SENT`, 0 reintentos registrados | Una fila `producto.creado` v1, `PROCESSED` |
| Pedidos | `b4f8b369-6718-4031-95a7-05f024054cb8` | `cb294218-b864-40de-a50a-70c0a4f45d7a` | `kafka`, `rabbit-direct`, `rabbit-topic`: `DELIVERED`, 1 intento registrado | Una fila `pedido.creado`, `PENDIENTE` |

Ambos topics (`lab.phase3.01091557.productos` y `lab.phase3.01091557.pedidos`) contenían el evento correspondiente con clave `1`, partición `0` y offset `0`. Cada grupo de auditoría (`phase3-01091557-products` y `phase3-01091557-orders`) registró offset confirmado `1`, offset final `1`, lag `0`.

La obtención del JWT usa el cliente de desarrollo; no prueba el login mediante navegador.
