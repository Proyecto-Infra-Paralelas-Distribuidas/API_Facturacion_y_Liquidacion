# Fase 6. CI/CD, pruebas automatizadas y GHCR

Registro del 2026-12-04T23:01:17-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, commit `2476dec`. Ubuntu WSL2 y Docker Desktop.

## Objetivo y estado inicial

Auditar y consolidar pruebas, construcción y publicación, y preparar la trazabilidad de un artefacto común para Floci y EC2. Docker Desktop 28.3.3 y Compose 2.39.2. WSL2 carecía de Java y Maven nativos y el checkout carece de Wrapper. Había 45 GiB libres en el disco del repositorio y 5,7 GiB disponibles en WSL2. Floci estaba operativo, nodo Ready, API 2/2, PostgreSQL 1/1, dos endpoints API y HTTP 200 por pod. Los UID y el estado previo de Git quedaron registrados. [Línea base](../cicd/fase-06-inicial-2026-12-04.txt)

## Auditoría del workflow y mejoras

Solo se encontró `.github/workflows/deploy.yml`. El anterior disparaba PR y push hacia main, compilaba con Temurin 21, caché Maven y `mvn -B verify`. Usaba Maven del runner sin fijar versión. Docker Buildx construía después de pruebas y el mismo job tenía permiso packages:write incluso para PR. El login GHCR estaba condicionado a push. Publicaba la versión fija y el SHA corto, inyectaba GIT_SHA completo, compartía caché GitHub Actions y no declaraba plataforma. Un tercer job consultaba EC2_URL si existía. La actualización de EC2 dependía de un Watchtower externo al runner. Floci se mantenía manual. El nombre deploy.yml sugería que GitHub Actions desplegaba directamente, aunque publicaba artefactos y observaba EC2.

| Componente | Estado anterior | Cambio realizado | Validación | Resultado | Pendiente |
|---|---|---|---|---|---|
| Pruebas Maven | Java 21, caché y verify | Continúa el gate y registra la versión Maven. Límites de tiempo por job | Suite local en Maven del Dockerfile | 19 correctas | Ver ejecución en runner y acordar un pin Maven o Wrapper si se requiere una versión exacta |
| Construcción PR | Job compartido con permiso de paquetes | Job separado linux/amd64, sin login ni publicación, contents:read | YAML y grafo de jobs | Estructura comprobada | Ejecutar PR autorizado |
| Publicación | Tag de versión mutable y SHA corto | Job exclusivo de push a main del repo original. GITHUB_TOKEN con packages:write solo allí. SHA completo y versión Maven asociada al commit | Reglas, etiquetas y versión verificadas localmente | Candidatos separados de la etiqueta final | Confirmar acceso del paquete al repositorio y ejecutar push autorizado |
| Trazabilidad | GIT_SHA sin resumen de digests | Etiquetas OCI source/revision/version y resumen con digest publicado y manifiesto amd64 | Se ejecutó el paso de lectura contra la imagen publicada de referencia | Resultado coincide con los digests conocidos | Verificar la publicación del commit definitivo |
| Acceso y efectos remotos | checkout persistía por defecto. Verificación EC2 podía hacer solicitudes | Checkout sin persistencia de credenciales. Acciones oficiales fijadas por SHA de sus referencias mayores. Se retiró la consulta a EC2 | Sintaxis, permisos, referencias y condiciones | PR sin escritura y sin llamadas a EC2 | Revisar protección de main y regla de PR obligatorio con el equipo |
| Contexto Docker | Exclusiones parciales | Allowlist Dockerfile, pom.xml y src/ | Build local de prueba | Build exitoso con ese contexto | Considerar fijar digests de imágenes base |
| Procedimiento | README describía actualización automática tras cada merge | Guía de candidatos, promoción por digest y actualización coordinada | Revisión documental | Procedimiento registrado | Acordar uso de Watchtower o despliegue controlado |

Se conservaron pull_request y push a main, sin introducir pull_request_target. No se ejecutó código no confiable con acceso de publicación en los PR. El SHA de cada acción se resolvió por lectura con git ls-remote en los repositorios oficiales, manteniendo sus versiones mayores. No se incorporaron secretos de AWS, SSH, Floci ni tokens personales. La protección real de ramas y la configuración de acceso del paquete quedan por verificar con los administradores. [Validación YAML, Bash y digest](../cicd/fase-06-workflow-2026-12-04.txt) · [Publicación con token y pinning](https://docs.github.com/en/packages/managing-github-packages-using-github-actions-workflows/publishing-and-installing-a-package-with-github-actions)

## Pruebas Maven reales

POM Spring Boot 3.3.5, Java 21, spring-boot-starter-test y plugin de empaquetado Boot. No se encontraron perfiles de prueba, Failsafe explícito ni configuración propia de Surefire. El runner usó Surefire heredado. MotorLiquidacionTest usa fuentes falsas con latencia y prueba cálculo, ejecución secuencial y paralela, igualdad, concurrencia, advertencias, error de dependencia y redondeo. ClientesHttpTest usa HttpServer efímero en 127.0.0.1, prueba Reportes y Mantenimiento, paginación y filtros, reintento 429 y errores 503. PeriodoTest verifica ventanas de calendario. No se hallaron pruebas automatizadas de persistencia, arranque Spring con JDBC, sobrecarga de la API ni integración real. Los casos 429/503 de clientes prueban respuestas de proveedores simulados, no la saturación de esta API.

| Suite | Ejecutadas | Correctas | Fallos | Errores | Omitidas | Tiempo de suite |
|---|---:|---:|---:|---:|---:|---:|
| ClientesHttpTest | 9 | 9 | 0 | 0 | 0 | 2,193 s |
| PeriodoTest | 3 | 3 | 0 | 0 | 0 | 0,009 s |
| MotorLiquidacionTest | 7 | 7 | 0 | 0 | 0 | 1,267 s |
| Total | 19 | 19 | 0 | 0 | 0 | 76 s para el contenedor, incluida preparación |

Se exportaron pom.xml y src con git archive del commit, verificando que no tenían cambios locales. Se ejecutó `docker run --rm --name voltrix-equipo7-fase6-maven --memory 1536m --cpus 2 --mount type=bind,source=<temporal>,target=/work -w /work maven:3.9-eclipse-temurin-21 bash -ec "java -version; mvn --version; mvn -B verify"`. Java 21.0.12.1, Maven 3.9.16 y código de salida Maven 0. No se montaron credenciales ni bases de datos. Maven descargó dependencias públicas. El contenedor dejó archivos Surefire bajo root en el directorio temporal; se extrajo solo el resumen por caso y se limpiaron esos archivos con un contenedor sin red y montaje exclusivo. [Ejecución Maven](../cicd/fase-06-maven-2026-12-04.txt) · [Resultados Surefire por caso](../cicd/fase-06-surefire-casos-2026-12-04.txt)

## Dockerfile y construcción local

Dockerfile multietapa con Maven 3.9/Temurin 21, dependency:go-offline y package con -DskipTests. La etapa final usa Temurin 21 JRE, instala curl, ejecuta como usuario app, expone 8080 y utiliza exec para señales al proceso Java. JAVA_OPTS reserva 64 MiB de heap inicial, máximo 200 MiB y SerialGC. Los límites externos se configuran en Docker o Kubernetes. El Dockerfile carece de HEALTHCHECK interno; se usan sondas Kubernetes y comprobaciones del entorno. Las etiquetas de las imágenes base son móviles y apt tampoco fija la versión exacta de curl. Fijar digests puede mejorar la estabilidad del insumo base y exige una política de actualización. El build Docker no ejecuta pruebas; el gate Maven anterior y el run local sí lo hicieron.

`docker build --platform linux/amd64` con GIT_SHA y etiquetas OCI construyó `facturacion-liquidacion:avance3-ci-local`. La fuente Java, POM y Dockerfile provienen de 2476dec; el .dockerignore incorpora un cambio local de esta fase. Salida 0, 135 s y 135.665.980 bytes según Docker. ID devuelto por Docker: sha256:4e8ef1845954b576c4dd97b8918ead5be408f7bfd860366312a05dd22da3e1ea. Config OCI: sha256:ba491ee840da73cf74b0ca791198e5fb82d84c45038013f08ff3aa175a69a529. La imagen es amd64, ejecuta como app y contiene el GIT_SHA completo. Se conservó la etiqueta de prueba para inspección y las etiquetas anteriores no se sobrescribieron. [Construcción e inspección](../cicd/fase-06-build-2026-12-04.txt)

## Prueba de ejecución aislada

Se emplearon dos contenedores exclusivos en una red Docker interna sin publicar puertos al host. PostgreSQL usó un tmpfs exclusivo, credencial efímera y límites de 256 MiB. La API corrió con 400 MiB y URLs externas vacías. Se observó HTTP 200 con baseDatos ok, versión 1.1.0, commit 2476dec, contrato OpenAPI y 404 esperado para un periodo sin datos. Hikari abrió una conexión y SQL de solo lectura confirmó public.liquidacion. Se midieron API 154,9 MiB y PostgreSQL 64,67 MiB, ambos con cero reinicios y OOMKilled false. Se limpiaron únicamente la red y los contenedores creados, con salida 0. No se probaron generación ni arranque concurrente de dos réplicas sobre base vacía. [Prueba aislada](../cicd/fase-06-smoke-2026-12-04.txt)

## Estrategia del artefacto único y coordinación

Una etiqueta de versión es el nombre de una entrega y puede moverse en GHCR. La etiqueta sha-<commit completo> permite identificar el candidato, y versión-git-SHA conserva esa relación sin reutilizar la etiqueta de entrega. El digest del índice OCI identifica el conjunto de manifiestos y puede contener provenance. El digest linux/amd64 identifica el manifiesto que debemos desplegar en los dos destinos. El ID Docker depende de la representación local y el SHA Git identifica el código. Registrar todos por separado. Para la imagen remota actual, el índice es sha256:59ad87085cedf007fd8e075cbefb4d11a3faa3327416da25dc63c9baa0635bd5 y el manifiesto amd64 es sha256:0b0f1bb712529a5b07a876e374a32f7489b86796c28e1c5f8b46c620029f98a4. Esta referencia sigue siendo del avance previo. [Paso de resumen validado](../cicd/fase-06-workflow-2026-12-04.txt)

1. Revisar la rama de backend de Persona 1 y avance-3-infraestructura mediante PR. Resolver conflictos con responsables, ejecutar verify y acordar la corrección de inicialización antes de aprobar el commit definitivo.
2. Probar arranque concurrente en base desechable y validar la versión Maven, app.version y contrato. Confirmar que el backend y la infraestructura integrados corresponden al commit de entrega. No se ejecutó merge.
3. Con autorización y acceso al paquete, publicar el candidato desde main. Guardar el resultado del job, commit, índice y manifiesto amd64. Promover la etiqueta final solo tras confirmar que no se pisa una versión existente y reutilizando el índice aprobado.
4. Fijar el mismo digest amd64 en API_IMAGE para Floci y en la referencia de imagen de EC2. Verificar /health, GET /, imageID y compatibilidad de esquema. Conservar el digest anterior y respaldar PostgreSQL antes de actualizar. El rollback restaura la referencia anterior y mantiene el volumen, previa verificación de compatibilidad con el esquema. La revisión de Watchtower y cualquier intervención en EC2 quedan fuera de esta fase.

## Cambios, reversión y estado final

Se modificaron workflow, .dockerignore y README. Se agregaron los registros y este informe y se actualizó SEGUIMIENTO.md. El Dockerfile, pom.xml y src permanecen iguales al commit de referencia. `git diff --check` pasó, se conservó todo el trabajo previo y el área preparada sigue vacía. Para revertir, deshacer únicamente estos tres cambios rastreados y conservar las evidencias. La etiqueta local de prueba puede retirarse independientemente, con autorización. No hubo publicación ni ejecución de Actions. El clúster conservó los mismos UID, API 2/2, PostgreSQL 1/1, dos endpoints y salud por réplica. [Verificación final](../cicd/fase-06-final-2026-12-04.txt)

La evidencia acredita las pruebas existentes, la construcción y operación aislada, y el diseño verificable de CI y publicación. Quedan pendientes la ejecución real en GitHub Actions, la publicación y el digest de entrega, la corrección coordinada de SQL, la preparación de EC2 y el consumo entre equipos.

## Resumen para ChatGPT

Fase 6 ejecutada en Ubuntu WSL2 sobre 2476dec. Maven 3.9.16 y Java 21 ejecutaron 19 pruebas, todas correctas. El workflow separa PR sin publicación de push a main con packages:write y registra el digest amd64. YAML y pasos Bash se validaron localmente, incluido el paso de resolución contra la imagen GHCR previa, solo en lectura. Se construyó avance3-ci-local en 135 s y la prueba aislada confirmó salud, JDBC, commit, OpenAPI y un 404 esperado. Los contenedores de prueba se limpiaron. La API del clúster y PostgreSQL conservaron su estado. Sin publicación, despliegue remoto ni cambios Java. Queda pendiente coordinación con Persona 1 y autorización de fase 7.
