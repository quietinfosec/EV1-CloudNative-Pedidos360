# Aislamiento de puertos — 5B.13L

29-11-2026, contexto Docker `desktop-linux`. `Get-NetTCPConnection -LocalPort 28080 -State Listen` y `Get-Process` identificaron Java PID 32924, activo desde 02:49:54 local. La inspección CIM identificó `bff-service.jar`; no se confirmó su proyecto Compose ni se volcó la línea de comandos. No se detuvo el proceso. `docker compose ls` y el inventario inicial confirmaron proyectos base, Kafka HA, ZooKeeper, carga y RabbitMQ académico preexistentes. `pedidos360-rabbitmq` y `pedidos360-rabbitmq2` y sus volúmenes quedan protegidos.

El script de ensayo usa el puerto BFF para bind Java, healthcheck y todas las llamadas API. `-BffPort 28880` superó ese puerto, pero abortó antes de Compose al detectar `28081` ocupado: **PASS** del control de conflicto. Se parametrizaron también `-OrdersPort` y `-ProductsPort`, que alimentan bind, healthchecks y URLs BFF. Defaults intactos; Compose no publica estos tres procesos Java y no requiere cambios. El precheck comprueba los siete puertos del ensayo y rechaza duplicados.

Nuevo comando: `./scripts/phase3-e2e.ps1 -Java <java21> -BffPort 28880 -OrdersPort 28881 -ProductsPort 28882`. PostgreSQL, Kafka, RabbitMQ y Keycloak se seleccionan por proyecto único y puertos de laboratorio, no por los servicios base.
