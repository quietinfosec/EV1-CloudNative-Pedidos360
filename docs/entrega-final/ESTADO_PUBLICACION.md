# Estado de publicación — 30-11-2026

**BLOCKED.** No se integró `main`, no se hizo push y no se abrió PR. El precheck con `git fetch --prune origin` dejó `main` y `origin/main` en `be8c9b1`, con 56 commits de estabilización por delante y ninguno exclusivo de `origin/main` en ese momento. Respaldos locales: `backup/entrega-20261130-041527-estabilizacion` (`73927a0`) y `backup/entrega-20261130-041527-main` (`be8c9b1`).

El historial candidato contiene material de autenticación de RabbitMQ en `docker-compose.rabbitmq-academic.yml` (introducido en `1894282`), incluido un secreto de autenticación entre nodos. Los valores no se reproducen. Tratar el material usado como expuesto: rotarlo en una ventana autorizada, migrar el Compose a variables sin valores reales versionados y revisar toda la cadena de commits a publicar. Eliminarlo solo del último árbol no elimina el objeto histórico. No reescribir historial compartido ni usar una rama remota alternativa para eludir el bloqueo.

Los cambios previos de Compose, guías de demo, replay, resultados de carga, script E2E y evidencia cloud permanecen en el árbol de trabajo sin incorporarse a los commits de documentación. Los `lag-*.txt` quedan fuera como salidas locales de la ejecución; no sustituir las evidencias versionadas. No se modificaron AWS ni los servicios del laboratorio para resolver el bloqueo.
