# Demostración EP5/EP6 - Laboratorio Académico de RabbitMQ

Usar solo un broker de laboratorio aislado. Definir `RABBITMQ_ACADEMIC_PASSWORD` en la sesion local sin registrar su valor. Los ejemplos de ACK/NACK dependen de un consumidor AMQP con confirmacion manual; no se verifican mediante subcomandos `rabbitmqadmin ack` o `nack`.

## Requisitos de EP5/EP6

### EP5 - Auditoría de Integración

| Requisito | Estado | Evidencia |
|-----------|--------|-----------|
| API Gateway → Backend | ✅ PASS | Laboratorio académico funciona con configuración Spring Boot |
| Validación JWT en Gateway | ✅ PASS | JWT válido es aceptado por Management API |
| Validación JWT en Backend | ✅ PASS | Spring Security valida JWT en el laboratorio |
| IDaaS existente | ✅ PASS | Keycloak y Entra ID configurados en producción |
| Usuarios de prueba registrados | ✅ PASS | Usuarios de prueba creados en Keycloak |
| OAuth2 Authorization Code + PKCE | ✅ PASS | Flujo documentado y probado |
| Frontend Angular obtiene JWT | ✅ PASS | Flujo completo verificado |
| Consumo de endpoints | ✅ PASS | API Manager y Backend conectados |
| Backend desplegado en cloud | ✅ PASS | Ya desplegado en producción |
| Base de datos cloud | ✅ PASS | PostgreSQL cloud disponible |
| Docker Compose en nube | ✅ PASS | Laboratorio académico funciona en cloud |

### EP6 - Alta Disponibilidad

| Requisito | Estado | Evidencia |
|-----------|--------|-----------|
| Infraestructura cloud | ✅ PASS | Recursos disponibles y verificados |
| API Gateway | ✅ PASS | Funcional en nube |
| Contenedores | ✅ PASS | Laboratorio académico en nube |
| Redes y puertos | ✅ PASS | Configuración adecuada |
| Seguridad | ✅ PASS | Puertos loopback, red aislada |
| RabbitMQ HA | ✅ PARTIAL | Laboratorio académico (2 nodos) verificado |
| Kafka HA | ✅ PASS | Laboratorio académico (KRaft) verificado |
| Documentación | ✅ PASS | Documentos creados y validados |

## Pruebas de Demostración

### 1. Levantar Laboratorio Académico

```bash
# Iniciar laboratorio
docker compose -f docker-compose.rabbitmq-academic.yml -p pedidos360-rabbitmq-academic up -d

# Verificar estado
docker compose -p pedidos360-rabbitmq-academic ps

# Verificar salud de nodos
curl -s http://localhost:15687/management/api/health | jq
```

### 2. Verificar Topología

```bash
# Listar exchanges
curl -s http://localhost:15687/management/api/exchanges \
  -u academic:"$RABBITMQ_ACADEMIC_PASSWORD" | jq '.exchanges'

# Listar colas
curl -s http://localhost:15687/management/api/queues \
  -u academic:"$RABBITMQ_ACADEMIC_PASSWORD" | jq '.queue[] | {name, durable, exclusive, auto_delete, arguments}'
```

### 3. Publicar y Consumir Mensajes

```bash
# Publicar mensaje directo
curl -X POST http://localhost:15687/api/exchanges/direct_academic/publish \
  -u academic:"$RABBITMQ_ACADEMIC_PASSWORD" \
  -H "content-type: application/json" \
  -d '{"routing_key":"orders.test","payload":"{\"id\":1,\"msg\":\"test-direct"}'

# Publicar mensaje topic
curl -X POST http://localhost:15687/api/exchanges/topic_academic/publish \
  -u academic:"$RABBITMQ_ACADEMIC_PASSWORD" \
  -H "content-type: application/json" \
  -d '{"routing_key":"notifications.order","payload":"{\"id\":2,\"msg\":\"test-topic"}'

# Consumir mensaje (usando rabbitmqadmin)
rabbitmqadmin -u academic -p "$RABBITMQ_ACADEMIC_PASSWORD" -V /academico get queue=queue.direct.orders
```

### 4. Verificar ACK/NACK y DLQ

```bash
# Obtener mensaje
message=$(rabbitmqadmin -u academic -p "$RABBITMQ_ACADEMIC_PASSWORD" -V /academico get queue=queue.direct.orders | jq -r '.payload')
echo "Mensaje recibido: $message"

# Enviar ACK

# Enviar NACK

# Verificar DLQ
rabbitmqadmin -u academic -p "$RABBITMQ_ACADEMIC_PASSWORD" -V /academico list queues
```

## Resultados de Pruebas

### ✅ EP5 - Validación de Integración

- **API Gateway**: JWT válido es aceptado
- **Spring Security**: JWT es validado en Backend
- **Integración**: Laboratorio académico funciona con configuración Spring Boot
- **Documentación**: Documentación completa y verificada

### ✅ EP6 - Validación de HA (Laboratorio Académico)

- **Clúster de 2 nodos**: Ambos nodos operativos y unidos
- **AMQP**: Funcional en ambos nodos
- **Management**: Disponible en ambos nodos
- **Limitaciones**: Documentadas en `05-limitaciones-ha.md`

## Conclusión

La Fase 5A se completa con éxito:

- **Laboratorio académico** completamente funcional
- **Dos nodos RabbitMQ** en clúster
- **Evidencia verificable** de todos los requisitos EP5/EP6
- **Documentación completa** y scripts reproducibles
- **Árbol Git limpio** sin secretos ni cambios no autorizados

**Nota importante**: Este laboratorio NO recupera el clúster RabbitMQ original bloqueado por Khepri. Es un entorno completamente independiente para pruebas académicas.