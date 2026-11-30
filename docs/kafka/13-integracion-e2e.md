# Integración E2E — resultados reales

## 2026-11-11: flujo autenticado limitado

Se usó una base nueva `lab_outbox_20261111`, vhost Rabbit `lab-outbox-20261111`, topics Kafka nuevos y datos sintéticos. Se aplicaron manualmente únicamente las dos migraciones outbox y se activaron las rutas opt-in. Se obtuvo un token Keycloak local en memoria mediante password grant del cliente de desarrollo (no se guardó token; no es prueba del login Authorization Code + PKCE de la SPA). El BFF validó el token. Los servicios de dominio estaban en **modo local permisivo**, por lo que no se validó JWT extremo a extremo en cada downstream.

```mermaid
sequenceDiagram
 participant C as Cliente sintético
 participant B as BFF
 participant P as Pedidos
 participant DB as PostgreSQL laboratorio
 participant K as Kafka
 participant A as Auditoría Kafka
 C->>B: POST con Bearer (201)
 B->>P: proxy
 P->>DB: pedido y outbox transaccional
 P->>K: relé confirma envío
 K->>A: consumo
 A->>DB: fila auditada
```

- `POST /api/pedidos` por BFF: HTTP 201, pedido ID 1, evento `4202156e-8981-4eb0-a586-b924951cf1d4`; Rabbit direct/topic y Kafka `DELIVERED` en outbox. Kafka `lab.outbox.pedidos.20261111` partición 0, offset 0, key `1`. Consumidor Kafka de auditoría escribió fila con el mismo eventId y pedidoId en la base de laboratorio; el grupo `lab-outbox-audit-20261111` mostró offset 1/1, lag 0 para la partición 0. `correlationId=null`: no se propaga desde la solicitud en el código actual.
- `POST /api/productos` por BFF: HTTP 201, producto ID 1, evento `6861bff9-f253-46aa-be75-856d89550114`; Rabbit direct/topic y Kafka `SENT` en outbox. Kafka `lab.outbox.productos.20261111` partición 0, offset 0, key `1`; un consumidor de consola leyó el evento. **No existe consumidor de negocio de productos que genere un efecto final verificable**; por tanto el flujo equivalente de productos queda parcial.
- Estos resultados son de desarrollo local RF1 y no acreditan seguridad de producción ni persistencia de una intención Outbox para mensajes previos a la activación.

## 2026-11-12: recuperación tras indisponibilidad simulada

En base nueva `lab_outbox_recovery_20261111`, la instancia de prueba apuntó inicialmente a un **endpoint Kafka sin broker** `localhost:29999` (no se detuvo el broker compartido). Un POST directo a `localhost:18081` en perfil local permisivo devolvió 201. La fila Kafka del evento `9d1b0e54-496c-40d5-bbed-08bb7eea76eb` permaneció `PENDING`; los dos destinos Rabbit se marcaron `DELIVERED`. El primer intento Kafka terminó con timeout; se detuvo solo el proceso Java de prueba propio y la fila siguió `PENDING`, intentos 1.

Se reinició la misma instancia con bootstrap `localhost:9094`, misma base y topic `lab.outbox.recovery.20261111`. La fila pasó a `DELIVERED`, intentos 2, con el mismo eventId. Console consumer leyó partición 0, offset 0, key `1`, mismo eventId. Esto demuestra recuperación ante endpoint inaccesible y reinicio del proceso; **no se simuló caída del broker real ni del proceso en el intervalo exacto commit→primer envío**.

## Reproducción y precauciones

Leer antes `backend/pedidos-service/OUTBOX.md` y `backend/productos-service/OUTBOX.md`. Crear una base/vhost/topics de prueba nuevos y únicos; nunca usar datos existentes ni credenciales reales en evidencias. Aplicar migraciones explícitamente a esa base y crear `schema.sql` del consumidor solo en base dedicada. Configurar BFF con Keycloak local, servicios con esa base/vhost, confirma/returns Rabbit, Outbox opt-in y bootstrap/topics de prueba. Obtener JWT en memoria; no imprimirlo. Confirmar 401 sin token y 201 con token, consultar BD y topic, y verificar auditoría/offset. No borrar recursos; no hacer replay a topics de negocio. La secuencia exacta de las pruebas automatizadas está pendiente de convertirse en script reproducible seguro.
