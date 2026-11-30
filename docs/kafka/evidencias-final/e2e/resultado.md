# E2E autenticado aislado — intento y bloqueo

Fecha: 2026-11-09. Resultado: **NO EJECUTADO / NO VERIFICADO**.

## Comprobaciones observadas

- Docker Engine respondió versión 29.2.1.
- Existía un contenedor activo `pedidos360-kafka-load-kafka-load-1` (`apache/kafka:3.9.1`), publicado en `127.0.0.1:29094`. Una muestra de `docker stats --no-stream` mostró 183,70 % de CPU y 647,6 MiB; Docker informó 8 CPU y 16.604.848.128 bytes de memoria. Una muestra no caracteriza toda la carga, pero confirma actividad en el entorno compartido.
- El Compose principal usa nombres fijos `pedidos360-*`, la red externa `pedidos360-network` y volúmenes con nombres globales `postgres_data`, `rabbitmq_data`, `rabbitmq2_data` y `kafka_data`. Ejecutarlo no satisface el aislamiento solicitado.
- Las imágenes `postgres:16-alpine` y `apache/kafka:3.9.1` ya estaban presentes. Se descargó `rabbitmq:4.2-management`; la descarga de `quay.io/keycloak/keycloak:26.2` completó en un segundo intento después de que el primero agotara 90 segundos. Descargar imágenes modifica únicamente la caché compartida de imágenes; no se ejecutaron contenedores nuevos ni se tocaron volúmenes, redes o datos existentes.
- El perfil `local` desactiva la autenticación por defecto. La prueba debe sobrescribir `pedidos360.security.require-auth=true` y configurar `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` hacia el Keycloak aislado. No se obtuvo ni guardó token.
- El consumidor usa una base dedicada con esquema en `backend/pedidos-kafka-consumer/schema.sql`; no aplicar ese esquema a una base existente.

## Bloqueo

No se dispone de un host o límite de recursos que garantice que arrancar cuatro dependencias adicionales y dos procesos Java no afecte la carga activa existente. Aunque nombres, red, puertos y almacenamiento pueden aislarse, compartir CPU, memoria y E/S con ese Kafka de carga no cumple la condición de no afectarlo. Por ello se detuvo el intento dentro del límite de tiempo, sin iniciar el E2E. No se afirma que la API autenticada, la persistencia, la publicación ni el efecto del consumidor funcionen.

## Pasos precisos para completar en un entorno separado

1. Usar otra máquina/VM Docker independiente, o esperar a una ventana autorizada sin carga; confirmar con el responsable que ejecutar pruebas no afectará otras cargas. No detener la carga existente para conseguirlo.
2. Crear un Compose de prueba separado, con sufijo aleatorio único para proyecto, red, contenedores, volúmenes y topic; no importar `docker-compose.yml` por sus nombres fijos. Reservar puertos de loopback libres. Crear Postgres, RabbitMQ, Keycloak y Kafka nuevos; no montar volúmenes existentes. Importar `infra/keycloak/realm-pedidos360.json` en modo solo lectura en Keycloak. Configurar listeners Kafka y URL JWKS alcanzables desde los procesos correspondientes.
3. Crear dos bases nuevas y separadas: pedidos y auditoría. Aplicar `backend/pedidos-kafka-consumer/schema.sql` solo a la base de auditoría. Crear explícitamente topic único y, si aplica, su DLT; usar grupo de consumidor único.
4. Arrancar consumidor con datasource de auditoría, bootstrap aislado, grupo y topic únicos, y `consumer.kafka.enabled=true`. Arrancar pedidos-service con Postgres y RabbitMQ aislados, autenticación obligatoria, JWKS del realm aislado, `KAFKA_PUBLISH_ENABLED=true`, bootstrap y topic únicos. Verificar salud y ausencia de conexiones a recursos existentes.
5. Obtener token del Keycloak aislado en memoria, sin imprimirlo ni guardarlo. Verificar rechazo sin token y enviar un POST válido autenticado a `/api/pedidos`; registrar solo estado e identificador no sensible.
6. Verificar mediante consultas de solo lectura: fila del pedido en Postgres de pedidos; evento correspondiente en el topic aislado; fila con `event_id`, `pedido_id` y `event_type` correlacionados en `consumer_event_audit` de la base separada; y offset del grupo aislado. Redactar cualquier credencial o token antes de guardar evidencia.
7. Conservar recursos nuevos sin eliminarlos según la instrucción; registrar identificadores y ubicación para su posterior gestión autorizada.
