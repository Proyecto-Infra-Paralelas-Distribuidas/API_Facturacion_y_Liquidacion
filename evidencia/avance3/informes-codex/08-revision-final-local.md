# Fase 8. Cierre técnico local de infraestructura

Registro del 2026-12-04T23:27:13-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, commit `2476dec`. Ubuntu WSL2, Docker Desktop y Floci EKS.

## Resultado y alcance

El entorno operativo voltrix-equipo7 conservó API 2/2, PostgreSQL 1/1, el UID original de la base, dos endpoints API, HTTP 200 y URLs externas vacías. Los experimentos Kubernetes se realizaron solo en voltrix-equipo7-validacion. Se retiraron el namespace, PV, directorio de prueba retenido y referencias de imagen creadas para el simulador. El PVC se liberó con Retain antes de eliminar exclusivamente ese almacenamiento de prueba. Se verificó el respaldo ficticio antes de eliminar los recursos. [Estado operativo y limpieza](../kubernetes/fase-08-limpieza-2026-12-04.txt)

| Subfase | Estado | Resultado |
|---|---|---|
| [8.0 Auditoría](08-0-auditoria-acumulativa.md) | Ejecutada | Línea base, Git, recursos, historial y pendientes revisados. |
| [8.1 Despliegue](08-1-validacion-despliegue.md) | Probada en namespace temporal | Primer arranque 108 s y segundo 57 s, salida 0. Dos réplicas listas, JDBC, Secret sin cambio de UID ni versión, fila 801 conservada. |
| [8.2 Persistencia](08-2-persistencia-kubernetes.md) | Probada en namespace temporal | PV/PVC Bound con Retain. UID PostgreSQL cambió tras reemplazo y se leyó la misma fila ficticia 802. Dump lógico validado. Pérdida del nodo y de Floci sin probar. |
| [8.3 IAM/RBAC](08-3-iam-rbac.md) | RBAC probado. IAM pendiente | Mínimo alcance de observación y subrecurso de escala. Token temporal autenticó una ServiceAccount que pudo listar pods y recibió Forbidden al leer Secrets. IAM de Floci sigue con enforcement desactivado. |
| [8.4 Simulador](08-4-simulador.md) | Prueba funcional ejecutada | Se superó ImagePullBackOff por DNS mediante precarga Java 21. Dos plantas, dos filas y 9.880.663 COP tanto secuencial como paralelo. HTTP 400 ante modo inválido. |
| [8.5 Reconciliación](08-5-reconciliacion-terraform.md) | Verificación local y simulaciones completadas | Estado Terraform, ARN del rol, EKS ACTIVE y nodo concordantes. Seis diagnósticos de fallo simulados. |
| [8.6 Secretos EC2](08-6-seguridad-ec2.md) | Implementación separada probada | .env 600, 48 dígitos hexadecimales, reutilización exacta y rechazo de generar sobre PGDATA no vacío. User data y Terraform no se modificaron. |
| [8.7 Evidencias](08-7-consolidacion-evidencias.md) | Revisadas | Inventario y revisión heurística de secretos. Faltan prueba-persistencia.txt y health-navegador.png. |
| [8.8 Documentación](08-8-documentacion.md) | Consolidada | Guías enlazadas y fuentes académicas originales revisadas. |
| [8.9 Git](08-9-preparacion-git.md) | Preparada | Archivos clasificados y propuesta de commits. No se consultó ni integró una rama de backend. |

## Requisitos académicos y estado

Fuentes originales leídas en Downloads: Caso de Estudio Voltrix Contexto y Complemento, Necesidades del Servicio y Resumen del Proyecto, especialmente las secciones 5–13 del resumen. La tabla distingue evidencias previas, pruebas nuevas y requisitos que requieren el entorno real.

| Requisito | Responsable | Implementación | Evidencia | Estado | Pendiente | Bloqueo |
|---|---|---|---|---|---|---|
| Descomposición de tareas y comparación empírica reproducible | Persona 1 | Motor secuencial y paralelo por planta | 19 pruebas Maven, benchmark histórico y prueba funcional fase 8 | Parcial | Benchmark definitivo reproducible, entorno y técnica documentados | Backend/digest final |
| Contrato y arquitectura de Facturación | Persona 1 y equipo | Endpoints de generación y consulta, dependencias de Reportes y Mantenimiento | OpenAPI y respuestas en pruebas locales | Verificado en referencia | Revisar contrato final | Integración de ramas |
| Consumo real de ambos proveedores | Persona 1 y responsables 4 y 6 | URLs en configuración y correlación por IDs | Simulador fase 8 y plan de evidencia | Pendiente | Prueba funcional real de baja carga con logs de proveedor o captura y directorio compartido | URLs finales, autorización y EC2 |
| Contenerización y red Compose | Persona 2 | Dockerfile, Compose, límites de 400/256 MiB y PostgreSQL sin publicación | Ejecución local, Maven, build y smoke | Verificado localmente | Validar artefacto definitivo en EC2 | Acceso |
| Kubernetes en Floci | Persona 2 | Deployment 2 réplicas, ClusterIP, ConfigMap y Secret | Fases 2, 3 y 8. Distribución 11/9, recuperación 28,5 s y escala 2→3→2 verificadas previamente | Verificado localmente | Aplicar nueva versión autorizada | Coordinación de digest |
| IaC reproducible para Floci y recursos asociados | Persona 2 | Terraform AWS/Null y verificador de estado | Plan de fase 5, despliegue y diagnóstico real fase 8 | Verificado con límites | Ensayar pérdida del clúster aislado y endurecer IAM | Entorno aislado adicional y aprobación |
| Mínimo privilegio | Persona 2 | Roles Kubernetes separados para observación y escala | Impersonación y token real de prueba | Parcial | Validar enforcement IAM y mapeo sin system:masters | No reiniciar Floci ni modificar administrador |
| EC2 real con Compose, memoria y swap | Persona 2 y responsable AWS | IaC, runbook, validación estática, respaldo/rollback | Fases 5 y 7, pruebas locales | Bloqueado | Evidencia real de red, CPU/RAM, swap, puertos y estado | Acceso y diagnóstico del compañero |
| Salud y manejo de sobrecarga en EC2 | Personas 1 y 2 | /health, control de concurrencia y plan de prueba | HTTP 200 en local, pruebas de errores de clientes | Parcial | Medir 429/503 de la API a baja carga acordada y memoria durante la prueba | EC2 y autorización de proveedores |
| Evidencia y entrega reproducible | Equipo | Informes, scripts, índice y metadatos | Evidencias de fases 0–8 | Parcial | Capturas manuales faltantes y pruebas reales | Acceso y registros originales |
| Comunicación y sustentación individual | Equipo | Guías, matriz y resumen replicable | Este cierre y originales del curso | Preparada | Sustentación de cada integrante | Entrega académica |
| PV/PVC persistente en Kubernetes | Persona 2 | PV local Retain y PVC preasignado | Fase 8 en namespace desechable | Mejora verificada ante reemplazo | Aplicación operativa y restauración externa | Requiere autorización |
| Simulador para pruebas locales | Equipo | Reportes y Mantenimiento sintéticos | Fase 8 | Mejora funcional verificada | Mantener evidencia separada de consumo real | Sin bloqueo local |

S3 se contempla en el resumen académico cuando aplique. El servicio actual usa PostgreSQL; no se identificó una necesidad de almacenamiento S3 para su flujo.

## Matriz de pendientes

| Responsable | Pendiente | Acción y condición |
|---|---|---|
| Persona 1 | Carrera de inicialización en base vacía y benchmark | Diseñar inicializador único o migraciones; validar un arranque concurrente aislado y obtener benchmark reproducible. El arranque de una réplica primero es una mitigación operativa. |
| Persona 1 y Persona 2 | Integración Git e imagen | Revisar ramas sin fusionar aún, acordar versión, ejecutar Actions con autorización y fijar mismo digest amd64 para EC2 y Floci. |
| Compañero AWS | Acceso y diagnóstico | Confirmar autorización, puerto, usuario, huella, CIDR, origen de instancia, disco, swap y costos. Luego aplicar runbook sin recrear la instancia de oficio. |
| Equipos 4 y 6 | Servicios finales | Confirmar URLs y límites, probar consumo de baja carga y correlacionar registros. |
| Persona 2 | IAM, persistencia y resolución DNS | Acordar prueba aislada de IAM con enforcement, política de respaldo y recuperación del volumen. El fallo DNS del CDN de Docker Hub reapareció; la precarga fue una mitigación. |
| Equipo | Evidencias de entrega | Verificar capturas originales o generar nuevas pruebas claramente fechadas. No confundir los registros actuales con capturas históricas faltantes. |

## Archivos, validaciones y estado de Git

Se ampliaron el script de despliegue y las guías README de raíz, Kubernetes y EC2. Se crearon los manifiestos temporales de RBAC/PV/PVC, verificador Floci, preparador de secretos no conectado a Terraform, auditoría e índice de evidencias, diez subinformes, este cierre y la actualización de seguimiento. Pasaron Bash, parsing de YAML, git diff --check y comprobaciones de secretos heurísticas. No hubo staged, commit, push, merge ni rebase. Terraform, lógica Java, workflow y recursos operativos se conservaron. [Inventario Git](../fase-08-git-2026-12-04.txt) · [Índice de evidencias](../INDICE.md)

## Resumen para ChatGPT

Fase 8 cerrada localmente con creación y limpieza de un namespace temporal. El script desplegó desde cero en 108 s y se repitió en 57 s preservando Secret y datos. PV/PVC Bound con Retain conservó una fila ficticia al reemplazar PostgreSQL y se verificó el dump. Una ServiceAccount temporal autenticó y probó permisos limitados. El simulador produjo dos filas equivalentes en modos secuencial/paralelo por 9.880.663 COP, sin probar proveedores reales. Se verificó reconciliación Floci, seis fallos simulados y una solución EC2 que genera/reutiliza .env 600 sin tocar Terraform. El namespace operativo conservó API 2/2, DB 1/1 y los UID existentes. Sin AWS real, conexión SSH, GHCR nuevo ni integración Git. Próximo paso propuesto: acordar con Persona 1 la prueba concurrente y el artefacto definitivo, y esperar autorización del compañero para diagnóstico EC2.
