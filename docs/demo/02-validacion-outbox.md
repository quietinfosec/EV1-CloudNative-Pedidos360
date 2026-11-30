# Outbox local — 5B.13L

**PASS para el recorrido principal; FAIL para la suite extendida.** Ejecución `pedidos360-phase3-ed8e53ef`, 29-11-2026 a las 22:35 UTC−03, Java 21, puertos 28880/28881/28882. Comando reproducible en [diagnóstico](01-diagnostico-puertos.md). Los logs detallados quedaron en `%LOCALAPPDATA%/Temp/pedidos360-phase3-ed8e53ef`.

| POST autenticado a BFF | Solicitud sintética | Respuesta | Event ID | Correlation ID |
|---|---|---|---|---|
| `/api/productos` | `nombre=Phase3 ed8e53ef, descripcion=E2E, precio=12.34, stock=20` | 201, id 1, stock 20, activo | `9ac67b5e-2eb3-4af0-883c-e7e0d5e02aad` | `8f6b7336-ce01-4d13-a40a-384544d2d669` |
| `/api/pedidos` | `usuario=phase3-demo, total=12.34, estado=PENDIENTE` | 201, id 1, PENDIENTE | `4680eae0-dfe0-4509-b70d-d4962894d686` | `9b40c752-5dff-4b51-873d-01b045c330bf` |

El script comprobó `SELECT count(*)` = 1 para cada fila de negocio con los valores esperados. Por event ID, `producto_outbox_events` devolvió `KAFKA|SENT|0`; `pedidos_outbox` devolvió `kafka|DELIVERED|1`. Los topics `lab.phase3.ed8e53ef.productos` y `lab.phase3.ed8e53ef.pedidos` devolvieron los eventos con los mismos IDs y correlaciones, ambos partición 0, offset 0, clave 1. Las consultas de `product_event_audit` (filtrada por `PROCESSED`) y `consumer_event_audit` devolvieron una fila correlacionada por evento. Ambos grupos confirmaron 1/1 con lag 0 registros.

El replay avanzó ambos grupos a 2/2; la suite abortó con `Product republish did not log DUPLICATE`. No se acredita idempotencia completa ni se alcanzaron los casos siguientes. La comprobación de auditoría faltante existe como condición de fallo del script, pero no se inyectó ese escenario. La limpieza detuvo únicamente los cuatro contenedores del proyecto de ensayo y conservó datos. No se usó RDS.
