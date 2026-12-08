# Benchmark local · Facturación y Liquidación (Equipo 7)

Fecha: 2026-12-08T20:36:14

## Equipo donde se midió

| Dato | Valor |
|---|---|
| Núcleos lógicos vistos por la JVM del benchmark | 12 |
| RAM total vista por la JVM del benchmark | 5.6 GiB |
| Sistema operativo | Linux 6.6.87.2-microsoft-standard-WSL2 (amd64) |
| Java del benchmark | 21.0.13.1 |

> Si el benchmark corre dentro de Docker, estos datos son los de la máquina virtual de Docker. Agrega a mano los del PC (procesador, núcleos, RAM, sistema operativo) y los recursos asignados a Docker Desktop.

## Parámetros

- API: `http://api:8080` → {"estado":"disponible","baseDatos":"ok","version":"1.2.0","tiempoActivoSeg":341}
- Periodo: `2026-11`
- Calentamiento: 3 ejecuciones por configuración (descartadas)
- Repeticiones: 10 rondas intercaladas
- Simulador de Eq 4 y Eq 6: {"plantas":80,"latenciaMs":40,"sinDatos":"","falla":"ninguno"}
- Plantas procesadas por ejecución (tareas): 80

## Resultados (milisegundos)

`duracionMs` lo mide la API (descubrimiento de plantas + tareas + combinación). `pared` es la petición HTTP completa (incluye el guardado en la base).

| Configuración | Workers | Mediana duracionMs | Mín | Máx | Desv. est. | Mediana pared | Speedup | Eficiencia |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| secuencial | 1 | 6744.5 | 6725 | 6932 | 63.6 | 6763.0 | 1.00 | 1.00 |
| paralelo-2 | 2 | 3404.5 | 3386 | 3462 | 23.3 | 3423.0 | 1.98 | 0.99 |
| paralelo-4 | 4 | 1731.5 | 1722 | 1770 | 14.8 | 1748.5 | 3.90 | 0.97 |
| paralelo-8 | 8 | 892.5 | 884 | 914 | 10.5 | 917.5 | 7.56 | 0.94 |
| paralelo-16 | 16 | 515.5 | 506 | 526 | 7.0 | 532.0 | 13.08 | 0.82 |

## Verificación de resultados

- Totales consolidados distintos entre todas las ejecuciones: 1 → [294266560.00]
- Liquidaciones generadas por ejecución: [80]
- ¿Mismo resultado en secuencial y en paralelo?: **SÍ**
