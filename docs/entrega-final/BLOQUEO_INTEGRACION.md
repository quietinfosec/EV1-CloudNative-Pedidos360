# Estado local de la integración saneada

La rama `integration/ep5-ep6-sanitized` nace de `origin/main` (`be8c9b100d3e0b59095546e283a127b42ef37d0f`). El primer commit, `012d1fd`, incorpora solo el Compose académico parametrizado. Las demás rutas copiadas desde el árbol comprometido de `7a07179` son candidatas en el worktree, no parte del commit ni autorizadas para publicación. No se importó el trabajo pendiente de la rama fuente. No hubo merge, cherry-pick, push ni PR.

- Java 21 / Maven offline: 15 pruebas aprobadas, 0 fallos, errores u omitidas: dos de rollback/AFTER_COMMIT, ocho de Productos y cinco de seguridad de Kafka Admin. No se ejecutaron suites contra brokers compartidos.
- Angular en este worktree: `npm ci --offline --no-audit --no-fund` instaló 365 paquetes; `npm test` aprobó 18/18 en cuatro archivos; `npm run build -- --configuration cognito-demo` generó `dist/pedidos360-web-cognito-demo`. No acredita login real ni despliegue.
- Los seis Compose pasaron `config --quiet` con valores ficticios para la interpolación académica; no se arrancaron servicios. Los scripts PowerShell pasaron el análisis sintáctico.
- La revisión de formatos textuales es heurística. Quedan por clasificar literales de fixtures y configuración local, referencias operativas y posibles datos personales, revisar PDF/capturas heredados y resolver enlaces de documentos omitidos. Se dejaron fuera los cambios salientes de `docs/cloud`, `infra` y artefactos binarios documentales; esto no elimina lo que ya existía en `origin/main`.
- No hay evidencia de rotación o revocación. El material RabbitMQ previamente utilizado requiere rotación coordinada por sus responsables. No incluir los valores previos en un commit nuevo, aunque se hayan rotado.

**BLOCKED:** no publicar hasta cerrar la auditoría del conjunto completo, terminar la validación del candidato, crear commits revisados y volver a comprobar `origin/main` y la ascendencia antes del push ordinario de la rama de integración.
