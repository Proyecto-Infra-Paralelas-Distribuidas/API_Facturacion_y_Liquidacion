# Seguimiento de infraestructura del avance 3

Registro del 2026-12-04T22:06:10-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, referencia `2476dec`.

| Fase | Estado | Evidencia o condición |
|---|---|---|
| 0. Entorno | Completada y verificada | [Informe](00-auditoria-inicial.md) |
| 1. PostgreSQL | Completada y verificada | [Informe](01-diagnostico-postgresql.md) |
| 2. API | Operativa y verificada | [Informe](02-despliegue-api.md). Dos réplicas listas y carrera de inicialización documentada. |
| 3. Orquestación | Completada y verificada | [Informe](03-pruebas-orquestacion.md). Distribución interna, reemplazo y escala 2→3→2. Simulador documentado y probado en la fase 8. |
| 4. Reproducibilidad | Preparación y dry-run verificados | [Informe](04-reproducibilidad-kubernetes.md). Aplicación en entorno nuevo y persistencia verificadas en la fase 8. |
| 5. Terraform e IAM | Auditoría y validaciones completadas | [Informe](05-revision-terraform.md). Floci verificado, EC2 validado estáticamente y mínimo privilegio pendiente. |
| 6. CI/CD | Validación local completada | [Informe](06-revision-cicd.md). 19 pruebas Maven, build y smoke aislado. Publicación y ejecución remota pendientes. |
| 7. Preparación EC2 | Preparación local completada | [Informe](07-preparacion-ec2.md). Respaldo/restauración y diagnóstico probados localmente. Acceso y pruebas reales pendientes. |
| 8. Revisión final | Cierre local completado con pendientes externos | [Informe](08-revision-final-local.md). Script, persistencia, RBAC y simulador demostrados en namespace temporal. |

PostgreSQL responde por Service con SCRAM y la contraseña efectiva sincronizada con el Secret. Se preservó el pod existente. Quedan abiertos el origen del fallo DNS temporal, la falta de almacenamiento persistente, la carrera de inicialización del esquema y la evaluación de IAM efectivo.

Los cambios de las fases 0 y 1 incluyen el Secret del namespace, el archivo privado fuera del repositorio y los informes y registros enlazados de las fases 0 y 1. Los cambios rastreados previos se conservaron. La fase 2 creó el Deployment y Service de la API y añadió su informe y evidencias. Persona 1 debe coordinar la estrategia de inicialización del esquema, el commit, la imagen final y los contratos de integración. El compañero responsable de AWS debe habilitar el acceso para verificar EC2. El consumo real necesita además las URLs de los equipos 4 y 6.

**Estado final.** Todas las fases quedaron cerradas. Los pendientes que registran los informes se resolvieron después: la carrera de inicialización del esquema con Flyway (versión 1.2.0, [prueba](../backend/carrera-esquema-reproduccion.txt)), la persistencia operativa con PV/PVC ([cierre](../cierre-infra/persistencia.txt)), la integración real desde EC2 y Floci ([EC2](../ec2/integracion-real-resumen.md), [Floci](../integracion-floci/recuperacion-e-integracion.md)) con el log del Equipo 4 ([log](../backend/logs-proveedor-eq4.txt)) y el 503 por escrituras concurrentes (versión 1.2.1, [corrección](../cierre-infra/causa-503.md)).

Última actualización en hora de Bogotá: 2026-12-04T22:13:50-05:00.

Actividad complementaria (2026-12-04T22:20:07-05:00). Preparación de acceso SSH a EC2 (registro personal local) completada en WSL2. Par Ed25519 y permisos verificados. Pendiente habilitación por el compañero responsable. Todavía no se ha establecido conexión con EC2. La preparación SSH fue independiente de las pruebas de fase 3.

Actualización del 2026-12-04T22:35:04-05:00. Fase 3 cerrada con API 2/2 y PostgreSQL 1/1. Se agregó la [nota de inicialización](03-nota-inicializacion-esquema.md).

Fase 4 consolidada mediante validaciones no destructivas. API 2/2 y PostgreSQL 1/1 conservaron sus pods.

Fase 5 cerrada. Plan emulado sin cambios, estado persistente idéntico y auditoría estática EC2 completada.

Fase 6 cerrada localmente. Se conservó el clúster y la referencia GHCR actual.

Fase 7 cerrada en preparación local. Runbook, respaldo/restauración con datos ficticios y recolector verificados. Sin conexión SSH a EC2.

Fase 8 terminada en entorno local. Quedan pendientes IAM efectivo, backend e imagen definitivos y diagnóstico e integración en EC2 real.

Fase 8.10. Propuesta de commits y acceso EC2 en [preparación de entrega](08-10-preparacion-entrega-infraestructura.md). El área de preparación permanece vacía.

Fase 8.11, preparación: normalización de espacios finales y finales de línea en 28 registros de consola para la validación de Git. Se conservaron los originales fuera del repositorio con permisos privados. La lista aprobada de rutas no cambió.
