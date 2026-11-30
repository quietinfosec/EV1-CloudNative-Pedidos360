# Idempotencia persistente — 5B.13M

## Ejecución actual

`phase3-e2e.ps1 -Java <java21> -BffPort 28880 -OrdersPort 28881 -ProductsPort 28882`, proyecto `pedidos360-phase3-b78b50df`, 29-11-2026 22:43 UTC−03. Ambos POST sintéticos devolvieron 201, ID 1 en sus respectivas tablas. Eventos de Productos `32483928-f11d-45d0-9a2e-93a065b43c4a` (correlación `c42ab39e-f862-4515-8104-c99f4dca97bc`) y Pedidos `63fff255-d069-4e76-b17d-e753f77d6a7a` (correlación `e0920dc3-be10-4fe7-a158-00ed32f66c99`), topics `lab.phase3.b78b50df.productos` y `lab.phase3.b78b50df.pedidos`, ambos partición 0, offset original 0. SQL en `phase3_audit`: una fila antes y una después en cada tabla, snapshots originales idénticos. Offsets confirmados/finales 1/1 → 2/2, lag 0 registros. Reinicio del consumidor 23612 → 25460 mantuvo ambas cuentas en una fila. **PASS para replay persistente en ambos dominios.**

El control con IDs distintos quedó **PARTIAL**: ambos PUT devolvieron 200 y ambos DELETE 204, pero la espera de auditorías de actualización agotó el tiempo (`Timeout: update audits`); no se alcanzó la prueba DLT. Durante esa espera una consulta `SELECT event_type,count(*) FROM product_event_audit GROUP BY 1` mostró únicamente `producto.creado|1`. La suite completa salió con código 1; esto no invalida el replay ya comprobado ni explica la ausencia de la auditoría nueva. Los cuatro contenedores del ensayo quedaron detenidos, sin borrar volúmenes.

## Diagnóstico del ensayo anterior

El código 1 de 5B.13L se produjo en la búsqueda de `DUPLICATE`, después de que el script hubiera comparado los snapshots SQL originales y verificado una fila por tabla. Los offsets llegaron a 2/2 en los mismos grupos. Las consultas antes/después usan la misma base `phase3_audit` del proyecto aislado. No hay evidencia de duplicación ni de cambio de grupo o base en ese tramo. El código de Productos emite `DUPLICATE` como campo estructurado `outcome`, no como texto del mensaje (`Product event audited`); no se demostró por qué no apareció en la salida de aquel JAR.

Pedidos comprueba `existsById(eventId)` y la tabla tiene PK `event_id`. Productos usa `INSERT … ON CONFLICT (consumer_name, event_id) DO NOTHING`, preservando los metadatos de la primera entrega. Ambos consumidores examinados escriben auditoría, no repiten la operación de negocio. Esto no afirma semántica exactamente-una-vez para otros consumidores o efectos.

El ensayo compara filas y metadatos SQL completos antes y después de republicar el mismo payload y clave, y verifica el avance de los offsets de ambos grupos. El texto de log es diagnóstico opcional. El control con un `event_id` distinto usa una actualización por dominio y exige dos filas independientes, preservando la fila original.
