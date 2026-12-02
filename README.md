# Facturación y Liquidación — Equipo 7 (Avance 2)

API en Java 21, Spring Boot 3 y PostgreSQL que cumple el contrato `openapi.yaml` (v1.1.0).

**Qué hace en el Avance 2:** `POST /liquidaciones/generar` consulta a **Reportes de Generación (Eq 4)** la energía entregada por planta y a **Mantenimiento Predictivo (Eq 6)** el costo de las órdenes completadas, calcula `total = energía × tarifa − costo` por planta, combina los resultados en el total consolidado y los guarda. Tiene un modo **secuencial** (línea base) y un modo **paralelo** (descomposición de tareas: una tarea por planta en un pool fijo de hilos).

> **Estado de la verificación:** el cálculo, los clientes HTTP, el simulador y el benchmark se compilaron y probaron (19 pruebas). La parte de Spring (controlador, repositorio y configuración) se revisó compilándola contra versiones mínimas de las clases de Spring, porque el entorno donde se escribió no tenía acceso a Maven Central. Ejecuta `mvn verify` una vez antes de construir la imagen.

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

Las URL vigentes están en la hoja **Coordinacion_Voltrix**. En la hoja, la URL de Eq 4 dice `:808`, pero su `/health` está en `:8080`. La de Eq 6 muestra `54.196.217.78`, pero el enlace apunta a `3.90.78.199`: hay que confirmar con el Equipo 6.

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
- `PeriodoTest`: rangos de fechas, incluidos diciembre y febrero bisiesto.

## 3. Benchmark local (evidencia de paralelismo)

El curso exige medir en local, no en EC2. El simulador da datos deterministas y una latencia fija, así que el docente puede reproducir la medición.

```bash
docker compose -f docker-compose.yml -f docker-compose.bench.yml up --build -d
docker compose -f docker-compose.yml -f docker-compose.bench.yml run --rm benchmark
```

Se puede cambiar con variables: `SIM_PLANTAS` (80), `SIM_LATENCIA_MS` (40), `BENCH_WORKERS` (`2,4,8,16`), `BENCH_REPETICIONES` (10), `BENCH_CALENTAMIENTO` (3). En PowerShell: `$env:SIM_PLANTAS=40` antes del comando.

El benchmark hace calentamiento, rondas intercaladas y reporta mediana, mínimo, máximo, desviación, **speedup** y **eficiencia**, y verifica que el total consolidado sea idéntico. Deja `mediciones.csv` y `resumen.md` en `benchmark/resultados/<fecha>/`.

**Hay que declarar en el informe** el procesador, los núcleos, la RAM y el sistema operativo del PC, y los recursos asignados a Docker Desktop (Settings → Resources, o `docker info`).

También se puede ejecutar fuera de Docker con JDK 21: `java benchmark/Benchmark.java --url http://localhost:8080 --simulador http://localhost:9090`.

## 4. Despliegue automático (GitHub Actions + Watchtower)

Archivo: `.github/workflows/deploy.yml`.

- **Cada PR y push:** compila y ejecuta las pruebas (`mvn verify`). Si fallan, no se construye la imagen.
- **PR hacia `main`:** construye la imagen para comprobar que compila, pero no la publica.
- **PR fusionado a `main`:** construye la imagen y la publica en GHCR como `:1.1.0` y `:sha-<commit>`. Luego espera hasta 10 minutos a que EC2 responda con ese commit en `GET /` (campo `commit`).
- **EC2:** el contenedor `watchtower` (definido en `docker-compose.override.yml`, que crea el script de arranque) revisa GHCR cada 2 minutos y reinicia solo la API si la imagen cambió.
- **Floci/Kubernetes:** no se actualiza solo, porque corre en un computador local. Se actualiza a mano con `kubectl rollout restart deploy/liquidacion-api`.

Configuración única en GitHub:

1. Paquete `facturacion-liquidacion` → Package settings → Manage Actions access → agregar este repositorio con rol Write.
2. Repositorio → Settings → Secrets and variables → Actions → Variables → `EC2_URL` = `http://<IP de EC2>:8080`.

**Al cambiar de versión** (de 1.0.0 a 1.1.0): Watchtower vigila la etiqueta que está en el `.env` de EC2, y las URL de Eq 4 y Eq 6 tampoco las pone Watchtower. Por eso, la primera vez hay que ejecutar `infra/ec2/actualizar.sh` en la instancia (sección 5). Después, cada fusión a `main` se despliega sola. La versión se cambia en tres lugares: `VERSION` en `deploy.yml`, `app.version` en `application.properties` y `IMAGEN` en el `.env` de EC2.

Para volver a una versión anterior: en el `.env` de EC2 usa `IMAGEN=...:sha-<commit anterior>` y ejecuta `sudo docker compose up -d`.

## 5. EC2 (Componente B)

### Actualizar la instancia que ya existe (una sola vez al pasar a 1.1.0, sin cambiar la IP)

Lo hace quien tiene acceso SSH (el dueño de la instancia), **después** de que el workflow publique la imagen 1.1.0:

```bash
ssh -i <llave>.pem ec2-user@13.58.94.36
curl -fsSL https://raw.githubusercontent.com/proyecto-infra-paralelas-distribuidas/API_Facturacion_y_Liquidacion/main/infra/ec2/actualizar.sh -o actualizar.sh
sudo bash actualizar.sh
```

`actualizar.sh` respalda el `.env`, pone la imagen 1.1.0 y las URL de Eq 4 y Eq 6, comprueba que esas URL respondan desde la instancia, reinicia la API (la base y sus datos se conservan; Watchtower sigue activo, ahora sobre la etiqueta 1.1.0) y espera a `/health`. Acepta otros valores: `sudo bash actualizar.sh <imagen> <url_reportes> <url_mantenimiento>`.

### Prueba de consumo y evidencia

```bash
curl -fsSL https://raw.githubusercontent.com/proyecto-infra-paralelas-distribuidas/API_Facturacion_y_Liquidacion/main/infra/ec2/evidencia.sh -o evidencia.sh
sudo bash evidencia.sh 2026-11 2
```

Hace una generación de baja carga (2 workers) y guarda en `/opt/liquidacion/evidencia-<fecha>.txt`: la respuesta, `free -m` y `docker stats` antes, durante y después, y nuestras líneas de log `llamada_dependencia`, cada una con el `X-Request-Id` que devolvió el proveedor. Esas líneas se cruzan con los logs de Eq 4 y Eq 6 (que muestran `equipo-7`).

### Crear una instancia nueva con Terraform

```bash
cd infra/ec2
cp terraform.tfvars.example terraform.tfvars   # completa los valores (incluye url_reportes y url_mantenimiento)
terraform init && terraform apply
```

Crea el Security Group (8080 abierto; SSH solo desde `ssh_cidr`) y una instancia Amazon Linux 2023 con 1 GiB de swap, Docker y `docker-compose` con la API (`mem_limit` 400m) y PostgreSQL (`mem_limit` 256m, sin puertos expuestos), ambos con `restart: unless-stopped`. Una instancia nueva tiene **otra IP**: hay que actualizar la hoja el mismo día. Comprueba en tu cuenta que el tipo de instancia sea elegible para el plan gratuito.

## 6. Clúster en Floci EKS (2 réplicas)

Requisitos: Docker con permisos de root y acceso al socket, Terraform, AWS CLI y kubectl. Floci guarda el estado en memoria: si se reinicia, hay que volver a crear el clúster.

```bash
docker run -d --name floci -p 4566:4566 -v /var/run/docker.sock:/var/run/docker.sock floci/floci:latest
cd infra/floci-eks && terraform init && terraform apply && cd ../..
aws --endpoint-url http://localhost:4566 eks update-kubeconfig --name equipo7-liquidacion
kubectl apply -f k8s/configmap.yaml -f k8s/secret.yaml -f k8s/db.yaml -f k8s/api.yaml
```

Para `kubectl` se necesita una llave IAM propia de Floci (con `test/test` Floci la rechaza; ver el documento del Avance 1).

Demostración:

```bash
kubectl get deploy,pods,svc -o wide                     # liquidacion-api con 2/2 réplicas
kubectl get configmap liquidacion-config -o yaml        # URL de Eq 4 y Eq 6 por configuración
kubectl port-forward svc/liquidacion-api 8081:8080
curl -X POST -H "Content-Type: application/json" -d '{"periodo":"2026-11"}' "http://localhost:8081/liquidaciones/generar?modo=paralelo&workers=4"
kubectl logs -l app=liquidacion-api --prefix | grep -E "generacion|llamada_dependencia"
kubectl scale deploy/liquidacion-api --replicas=3 && kubectl rollout status deploy/liquidacion-api
kubectl delete pod <uno-de-la-api> && kubectl get pods -w   # Kubernetes lo recrea
```

Si los pods no tienen salida a internet para llegar a los EC2 de Eq 4 y Eq 6, usa el simulador dentro del clúster (`k8s/simulador.yaml`; las instrucciones están en el archivo).

## Logs (evidencia operativa)

Cada línea es JSON:

| Evento | Dónde | Qué muestra |
|---|---|---|
| `peticion` | cada petición recibida | `requestId`, ruta, estado, `equipoConsumidor`, `duracionMs` |
| `llamada_dependencia` | cada llamada a Eq 4 / Eq 6 | proveedor, ruta y consulta, estado, **`requestIdProveedor`**, intento, `duracionMs` y **`hilo`** (en paralelo se ven varios hilos `liq-pN-wM`) |
| `generacion` | cada generación | modo, workers, plantas, generados, advertencias, total y `duracionMs` |
