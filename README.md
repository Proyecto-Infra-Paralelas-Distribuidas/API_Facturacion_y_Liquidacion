# Facturación y Liquidación — Equipo 7 (Avance 3)

## Estado de la entrega local

| Tema | Dónde verificarlo |
|---|---|
| Arquitectura y configuración | API Spring Boot → PostgreSQL por la red de Compose o por Service de Kubernetes. Reportes y Mantenimiento se configuran como dependencias HTTP externas. El perfil aislado mantiene sus URLs vacías. |
| Kubernetes y Floci | [Guía, despliegue y validación temporal](k8s/README.md). |
| Terraform e IAM/RBAC | [Revisión IaC e IAM](evidencia/avance3/informes-tecnicos/05-revision-terraform.md). Diagnóstico reproducible con `bash scripts/verificar-floci.sh` sobre el emulador existente. |
| Respaldo, recuperación y EC2 | [Runbook EC2](infra/ec2/README.md). Integración real completada en la instancia existente. [Evidencia EC2](evidencia/avance3/ec2/integracion-real-resumen.md). |
| CI y pruebas | `mvn verify` con 23 pruebas ([resultado](evidencia/avance3/backend/pruebas-maven.txt)), build y smoke test local en [fase 6](evidencia/avance3/informes-tecnicos/06-revision-cicd.md). Publicación en GHCR por digest: [evidencia](evidencia/avance3/kubernetes/publicacion-despliegue-ghcr.md). |
| Persistencia, seguridad y evidencias | [Cierre local y matriz académica](evidencia/avance3/informes-tecnicos/08-revision-final-local.md) · [Índice](evidencia/avance3/INDICE.md). |


API en Java 21, Spring Boot 3 y PostgreSQL que cumple el contrato `openapi.yaml` (v1.1.0).

**Qué hace:** `POST /liquidaciones/generar` consulta a **Reportes de Generación (Eq 4)** la energía entregada por planta y a **Mantenimiento Predictivo (Eq 6)** el costo de las órdenes completadas, calcula `total = energía × tarifa − costo` por planta, combina los resultados en el total consolidado y los guarda. Tiene un modo **secuencial** (línea base) y un modo **paralelo** (descomposición de tareas: una tarea por planta en un pool fijo de hilos).

La aplicación es **1.2.1** y el contrato OpenAPI conserva intencionalmente la versión **1.1.0**; Floci y EC2 ejecutan la imagen **1.2.0**. `mvn verify` aprueba **23 pruebas**, sin fallos ni omisiones ([resultado](evidencia/avance3/backend/pruebas-maven.txt)). Flyway ejecuta migraciones versionadas. `MigracionConfig` mantiene un bloqueo de sesión de PostgreSQL alrededor de `migrate()` para coordinar la creación del historial, la línea base y las migraciones durante el arranque concurrente. [Evidencia Maven](evidencia/avance3/cicd/integracion-final-maven.txt)

## Cómo funciona la técnica de paralelismo

```
POST /liquidaciones/generar?modo=paralelo&workers=4   {"periodo":"2026-11"}
        │
        ├─ 1. Plantas a liquidar: plantaIds, o las que tienen agregados en Reportes (1 llamada)
        │
        ├─ 2. Una TAREA INDEPENDIENTE por planta  ──►  pool fijo de N hilos
        │        tarea(PL-001): GET Eq 4 energía → GET Eq 6 costo → total = e × tarifa − costo
        │        tarea(PL-002): ...
        │        (ninguna tarea comparte datos con otra: no hay locks)
        │
        ├─ 3. Combinación en el hilo de la petición, en orden de planta, sumando con BigDecimal
        │
        └─ 4. Guardado en una sola transacción (fuera de duracionMs)
```

- `modo=secuencial` ejecuta **el mismo método** de la tarea, una planta tras otra, en el hilo de la petición.
- El trabajo de cada tarea es sobre todo **espera de red** (dos llamadas HTTP). Por eso el beneficio viene de solapar esas esperas, y el speedup puede superar el número de núcleos. Lo limitan la parte secuencial (descubrimiento de plantas y combinación, por la ley de Amdahl) y la capacidad de los servicios de Eq 4 y Eq 6.
- El total consolidado es **idéntico** en los dos modos (lo verifican las pruebas y el benchmark).
- Código: `service/MotorLiquidacion.java` (tareas y pool), `client/ClienteReportes.java` y `client/ClienteMantenimiento.java`.

## Estructura del código

Paquete base `co.edu.univalle.voltrix.liquidacion`:

| Paquete | Contenido |
|---|---|
| `controller` | `LiquidacionController` (liquidaciones) y `OperacionController` (`/`, `/docs`, `/health`, `/openapi.yaml`) |
| `service` | `MotorLiquidacion` (secuencial y paralelo) y las interfaces `FuenteEnergia` y `FuenteCostos` |
| `client` | Clientes HTTP de Eq 4 (`ClienteReportes`) y Eq 6 (`ClienteMantenimiento`), sobre `ClienteHttp` |
| `repository` | `LiquidacionRepository` (PostgreSQL con `JdbcTemplate`) |
| `model` | Registros de datos del contrato (`Liquidacion`, `ResultadoLiquidacion`, `Advertencia`, `Periodo`…) |
| `exception` | `ApiException`, `DependenciaException` y `ManejadorErrores` (traduce errores al esquema común) |
| `filter` | `TrazabilidadFilter` (`X-Request-Id` y log por petición) |
| `validation` | `Validaciones` (periodo, identificadores, rangos) |
| `config` | `DependenciasConfig` (URL de Eq 4 y Eq 6 por configuración) |

Fuera de `src/` están `simulador/Simulador.java` y `benchmark/Benchmark.java`. Son programas de un solo archivo que se ejecutan con `java Archivo.java` y no forman parte de la imagen.

## Endpoints

| Método | Ruta | Qué hace |
|---|---|---|
| POST | `/liquidaciones/generar?modo=secuencial\|paralelo&workers=N` | Calcula y guarda las liquidaciones del periodo; devuelve total, `metricas` y `advertencias` |
| GET | `/liquidaciones/{periodo}?plantaId&limit&offset` | Página de liquidaciones + total consolidado del periodo |
| GET | `/health` | `disponible` si la base de datos responde; 503 si no (no llama a otros equipos) |
| GET | `/openapi.yaml`, `/docs` | El contrato y su visor |

Errores con el esquema común. **502 `DEPENDENCIA_FALLIDA`** si Eq 4 o Eq 6 fallan (error, más de 5 s o 429 después de 2 reintentos con `Retry-After`); **429** con `Retry-After` si hay más de `MAX_CONCURRENT_JOBS` generaciones a la vez; **503** si cae la base de datos. Si una planta no tiene agregados en Reportes, no se liquida y aparece en `advertencias`.

## Variables de configuración

| Variable | Para qué | Por defecto |
|---|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Base de datos | local / `liquidacion` |
| `URL_REPORTES` | URL base de Reportes de Generación (Eq 4), sin `/` final | vacío (→ 502) |
| `URL_MANTENIMIENTO` | URL base de Mantenimiento Predictivo (Eq 6), sin `/` final | vacío (→ 502) |
| `TARIFA_POR_KWH` | Tarifa en COP por kWh | 450 |
| `WORKERS_POR_DEFECTO` | Hilos en modo paralelo si la petición no trae `workers` | 4 |
| `TIMEOUT_DEPENDENCIAS_MS` | Tiempo máximo de cada llamada a Eq 4 / Eq 6 | 5000 |
| `MAX_CONCURRENT_JOBS` | Generaciones simultáneas antes de responder 429 | 2 |

URLs base confirmadas: Reportes (Eq 4), `http://3.139.135.2:8080`, y Mantenimiento (Eq 6), `http://54.196.217.78:8080`. El ejemplo de entorno las documenta con el perfil aislado activo. Completar las variables del `.env` privado solo en una ventana de integración acordada.

Se reportó una integración real para el periodo `2026-11`: **3 plantas y 34 135 387 COP** tanto en modo secuencial como paralelo. La EC2 del equipo y Floci reprodujeron los mismos importes en ambos modos. Los Request IDs provienen de registros del consumidor. El log del servidor del Equipo 4 confirma esa prueba: sus 16 Request IDs coinciden uno a uno con los registrados por la API ([log del Equipo 4](evidencia/avance3/backend/logs-proveedor-eq4.txt)). El Equipo 6 no envió su log. [Integración](evidencia/avance3/backend/integracion-eq4-eq6.txt) · [EC2](evidencia/avance3/ec2/integracion-real-resumen.md) · [Floci](evidencia/avance3/integracion-floci/recuperacion-e-integracion.md)

## 1. Probar en local

> En Windows usa `curl.exe` (en PowerShell, `curl` es otro comando).

**Con el simulador de Eq 4 y Eq 6** (no depende de otros equipos):

```bash
cp .env.example .env          # cambia DB_PASSWORD
docker compose -f docker-compose.yml -f docker-compose.bench.yml up --build -d
curl http://localhost:8080/health
curl -X POST -H "Content-Type: application/json" -H "X-Equipo-Consumidor: equipo-7" \
     -d '{"periodo":"2026-11"}' "http://localhost:8080/liquidaciones/generar?modo=paralelo&workers=4"
curl "http://localhost:8080/liquidaciones/2026-11?limit=5"
docker compose logs api | grep llamada_dependencia | head
```

**Contra los EC2 reales de Eq 4 y Eq 6:** `docker compose up --build -d` (usa las URL de `.env`).

Pruebas de error: periodo `2026-13` → 400; `GET /liquidaciones/2030-01` → 404; simulador con `--falla mantenimiento` → 502; `docker compose stop db` → 503.

## 2. Pruebas automáticas

```bash
mvn verify
```

- `MotorLiquidacionTest`: fórmula con los valores del contrato, mismo resultado en secuencial y paralelo con 2 a 64 workers, uso real de varios hilos y menor tiempo, plantas sin datos y propagación del 502.
- `ClientesHttpTest`: los clientes contra un servidor HTTP local con el JSON de los contratos de Eq 4 y Eq 6 (parámetros, cabecera `X-Equipo-Consumidor`, paginación, granularidad `dia` de respaldo, reintento de 429, 503 → 502).
- `InicializacionEsquemaConcurrenteTest`: tres escenarios con PostgreSQL 16 mediante Testcontainers (base vacía, reinicio y base legada).
- `PeriodoTest`: rangos de fechas, incluidos diciembre y febrero bisiesto.

## 3. Benchmark local (evidencia de paralelismo)

El benchmark definitivo procesó **80 plantas** en **65 ejecuciones** equivalentes (15 de calentamiento y 50 medidas). El speedup de mediana fue **1,98× / 3,90× / 7,56× / 13,08×** con 2/4/8/16 workers. [Resumen](benchmark/resultados/20261208-203614/resumen.md) · [Mediciones](benchmark/resultados/20261208-203614/mediciones.csv) · [Pruebas de API](evidencia/avance3/backend/pruebas-api.txt)

El curso exige medir en local, no en EC2. El simulador da datos deterministas y una latencia fija, así que el docente puede reproducir la medición.

```bash
docker compose -f docker-compose.yml -f docker-compose.bench.yml up --build -d
docker compose -f docker-compose.yml -f docker-compose.bench.yml run --rm benchmark
```

Se puede cambiar con variables: `SIM_PLANTAS` (80), `SIM_LATENCIA_MS` (40), `BENCH_WORKERS` (`2,4,8,16`), `BENCH_REPETICIONES` (10), `BENCH_CALENTAMIENTO` (3). En PowerShell: `$env:SIM_PLANTAS=40` antes del comando.

El benchmark hace calentamiento, rondas intercaladas y reporta mediana, mínimo, máximo, desviación, **speedup** y **eficiencia**, y verifica que el total consolidado sea idéntico. Deja `mediciones.csv` y `resumen.md` en `benchmark/resultados/<fecha>/`.

**Hay que declarar en el informe** el procesador, los núcleos, la RAM y el sistema operativo del PC, y los recursos asignados a Docker Desktop (Settings → Resources, o `docker info`).

También se puede ejecutar fuera de Docker con JDK 21: `java benchmark/Benchmark.java --url http://localhost:8080 --simulador http://localhost:9090`.

## 4. Integración continua y publicación en GHCR

El workflow [CI y publicación en GHCR](.github/workflows/deploy.yml) ejecuta `mvn -B verify` con Java 21 para PR y pushes a `main`. Los PR construyen la imagen linux/amd64 sin iniciar sesión en GHCR. Solo un push a `main` del repositorio del equipo puede publicar, una vez aprobadas las pruebas. El paquete debe conceder permiso de publicación al repositorio mediante GITHUB_TOKEN.

La publicación genera `:sha-<commit completo>` y `:<versión Maven>-git-<commit completo>` para candidatos. Conserva el commit en GIT_SHA y en los metadatos OCI. El resumen del job registra el digest publicado y el manifiesto linux/amd64. La etiqueta de versión definitiva requiere promoción explícita del mismo digest aprobado. Comprobar antes si existe y evitar reemplazarla. Usar en los dos destinos `ghcr.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion@sha256:<digest amd64>`.

El workflow no contacta EC2 ni Floci. Watchtower es una configuración histórica de EC2 que sigue la referencia de su .env. Publicar un candidato no actualiza su etiqueta histórica `1.1.0`. El acceso y la actualización de EC2 requieren autorización. En Floci se puede seleccionar el digest mediante `API_IMAGE` según [la guía Kubernetes](k8s/README.md). Registrar el digest anterior y restaurarlo si falla salud o trazabilidad, conservando el volumen de PostgreSQL. Si el cambio afecta al esquema, verificar antes que el rollback de binario sea compatible.

## 5. EC2 (Componente B)

Consultar el [runbook de actualización de EC2](infra/ec2/README.md) para el acceso autorizado, diagnóstico, respaldo, actualización por digest y reversión de la instancia existente. El módulo Terraform de EC2 pasó validación local. La instancia usada para la entrega se aprovisionó manualmente. La validación de Terraform no implica que el módulo gestione esa instancia. [Evidencia de validación](evidencia/avance3/terraform/fase-05-ec2-validacion-2026-12-04.txt)

## 6. Clúster en Floci EKS (2 réplicas)

La integración local quedó validada en `equipo7-liquidacion-recon`, con el contexto `equipo7-floci-recon` y un nodo amd64. Para desplegar en Floci el mismo digest GHCR autorizado para EC2, seguir [la guía Kubernetes](k8s/README.md). El script conserva el selector del PostgreSQL persistente e inicia con perfil aislado. La integración real se ejecutó después de recuperar el nodo y habilitar explícitamente ambas dependencias. El observador Kubernetes pasó una prueba de mínimo privilegio por RBAC. Floci 2.6.0 mantiene una limitación de recuperación y autorización IAM. [Despliegue por digest](evidencia/avance3/kubernetes/publicacion-despliegue-ghcr.md) · [Persistencia](evidencia/avance3/cierre-infra/persistencia.txt) · [IAM y RBAC](evidencia/avance3/cierre-infra/iam-emulado.md)

La imagen desplegada en Floci es 1.2.0, compilada del commit `3a7cf1a01f15f361903d07e3f11a188b005d79ed`. El análisis posterior del benchmark y este cierre de infraestructura y evidencias no se desplegaron como otra imagen.

En Docker aislado se verificó HTTP 429 al superar dos trabajos concurrentes. Un HTTP 503 en una solicitud admitida provino de un conflicto de clave primaria al escribir simultáneamente el mismo periodo. Corregido en la versión 1.2.1: `LiquidacionRepository.guardar` toma un bloqueo transaccional de PostgreSQL por periodo, así que dos generaciones del mismo periodo se serializan, y el 503 queda solo para la base caída. Lo cubre `GuardadoConcurrenteTest`. Floci y EC2 siguen con 1.2.0 hasta un nuevo despliegue. [Diagnóstico y corrección](evidencia/avance3/cierre-infra/causa-503.md)

## Logs (evidencia operativa)

Cada línea es JSON:

| Evento | Dónde | Qué muestra |
|---|---|---|
| `peticion` | cada petición recibida | `requestId`, ruta, estado, `equipoConsumidor`, `duracionMs` |
| `llamada_dependencia` | cada llamada a Eq 4 / Eq 6 | proveedor, ruta y consulta, estado, **`requestIdProveedor`**, intento, `duracionMs` y **`hilo`** (en paralelo se ven varios hilos `liq-pN-wM`) |
| `generacion` | cada generación | modo, workers, plantas, generados, advertencias, total y `duracionMs` |
