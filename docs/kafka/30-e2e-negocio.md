# E2E autenticado de negocio

El ensayo usa un cliente HTTP con JWT de un Keycloak aislado. Debe pasar por BFF y por el servicio de dominio, sin perfiles permisivos. La infraestructura original de RabbitMQ y los datos de la aplicación quedan fuera de alcance.

```mermaid
sequenceDiagram
    participant U as Cliente HTTP
    participant I as Keycloak aislado
    participant B as BFF
    participant S as Servicio de dominio
    participant D as PostgreSQL aislado
    participant K as Kafka
    participant A as Consumidor
    U->>I: Obtener JWT de prueba
    U->>B: Operación con bearer y correlationId
    B->>S: Propagar identidad y correlación
    S->>D: Persistir negocio y outbox
    S-->>U: Estado HTTP vía BFF
    S->>K: Relé publica con clave de agregado
    K->>A: Entregar evento
    A->>D: Persistir auditoría
```

Para cada flujo registrar estado HTTP, identificador de negocio, `eventId`, `correlationId`, estado del destino Kafka en Outbox, topic, key, partición, offset, grupo y fila de auditoría. No guardar JWT, contraseñas ni cabeceras de autorización en evidencias.

## Reproducción local (Windows)

Requiere Docker Compose, PowerShell, Maven y JDK 21. Desde la raíz, empaquetar los cuatro servicios y lanzar el script:

```powershell
foreach ($s in 'bff-service','productos-service','pedidos-service','pedidos-kafka-consumer') {
    mvn -f "backend/$s/pom.xml" -DskipTests package
    if ($LASTEXITCODE) { throw "Falló el build de $s" }
}
.\scripts\phase3-e2e.ps1
```

El script inicia un proyecto nuevo con PostgreSQL, RabbitMQ, Kafka y Keycloak propios, con puertos de loopback reservados. Crea una base separada para auditoría, topics y grupos únicos, y elimina únicamente los recursos del proyecto temporal al finalizar. Usa *password grant* del cliente de desarrollo con un JWT real; no prueba el login SPA (Authorization Code + PKCE). BFF valida emisor y audiencia; los servicios de dominio exigen JWT firmado, no el modo local permisivo. Los logs locales se guardan en el directorio temporal indicado por el script.

## Incidencias y límites del ensayo

En intentos previos, el arranque en frío de Keycloak agotó la espera y un JAR anterior del consumidor intentó insertar la columna `nombre`, ya eliminada del esquema. Se amplió la espera de disponibilidad y se reconstruyó el JAR antes del ensayo exitoso. Si cambia el esquema o el listener, recompilar y ejecutar con una base de auditoría nueva y aislada; no corregir una base existente para forzar el resultado.

## Resultado medido — 2026-11-29, laboratorio `2203ad1e`

Las cuatro solicitudes GET sin token (ambas rutas en BFF y las rutas directas a cada dominio) devolvieron **401**. Ambas solicitudes POST autenticadas vía BFF devolvieron **201** con ID de agregado `1`.

| Flujo | `eventId` | `correlationId` enviado y persistido | Outbox | Auditoría |
|---|---|---|---|---|
| Productos | `a4ad5f6a-9efe-4388-a4b5-b3796c4cc9a5` | `ed6789c7-2597-4c79-91be-664a6e785962` | Kafka y Rabbit direct/topic `SENT`, contador `0` | `product_event_audit`: `producto.creado` v1, `PROCESSED` |
| Pedidos | `17c60faa-319a-4d28-b9bf-550432ad7fcf` | `cad4df19-6f72-4c3f-9255-8cb04f42440e` | Kafka y Rabbit direct/topic `DELIVERED`, contador `1` | `consumer_event_audit`: `pedido.creado`, `PENDIENTE` |

La lectura de `lab.phase3.2203ad1e.productos` y `lab.phase3.2203ad1e.pedidos` confirmó ambos IDs, clave `1`, partición `0`, offset `0`. Los grupos `phase3-2203ad1e-products` y `phase3-2203ad1e-orders` confirmaron offset `1` de `1`, lag `0`. Esto prueba creación autenticada y efecto durable del consumidor; no cubre duplicados, recuperación ante fallas ni login de navegador.
