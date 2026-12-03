# Benchmark local · Facturación y Liquidación (Equipo 7)

Fecha: 2026-12-03T02:58:05

## Equipo donde se midió

| Dato | Valor |
|---|---|
| Núcleos lógicos vistos por la JVM del benchmark | 12 |
| RAM total vista por la JVM del benchmark | 3.4 GiB |
| Sistema operativo | Linux 6.6.87.2-microsoft-standard-WSL2 (amd64) |
| Java del benchmark | 21.0.13.1 |

> Si el benchmark corre dentro de Docker, estos datos son los de la máquina virtual de Docker. Agrega a mano los del PC (procesador, núcleos, RAM, sistema operativo) y los recursos asignados a Docker Desktop.

## Parámetros

- API: `http://api:8080` → {"estado":"disponible","baseDatos":"ok","version":"1.1.0","tiempoActivoSeg":30}
- Periodo: `2026-11`
- Calentamiento: 3 ejecuciones por configuración (descartadas)
- Repeticiones: 10 rondas intercaladas
- Simulador de Eq 4 y Eq 6: {"plantas":80,"latenciaMs":40,"sinDatos":"","falla":"ninguno"}
- Plantas procesadas por ejecución (tareas): 80

## Resultados (milisegundos)

`duracionMs` lo mide la API (descubrimiento de plantas + tareas + combinación). `pared` es la petición HTTP completa (incluye el guardado en la base).

| Configuración | Workers | Mediana duracionMs | Mín | Máx | Desv. est. | Mediana pared | Speedup | Eficiencia |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| secuencial | 1 | 6863.0 | 6768 | 7805 | 312.5 | 6892.0 | 1.00 | 1.00 |
| paralelo-2 | 2 | 3447.5 | 3420 | 3957 | 169.9 | 3595.5 | 1.99 | 1.00 |
| paralelo-4 | 4 | 1776.5 | 1739 | 2398 | 252.4 | 1811.5 | 3.86 | 0.97 |
| paralelo-8 | 8 | 909.0 | 894 | 1025 | 38.5 | 948.0 | 7.55 | 0.94 |
| paralelo-16 | 16 | 529.5 | 518 | 701 | 55.6 | 573.0 | 12.96 | 0.81 |

## Verificación de resultados

- Totales consolidados distintos entre todas las ejecuciones: 1 → [294266560.00]
- Liquidaciones generadas por ejecución: [80]
- ¿Mismo resultado en secuencial y en paralelo?: **SÍ**
PC: AMD Ryzen 5 6600H (6 núcleos, 12 hilos), 8 GB de RAM, Windows 11 Home Single Language. Docker (WSL2): 12 CPU, 3,4 GiB.