# Control de publicación de EP5/EP6

## Base y alcance

- Fuente preservada: `stabilize/kafka-recovery-20261111` (`7a07179`).
- Base verificada mediante fetch y consulta remota: `be8c9b100d3e0b59095546e283a127b42ef37d0f`.
- Corte inicial de esta revisión: `fdbe92b`. En ese punto, el rango saliente tenía dos commits lineales y tres archivos; ninguno de los 57 commits exclusivos de la fuente era alcanzable desde el candidato. Tampoco era alcanzable el blob conocido de autenticación académica introducido en `1894282`.
- Dos PDF y cinco PNG ya publicados en la base tienen el mismo hash que en el worktree. Se excluyen **del delta saliente**, no se certifica su contenido interno ni se altera la historia remota.

## Clasificación y autorización

| Hallazgo | Clasificación | Acción |
|---|---|---|
| Material de autenticación RabbitMQ en la historia fuente | CONFIRMADO | No importar sus commits ni su blob. Solicitar confirmación de rotación por el responsable; no repetir valores. |
| Valores `example_*` de la plantilla académica | EJEMPLO FICTICIO | Reemplazar localmente; no usar en el entorno real. |
| Coincidencias de expresiones de variables y nombres de configuración | FALSO POSITIVO cuando se comprueba que no contienen un valor | Revisar caso por caso; no convertir una coincidencia de patrón en una filtración confirmada. |
| Valores locales restantes, documentación operativa y binarios heredados | PENDIENTE DE REVISIÓN según el alcance del archivo | Clasificar, parametrizar o excluir del delta; no presumir que son publicables. |

El escaneo de formatos AWS/PEM/JWT en los dos commits iniciales no produjo coincidencias. Es un control heurístico, no una certificación del candidato final. Antes de publicar, repetir los controles en cada commit nuevo y en el diff total, revisar la ascendencia y confirmar el tratamiento del material de autenticación con el responsable. Hasta entonces no enviar la rama ni abrir un PR.
