# 08-2. Persistencia PostgreSQL en Kubernetes

2026-12-04T23:23:14-05:00. Ubuntu WSL2, rama avance-3-infraestructura, commit 2476dec.

## Objetivo y estado de partida

El stack de validación tenía PostgreSQL efímero. Se comprobó la existencia del volumen Docker nombrado de K3s, espacio y ausencia de PV/PVC de prueba. Se creó una ruta exclusiva con modo 700 y UID/GID del usuario postgres de la imagen.

## Prueba y hallazgos

Se añadió k8s/validacion/persistencia.yaml.in, adaptando la afinidad al hostname real. PV voltrix-fase8-postgres con clase vacía, Retain, RWO, claimRef exclusivo al namespace de prueba y PVC con volumeName explícito. Se verificó Bound. Se aplicó un parche estratégico a la DB temporal con Recreate y un montaje en /var/lib/postgresql/data. El cambio desde almacenamiento efímero inició una base nueva de prueba. La fila 801 de la prueba anterior no se migró. Luego se insertó la fila persistente **802|dato ficticio**.

Se eliminó únicamente el pod temporal de PostgreSQL con terminación normal. El UID pasó de d6002b1b-9f62-4397-a97e-38f9b795cb36 a f4ae7a25-266e-48db-ab00-acb9584ee41b. La misma fila volvió a leerse y la API recuperó health con baseDatos ok. Se exportó pg_dump custom a un temporal privado fuera del repo, se verificaron catálogo, lectura y SHA256, y se retiró el archivo ficticio. La evidencia registra el vínculo Bound y las sondas. [Montaje, reemplazo y respaldo](../kubernetes/fase-08-persistencia-2026-12-04.txt)

## Reversión y alcance

La evidencia demuestra persistencia ante reemplazo de pod en el mismo nodo. No se provocó por separado un reinicio del contenedor ni la pérdida de nodo o destrucción de Floci. Al retirar el PVC, Retain preserva el directorio. Solo se permite limpiar manualmente el directorio exacto de prueba después de confirmar el retoque y la identidad del PV. La aplicación en el namespace operativo quedó en el cierre de infraestructura (cierre-infra/persistencia.txt).
