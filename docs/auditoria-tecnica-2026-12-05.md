# Auditoría técnica local — 2026-12-05

## Alcance y línea base

Repositorio clonado de `quietinfosec/EV1-CloudNative-Pedidos360`. Rama inicial
`main`, commit `d455fe80213d378e0af09155c5c4f6ad55bc461f` y árbol inicialmente
limpio. No se encontró `AGENTS.md` dentro del repositorio. El inventario Git
contiene 497 rutas versionadas.

El sistema contiene Angular, BFF y servicios Spring Boot para pedidos y
productos, administración de RabbitMQ y Kafka, consumidores de auditoría y
analítica, PostgreSQL, Kafka, RabbitMQ, Keycloak y ElasticMQ. Hay Compose base
y variantes académicas, scripts y documentación AWS. Las arquitecturas AWS y
las evidencias anteriores son propuestas o resultados históricos; no demuestran
la operación actual. Esta revisión es parcial: no se ha verificado cada ruta,
binario, dependencia ni ejecución de integración.

## Hallazgos y acciones

| ID | Prioridad | Componente y evidencia | Impacto y recomendación | Estado |
|---|---|---|---|---|
| A01 | Alta | `docs/entrega-final/ESTADO_PUBLICACION.md:5` registra exposición histórica de material de autenticación y ausencia de prueba de rotación. | Tratarlo como expuesto; responsable debe rotar y revocar en ventana autorizada, revisar accesos y todo el historial antes de publicar. No reproducir valores ni reescribir historial compartido. | BLOCKED |
| A02 | Alta | `application-aws.properties:17` de pedidos y productos usa `spring.jpa.hibernate.ddl-auto=update`; `OUTBOX.md` documenta migraciones manuales. | Cambios de esquema no controlados y divergencias posibles. Definir estrategia y respaldo, probar migraciones y rollback en base aislada antes de cambiar el perfil. | FAIL |
| A03 | Alta | `backend/*/OUTBOX.md` documenta outbox desactivado por defecto, migraciones manuales y posibles duplicados entre confirmación y commit. | La ruta after-commit no acredita entrega durable; outbox tampoco elimina duplicados. Validar recuperación, idempotencia y concurrencia por destino con brokers y PostgreSQL aislados. | PARTIAL |
| A04 | Alta | `docs/entrega-final/BLOQUEO_INTEGRACION.md:5-9` registra pruebas anteriores limitadas y la necesidad de revisar secretos y binarios; `README.md` indica AWS/A2 bloqueado. | No existe en esta revisión prueba E2E cloud autenticada ni evidencia de RDS/Gateway. Requiere entorno y autorización explícita; no se consultó AWS. | BLOCKED |
| A05 | Alta | `backend/pedidos-service/.../config/SecurityConfig.java:34-40` y su equivalente de productos crean `NimbusJwtDecoder` con JWKS; el BFF configura validadores adicionales de issuer y audiencia en `backend/bff-service/.../config/SecurityConfig.java:48-57`. | La configuración propia de servicios internos no establece explícitamente esos validadores; el aislamiento de red es relevante. Verificar aceptación y rechazo de JWT con issuer/audiencia incorrectos y acordar política antes de cambiar contratos de identidad. | PARTIAL |
| A06 | Media | `frontend/pedidos360-web/src/environments/environment.prod.ts:6-10` contiene marcadores de tenant y cliente. | El build pasa pero no acredita login funcional. Configurar identidad y URLs aprobadas y probar el flujo sin incluir secretos. | BLOCKED |
| A07 | Media | `scripts/run-local.ps1:12-18` elige por nombre descendente el JDK de `C:\Program Files\Java` cuando falta `JAVA_HOME`; en este equipo seleccionaría 25 y `docs/testing.md` exige 21. | Las pruebas pueden fallar con una versión incompatible. Configurar `JAVA_HOME` apuntando a un JDK 21 antes de usar el script; corregir la detección con pruebas de selección independientes. | FAIL |
| A08 | Media | `docker-compose.yml:290-293` usa una red externa y nombres fijos de contenedores y volúmenes. | `config --quiet` no comprueba existencia de red ni aislamiento; un arranque podría colisionar con instalaciones existentes. Verificar red, nombres y puertos antes de levantar; no se levantaron contenedores. | PARTIAL |
| A09 | Media | `docker-compose.yml:243-245,268-277`: Kafka local PLAINTEXT y UI sin autenticación, publicada en loopback. | Apropiado solo como laboratorio aislado; no exponer ni reutilizar en red compartida. Diseñar TLS, SASL y autorización antes de despliegue no local. | PARTIAL |
| A10 | Media | `backend/pedidos-analytics-service/README.md:5` indica descarte de mensajes inválidos; los documentos outbox indican semántica al menos una vez. | Riesgo de pérdida operativa y duplicación; medir errores y decidir política de cuarentena/reprocesamiento, luego verificar offsets y restauración con datos sintéticos. | PARTIAL |
| A11 | Media | `README.md:29` afirmaba que las guías EP5/EP6 no estaban comprometidas, aunque existen en `HEAD`; `docs/testing.md` llamaba vigente a evidencia de octubre; `docs/architecture.md` afirmaba ausencia total de credenciales. | Riesgo de decisiones basadas en estado o seguridad no demostrados. Se corrigieron esas afirmaciones y se señaló el carácter histórico y el alcance de AWS. | PASS |
| A12 | Media | `docs/evaluaciones/RIESGOS-Y-BLOQUEOS.md:7` afirma que Kafka Admin está ausente; `backend/kafka-admin-service/` existe en esta revisión. | La matriz es un corte histórico y no demuestra el estado actual ni funcionalidad del servicio. Revalidar operaciones autorizadas en un broker aislado. | PARTIAL |
| A13 | Media | `npm ci --offline --no-audit --no-fund` no consulta vulnerabilidades y avisa de cuatro scripts de instalación pendientes de aprobación. | El build y tests pasan en este equipo; no equivalen a auditoría de dependencias. Ejecutar análisis de vulnerabilidades autorizado y revisar avisos sin aprobar scripts automáticamente. | PARTIAL |
| A14 | Media | `docs/testing.md` identifica pruebas que usan RabbitMQ en `localhost:5672`; varias pruebas Kafka/PostgreSQL también necesitan infraestructura. | Ejecutarlas sin aislar podría alcanzar servicios ajenos o modificar datos. Preparar laboratorio desechable con nombres y puertos exclusivos antes de ejecutarlas. | BLOCKED |

## Resultados por área

- Arquitectura y contratos: **PARTIAL**. Se contrastaron documentos, BFF y
  perfiles representativos; no se trazaron todos los flujos.
- Seguridad y secretos: **PARTIAL**. Se revisaron configuraciones representativas
  y se buscaron nombres versionados `.env`, `.pem`, `.key`, `.p12`, `.jks`:
  sin coincidencias. Esto no es escaneo exhaustivo de contenido, binarios ni
  historial, y no demuestra ausencia de secretos.
- Persistencia y transacciones: **PARTIAL**. Documentación y configuración
  revisadas; sin PostgreSQL real ni pruebas de migración.
- Mensajería: **PARTIAL**. Se revisaron restricciones documentadas, no brokers,
  DLQ, replay, confirmaciones ni recuperación en ejecución.
- Compose: **PARTIAL**. La configuración base y variantes Kafka HA y ZooKeeper
  pasan validación sintáctica. No se iniciaron contenedores ni se validaron las
  restantes variantes.
- Frontend/BFF: **PARTIAL**. Tests aislados y build pasan; sin login real ni
  recorrido E2E.
- Scripts: **PARTIAL**. Análisis sintáctico de PowerShell sin errores; no se
  ejecutaron scripts operativos.
- Dependencias: **PARTIAL**. Instalación offline del lockfile y pruebas locales;
  sin evaluación actual de CVE ni compatibilidad completa.
- AWS Agent Toolkit: **PARTIAL**. `uvx` disponible; `aws` no aparece en PATH.
  Se observó una entrada de nombre `aws-mcp` en configuración global, sin
  inspeccionar valores ni comprobar conectividad. No se usaron credenciales ni
  se consultaron recursos. Instalar AWS CLI y comprobar la configuración y
  conectividad solo con autorización específica.

## Validación ejecutada

- `docker compose config --quiet`: **PASS**.
- `docker compose -f docker-compose.kafka-ha.yml config --quiet`: **PASS**.
- `docker compose -f docker-compose.kafka-zk.yml config --quiet`: **PASS**.
- `docker compose -f docker-compose.kafka-load.yml config --quiet`: **PASS**.
- `docker compose -f docker-compose.phase3-e2e.yml config --quiet`: **PASS**
  tras proporcionar una contraseña sintética de laboratorio. Sin esa variable,
  Compose rechaza la configuración como exige el archivo.
- Compose académico de RabbitMQ: **BLOCKED**, no validado en esta revisión.
- Análisis sintáctico de archivos `scripts/**/*.ps1` con parser PowerShell:
  **PASS**, sin errores informados.
- Java 21.0.9 y wrapper Maven offline: BFF **24 pruebas PASS**; RabbitMQ Admin
  **28 pruebas PASS**. Son pruebas locales, no validación cloud ni de broker.
- Node 24.19.0: `npm ci --offline --no-audit --no-fund`, `npm test`
  **18 pruebas PASS**, `npm run build` **PASS**. El build contiene configuración
  de producción con marcadores y no prueba autenticación.
- Java predeterminado del PATH: 25.0.1; existe JDK 21 y se seleccionó solo para
  los comandos Maven de esta auditoría.

## Pendientes y límites

No se ejecutaron suites completas de pedidos/productos, consumidores ni
analítica, ni pruebas reales de redes, bases, migraciones o brokers. No se
verificó la configuración efectiva del servidor MCP ni sus permisos. Para
cerrar los bloqueos se necesitan un laboratorio aislado, revisión humana de
historial y binarios, y responsables autorizados para rotación y validación AWS.
El proyecto **no se declara listo para producción o publicación**.

Archivos corregidos: `README.md`, `docs/README.md`, `docs/testing.md` y
`docs/architecture.md`, para distinguir el estado observado de evidencia
histórica y eliminar una afirmación de seguridad no verificada.
No se ejecutaron commit, push, despliegue ni modificaciones en AWS.

## Seguimiento de bloqueos — 2026-12-05

La revisión partió de `main` en `d455fe80213d378e0af09155c5c4f6ad55bc461f`.
Coincide con el commit de la línea base. El árbol ya contenía los cuatro
cambios documentales indicados arriba y este informe sin seguimiento; se
conservaron. Las comprobaciones siguientes son adicionales, no una auditoría
completa nueva.

### A01 — Material de autenticación: BLOCKED, prioridad alta

El documento histórico `docs/entrega-final/ESTADO_PUBLICACION.md:5` identifica
material de autenticación RabbitMQ, incluyendo cookie de autenticación entre
nodos, en `docker-compose.rabbitmq-academic.yml`, y cita el commit `1894282`.
`git cat-file -t 1894282` no encontró ese objeto en este clon no superficial;
por tanto no se puede verificar su contenido ni su alcanzabilidad aquí.

El historial local de ese archivo contiene `012d1fdeebb05052c1f85770e6e4237d7122db56`,
alcanzable desde `main`. Una comprobación que solo emitió nombres de campos y
clasificaciones encontró referencias a variables, no literales, para usuario,
contraseña y cookie en ese commit y en `HEAD`. Esto no identifica el valor
histórico ni demuestra su ausencia en otros archivos, objetos, ramas remotas o
artefactos. No se compararon valores ni se mostraron.

El responsable debe identificar el repositorio u objetos que contienen
`1894282`, verificar dónde se reutilizó el material, revocar y rotar credenciales
y cookie de forma coordinada, revisar accesos y auditar historial y binarios
antes de publicar. No se rotó, reescribió ni publicó nada.

### A05 — JWT entre servicios: BLOCKED, prioridad alta

`docs/authentication.md:9-12` fija issuer y audiencia del laboratorio local;
para Entra especifica patrones con identificadores de tenant y API aún
desconocidos. `backend/bff-service/src/main/resources/application-aws.properties`
y el perfil AWS de RabbitMQ Admin dejan issuer y audiencia vacíos por defecto.
En pedidos y productos `SecurityConfig.java:34-40` construye un decoder desde
JWKS, sin configurar validación explícita de issuer o audiencia. Los endpoints
protegidos exigen autenticación, pero no se ha establecido una política de
autorización por recurso o rol para estos servicios. Spring configura el
decoder Nimbus; no se ejecutó una prueba criptográfica independiente para
acreditar algoritmo permitido o rechazo de tokens sin expiración. Los tests que
usan `jwt()` o un decoder simulado no prueban firma ni validación real de claims.

No se cambió la autenticación: faltan issuer exacto y audiencia aceptada para
cada entorno, algoritmo autorizado y política de roles/ownership aprobada. El
equipo debe aportar esos datos y probar JWT firmados sintéticos con firma,
algoritmo, expiración, issuer y audiencia válidos e inválidos, además de
autorización por operación. Los valores de laboratorio no prueban el tenant AWS.

### A02 — Esquema y despliegue: BLOCKED, prioridad alta

Ambos servicios de dominio usan `ddl-auto=update` tanto en local como en AWS;
tests de dominio usan `create-drop` y el consumidor Kafka usa `validate`.
Existen V1 y V2 manuales para cada outbox, pero no una migración completa
confirmada del esquema de dominio. `OUTBOX.md` de cada servicio indica
aplicación manual. `scripts/deploy-backend-aws.ps1` prepara artefactos y no
ejecuta dichas migraciones. No se modificaron perfiles: cambiar AWS a `validate`
sin baseline y secuencia acordados podría impedir el arranque. El equipo debe
confirmar baseline, historial de versiones, respaldo, orden de despliegue y
rollback, y validarlos en PostgreSQL aislado.

### A03 y A14 — Integración aislada: BLOCKED

Docker respondió y la imagen `postgres:16-alpine` estaba disponible. Se creó
un contenedor PostgreSQL independiente con puerto loopback asignado
automáticamente y datos sintéticos. No se usaron los contenedores preexistentes.
Se intentó `ProductoOutboxPostgresIntegrationTests` con Maven offline y Java 21:
**BLOCKED**, Maven no pudo resolver `org.springframework.kafka:spring-kafka:3.2.4`
en caché; no se ejecutó ninguna prueba. El contenedor propio
`pedidos360-audit-8b9416bdfd` quedó detenido y conservado, sin borrar datos.

Para repetir: disponer de esa dependencia en caché y usar una base nueva
exclusiva y puerto aislado. La prueba de pedidos fija el puerto 55432 y exige
una base vacía con nombre de laboratorio; hay que verificar que el puerto esté
libre antes de reservarlo. La prueba de brokers de productos requiere además
RabbitMQ y Kafka aislados y variables de laboratorio; la imagen Kafka no estaba
disponible localmente. No se verificaron recuperación, idempotencia ni brokers.

### Herramientas AWS y OpenCode: PARTIAL

En el proceso de OpenCode, `uvx` está disponible y `aws` no aparece en PATH.
La revisión anterior observó una entrada `aws-mcp` en configuración global;
su presencia no acredita instalación completa, disponibilidad del toolkit ni
conectividad. No se mostraron valores ni se consultaron perfiles o AWS.
Instalador oficial de AWS CLI v2 para Windows, si el usuario decide instalarlo:
`msiexec.exe /i https://awscli.amazonaws.com/AWSCLIV2.msi`.
Tras instalar, abrir una sesión con PATH actualizado y comprobar `aws --version`;
la autenticación y pruebas contra AWS requieren autorización separada.

## Seguimiento adicional — estado del entorno actual

La rama continúa en `main`, commit `d455fe80213d378e0af09155c5c4f6ad55bc461f`.
Al iniciar seguían modificados `README.md`, `docs/README.md`,
`docs/architecture.md` y `docs/testing.md`; este informe seguía sin seguimiento.
Se conservaron sus contenidos y no se modificó código en este seguimiento.

### A01 — Secretos e historial: BLOCKED, prioridad alta

- `git cat-file -e '1894282^{commit}'` no encontró el objeto. Una ejecución
  local de `git fsck --full --no-reflogs --unreachable --no-progress` no
  informó objetos inalcanzables; no se contactaron remotos. Esto no permite
  validar el commit histórico mencionado por el informe de publicación.
- Una búsqueda limitada de patrones de identificadores de acceso AWS y
  cabeceras de claves privadas en 489 archivos de texto versionados no produjo
  coincidencias. No incluye binarios, contenido histórico completo, todos los
  formatos de secretos ni validación de credenciales. Las referencias variables
  en Compose no prueban por sí solas que el material histórico fuera ficticio.
- La exposición y su posible uso real siguen sin confirmación local. El
  responsable debe aportar el objeto o repositorio pertinente, revisar
  procedencia y alcance, y coordinar revocación y rotación si corresponde.

### A05 — Autenticación y autorización: BLOCKED, prioridad alta

La configuración del BFF añade validadores de issuer y audiencia solo cuando
los valores están presentes; su perfil AWS permite valores vacíos. RabbitMQ
Admin sigue ese patrón y exige rol `ADMIN` en `/admin/**`. Los servicios de
dominio usan un decoder JWKS sin validadores explícitos de issuer o audiencia y
exigen autenticación, no una política de propiedad por pedido. No se ha
demostrado la aceptación de algoritmos concretos ni la obligatoriedad del claim
de expiración con JWT firmados. La documentación local define issuer y
audiencia de Keycloak, pero no los identificadores de Entra para cada entorno.
Las políticas y valores pendientes requieren confirmación antes de modificar el
comportamiento de autenticación.

Con Java 21 y Maven offline, las clases `BffServiceConfigurationTests`,
`BffServiceAwsProfileTests` y `CognitoDemoSecurityTests` ejecutaron **11 tests
PASS**. Las clases de seguridad solicitadas de pedidos y productos quedaron
**BLOCKED** antes de ejecutar tests por la dependencia Kafka descrita abajo.
Estos resultados no sustituyen pruebas de firma, claims y autorización con JWT
sintéticos firmados.

### A02 — Esquema: BLOCKED, prioridad alta

Los perfiles local y AWS de pedidos y productos mantienen `ddl-auto=update`;
las configuraciones de prueba usan `create-drop` y el consumidor de Kafka usa
`validate`. Se localizaron las dos migraciones manuales de outbox por dominio,
`schema.sql` y `product-audit-schema.sql` del consumidor. No se encontró una
estrategia completa confirmada de baseline y migraciones para todas las tablas
de dominio. No se cambiaron perfiles: el equipo debe confirmar baseline,
orquestación, respaldo y rollback antes de exigir validación en AWS.

### A03/A14 — Dependencias y pruebas aisladas: BLOCKED

`spring-kafka` está declarado en `backend/productos-service/pom.xml` bajo el
parent Spring Boot 3.3.4; Maven resolvió la versión 3.2.4, pero el artefacto no
está disponible en la caché local. Maven offline falló antes de compilar tanto
en pedidos como en productos. No se contactaron repositorios remotos, conforme a
la restricción vigente. Se necesita disponer del artefacto desde los
repositorios configurados mediante un procedimiento autorizado, luego repetir
las pruebas en bases y brokers aislados.

El contenedor `pedidos360-audit-8b9416bdfd` se inspeccionó: imagen PostgreSQL 16,
estado detenido, publicación loopback con puerto asignado dinámicamente y
volumen Docker propio. El seguimiento anterior documenta su creación con datos
sintéticos; no se verificó el contenido del volumen en esta sesión y no se
reutilizó ni eliminó. La imagen Kafka no estaba disponible localmente. Las
pruebas de migración, recuperación, deduplicación y mensajería real siguen
pendientes.

### AWS CLI y Agent Toolkit: PARTIAL

AWS CLI 2.43.3 está disponible mediante su ruta absoluta y `uvx` está en PATH.
En la comprobación inmediatamente anterior de esta misma conversación, STS
devolvió **PASS** con región explícita; no se repitió la llamada aquí. Existe
una entrada `aws-mcp` en la configuración global y hay skills AWS instaladas.
No se verificaron conectividad ni permisos del MCP. Como ya existe configuración,
no se ejecutó `aws configure agent-toolkit` ni se sobrescribieron ajustes.
Si una configuración futura necesita recargar MCP o skills, reiniciar OpenCode
tras revisarla; no se afirma que el reinicio sea necesario para el estado actual.

### Validación y alcance

`git diff --check` pasó para archivos rastreados, con advertencias de conversión
de fin de línea. El informe no rastreado se revisa por separado. No se probaron
recursos AWS, ni se demuestra que el proyecto esté listo para producción o
publicación. No hubo commit, push, despliegue, rotación ni cambios en AWS.

## Seguimiento Maven y datos pendientes

La revisión partió de `main`, commit `d455fe80213d378e0af09155c5c4f6ad55bc461f`,
con los cuatro archivos documentales ya modificados y este informe sin
seguimiento. Se conservaron los cambios existentes.

### Dependencia y pruebas: PASS acotado

Los wrappers de pedidos y productos declaran Maven 3.9.9. Ambos POM usan
Spring Boot parent 3.3.4 y declaran `spring-kafka` sin versión directa.
No existe `~/.m2/settings.xml` ni `.mvn/maven.config` en esos dos módulos.
Maven online descargó `spring-kafka:3.2.4` desde Central y `compile` de
Productos terminó **BUILD SUCCESS**. No se cambiaron versiones, repositorios
ni archivos de dependencias.

El primer intento de tests offline quedó **BLOCKED** por falta de los JAR
transitivos `org.lz4:lz4-java:1.8.0` y
`org.xerial.snappy:snappy-java:1.1.10.5`. El intento online posterior los
descargó desde Central. Con Java 21, `RABBITMQ_PORT=1` y
`-Dtest=JwtSecurityTests,SecurityConfigTests`, los tests dieron:

- Pedidos: **PASS**, 6 pruebas, 0 fallos, 0 errores, 0 omitidas.
- Productos: **PASS**, 6 pruebas, 0 fallos, 0 errores, 0 omitidas.

Las pruebas usan H2 y decoders simulados o `jwt()` de Spring Security. No
acreditan validación criptográfica de firma, issuer o audiencia ni pruebas de
integración con PostgreSQL y brokers. No se reutilizó el contenedor detenido.

### Datos por confirmar: BLOCKED

- **Identidad:** issuer exacto, JWKS, audiencia y algoritmos permitidos para
  cada servicio y entorno. Evidencia: configuración aprobada del proveedor
  de identidad y variables de despliegue, contrastadas con
  `docs/authentication.md` y los `application-*.properties`.
- **Autorización:** roles o scopes por operación y reglas de propiedad de
  pedidos. Evidencia: política de acceso aprobada y contratos de API; el código
  actual de dominio exige autenticación pero no establece esas reglas.
- **Esquema:** baseline completo, mecanismo y registro de migraciones,
  secuencia de despliegue, respaldo y rollback por entorno. Evidencia: historial
  de migraciones y procedimientos aprobados de base de datos y despliegue.
  Los SQL V1/V2 documentados cubren outbox, no acreditan el esquema completo.

No se cambió código JWT ni `ddl-auto`; los valores y la estrategia productiva
no quedaron confirmados por los archivos consultados.

### Historial de autenticación: BLOCKED

La evidencia previa es limitada y el objeto `1894282` no existe en este clon.
Para concluir se necesita el clon o repositorio fuente que contenga ese commit,
sus referencias y la evidencia de revisión del historial y de los artefactos
asociados. No se inspeccionaron remotos ni se reprodujeron posibles secretos en
este seguimiento. No se hicieron rotaciones ni reescrituras.

## Cierre de seguimiento local

Línea base: `main`, commit `d455fe80213d378e0af09155c5c4f6ad55bc461f`,
coincidente con el registrado. Los cuatro documentos previamente modificados y
este informe sin seguimiento se conservaron. No hubo cambios de código.

### Historial: BLOCKED, prioridad alta

El objeto `1894282` no se encontró en el repositorio local. Se clonó el remoto
público documentado, sin credenciales interactivas, en una copia bare separada
bajo `C:/Users/Tokyotech/AppData/Local/Temp/opencode/`; el objeto tampoco
está disponible allí. La copia incluye las referencias anunciadas al clonar,
no demuestra ausencia en ramas no anunciadas, otros clones u objetos borrados.
Para concluir se necesita el clon fuente o una referencia que contenga
`1894282`, junto con los artefactos históricos y una revisión autorizada de su
procedencia. No se mostró material sensible ni se modificó historial.

### JWT: BLOCKED, prioridad alta

Los resultados previos de seguridad son 6 pruebas por dominio con H2 y
decoders simulados o `jwt()`; no prueban criptografía ni políticas de identidad
reales. La política productiva no queda definida por los documentos
consultados; no se cambiaron validadores.

| Dato pendiente | Componente | Evidencia requerida | Confirmación |
|---|---|---|---|
| Issuer y JWKS exactos por entorno | BFF, Admin y dominios | Configuración aprobada del IdP y despliegue | Responsable de identidad |
| Audiencias aceptadas por servicio | BFF, Admin y dominios | Registro aprobado de aplicaciones y contratos de tokens | Responsable de identidad y API |
| Algoritmos y obligatoriedad de expiración | Todos los resource servers | Política de seguridad y configuración del IdP | Responsable de seguridad |
| Roles y scopes por operación | API de dominios y BFF | Matriz de permisos aprobada | Responsable del producto y seguridad |
| Propiedad y acceso a pedidos | Pedidos y BFF | Reglas de negocio y casos de autorización aprobados | Responsable del producto |

### Migración de esquema: BLOCKED, prioridad alta

Los SQL V1/V2 de ambos dominios cubren outbox, no un baseline completo. Los
perfiles AWS mantienen `ddl-auto=update`. No se cambió la configuración.

| Decisión pendiente | Evidencia necesaria | Riesgo mientras falta | Responsable |
|---|---|---|---|
| Baseline y versiones de todas las tablas | Esquema inventariado y migraciones versionadas | Arranque o esquema divergente | Responsable de base de datos |
| Orden y mecanismo de migración/despliegue | Procedimiento aprobado y ensayo aislado | Incompatibilidad entre versiones | Equipo de despliegue |
| Respaldo y recuperación | Política y prueba de restauración | Pérdida de datos | Responsable de base de datos |
| Rollback y tratamiento de datos pendientes | Plan probado y punto de no retorno | Pérdida o duplicación de eventos | Responsables de datos y mensajería |

### PostgreSQL aislado: PARTIAL

Se inspeccionó el contenedor anterior: PostgreSQL 16, detenido, puerto publicado
en loopback y volumen propio. No se reutilizó porque el contenido del volumen
no se comprobó. Se crearon dos contenedores nuevos con datos sintéticos y
volúmenes independientes; quedaron detenidos y conservados.

- Pedidos: `mvnw.cmd -o -B -Dtest=OutboxPostgresIntegrationTests
  -Dsurefire.excludedGroups= -Dgroups=postgres test` — **PASS**, 4 pruebas,
  sin fallos ni omisiones. El puerto 55432 se comprobó libre antes de reservarlo.
  Contenedor: `pedidos360-review-pedidos-f6e8a8f4`.
- Productos: `mvnw.cmd -o -B -Dtest=ProductoOutboxPostgresIntegrationTests
  -Dsurefire.excludedGroups= -Dgroups=postgres test` — **PARTIAL**, 4 pruebas
  aprobadas y 1 omitida, sin fallos. Se asignó un puerto loopback dinámico.
  Contenedor: `pedidos360-review-fa3eb21055`.
- La prueba omitida requiere RabbitMQ y Kafka aislados, puertos específicos y
  variables de laboratorio; no se ejecutó. La imagen Kafka no estaba
  disponible en la comprobación anterior. Se necesita aprovisionar ambos
  brokers aislados y ejecutar el caso opt-in con su namespace sintético.
  La confirmación de brokers, recuperación extremo a extremo e idempotencia
  del consumidor siguen **BLOCKED**; el éxito SQL no demuestra esas garantías.

Se conserva la evidencia histórica STS PASS anterior sin repetirla; no se
consultaron ni modificaron recursos AWS. No hubo commit, push, despliegue,
rotación ni eliminación de contenedores o datos.
