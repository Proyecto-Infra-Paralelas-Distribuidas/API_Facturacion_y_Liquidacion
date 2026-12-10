# Índice de evidencias del avance 3

Este índice distingue los registros de la integración real desde el entorno local, los de nuestra EC2 y los de Floci. Los logs de consumo contienen Request IDs para correlación. El log del servidor del Equipo 4 confirma la prueba local; el Equipo 6 no envió el suyo.

## Validación final

- [Integración real desde nuestra EC2](ec2/integracion-real-resumen.md) · [Llamadas del consumidor](ec2/llamadas-consumidor-ec2.json)
- [Publicación y despliegue GHCR](kubernetes/publicacion-despliegue-ghcr.md)

- Cierre de infraestructura · [Persistencia PostgreSQL](cierre-infra/persistencia.txt) · [Diagnóstico IAM](cierre-infra/iam-emulado.md) · [Acceso RBAC](cierre-infra/acceso-rbac.txt) · [Sobrecarga aislada](cierre-infra/sobrecarga-aislada.txt) · [Causa del 503](cierre-infra/causa-503.md) · [Reproducción aislada](cierre-infra/sobrecarga-diagnostico.txt)

- [Recuperación e integración real desde Floci](integracion-floci/recuperacion-e-integracion.md) · [Resultados y Request IDs](integracion-floci/resultado.json)

- [Integración real desde Floci · bloqueo de arranque](integracion-floci/bloqueo-arranque.md)

- [Pruebas funcionales de API](backend/pruebas-api.txt) · [Integración local con Eq 4 y Eq 6](backend/integracion-eq4-eq6.txt) · [Log del Equipo 4](backend/logs-proveedor-eq4.txt) ([captura](backend/logs-proveedor-eq4.png)) · [Maven 23/23](backend/pruebas-maven.txt)
- [Benchmark definitivo](../../benchmark/resultados/20261208-203614/resumen.md) · [Mediciones](../../benchmark/resultados/20261208-203614/mediciones.csv)
- [Reconstrucción de Floci](terraform/integracion-final-reconstruccion.txt) · [Maven 22/22](cicd/integracion-final-maven.txt) · [Despliegue, salud, Flyway y memoria](kubernetes/integracion-final-floci.txt)


## cicd

- [fase-06-build-2026-12-04.txt](cicd/fase-06-build-2026-12-04.txt)
- [fase-06-final-2026-12-04.txt](cicd/fase-06-final-2026-12-04.txt)
- [fase-06-inicial-2026-12-04.txt](cicd/fase-06-inicial-2026-12-04.txt)
- [fase-06-maven-2026-12-04.txt](cicd/fase-06-maven-2026-12-04.txt)
- [fase-06-smoke-2026-12-04.txt](cicd/fase-06-smoke-2026-12-04.txt)
- [fase-06-surefire-casos-2026-12-04.txt](cicd/fase-06-surefire-casos-2026-12-04.txt)
- [fase-06-workflow-2026-12-04.txt](cicd/fase-06-workflow-2026-12-04.txt)

## docker-local

- [contenedores.txt](docker-local/contenedores.txt)
- [entorno.txt](docker-local/entorno.txt)
- [health.txt](docker-local/health.txt)
- [imagen.txt](docker-local/imagen.txt)
- [logs-api.txt](docker-local/logs-api.txt)
- [logs-db.txt](docker-local/logs-db.txt)
- [memoria.txt](docker-local/memoria.txt)
- [red.txt](docker-local/red.txt)
- [volumen.txt](docker-local/volumen.txt)

## ec2

- [fase-07-local-cluster-final-2026-12-04.txt](ec2/fase-07-local-cluster-final-2026-12-04.txt)
- [fase-07-local-inicial-2026-12-04.txt](ec2/fase-07-local-inicial-2026-12-04.txt)
- [fase-07-local-prueba-final-2026-12-04.txt](ec2/fase-07-local-prueba-final-2026-12-04.txt)
- [fase-07-local-respaldo-2026-12-04.txt](ec2/fase-07-local-respaldo-2026-12-04.txt)
- [fase-07-local-restauracion-2026-12-04.txt](ec2/fase-07-local-restauracion-2026-12-04.txt)
- [fase-07-local-validaciones-2026-12-04.txt](ec2/fase-07-local-validaciones-2026-12-04.txt)
- [fase-07-local-validaciones-final-2026-12-04.txt](ec2/fase-07-local-validaciones-final-2026-12-04.txt)
- [fase-08-local-secretos-2026-12-04.txt](ec2/fase-08-local-secretos-2026-12-04.txt)

## Índices y auditorías

- [fase-08-auditoria-evidencias.txt](fase-08-auditoria-evidencias.txt)
- [fase-08-git-2026-12-04.txt](fase-08-git-2026-12-04.txt)
- [fase-08-auditoria-evidencias-final.txt](fase-08-auditoria-evidencias-final.txt)

## floci-eks

- [cluster.txt](floci-eks/cluster.txt)
- [entorno-floci.txt](floci-eks/entorno-floci.txt)
- [fase-00-entorno-2026-12-04.txt](floci-eks/fase-00-entorno-2026-12-04.txt)
- [identidad-iam.txt](floci-eks/identidad-iam.txt)
- [logs-floci.txt](floci-eks/logs-floci.txt)
- [recursos.txt](floci-eks/recursos.txt)

## informes-tecnicos

- [00-auditoria-inicial.md](informes-tecnicos/00-auditoria-inicial.md)
- [01-diagnostico-postgresql.md](informes-tecnicos/01-diagnostico-postgresql.md)
- [02-despliegue-api.md](informes-tecnicos/02-despliegue-api.md)
- [03-nota-inicializacion-esquema.md](informes-tecnicos/03-nota-inicializacion-esquema.md)
- [03-pruebas-orquestacion.md](informes-tecnicos/03-pruebas-orquestacion.md)
- [04-diseno-persistencia.md](informes-tecnicos/04-diseno-persistencia.md)
- [04-reproducibilidad-kubernetes.md](informes-tecnicos/04-reproducibilidad-kubernetes.md)
- [05-revision-terraform.md](informes-tecnicos/05-revision-terraform.md)
- [06-revision-cicd.md](informes-tecnicos/06-revision-cicd.md)
- [07-preparacion-ec2.md](informes-tecnicos/07-preparacion-ec2.md)
- [08-0-auditoria-acumulativa.md](informes-tecnicos/08-0-auditoria-acumulativa.md)
- [08-1-validacion-despliegue.md](informes-tecnicos/08-1-validacion-despliegue.md)
- [08-2-persistencia-kubernetes.md](informes-tecnicos/08-2-persistencia-kubernetes.md)
- [08-3-iam-rbac.md](informes-tecnicos/08-3-iam-rbac.md)
- [08-4-simulador.md](informes-tecnicos/08-4-simulador.md)
- [08-5-reconciliacion-terraform.md](informes-tecnicos/08-5-reconciliacion-terraform.md)
- [08-6-seguridad-ec2.md](informes-tecnicos/08-6-seguridad-ec2.md)
- [08-7-consolidacion-evidencias.md](informes-tecnicos/08-7-consolidacion-evidencias.md)
- [08-8-documentacion.md](informes-tecnicos/08-8-documentacion.md)
- [08-9-preparacion-git.md](informes-tecnicos/08-9-preparacion-git.md)
- [08-revision-final-local.md](informes-tecnicos/08-revision-final-local.md)
- [SEGUIMIENTO.md](informes-tecnicos/SEGUIMIENTO.md)

## kubernetes

- [contexto.txt](kubernetes/contexto.txt)
- [despliegue-db.txt](kubernetes/despliegue-db.txt)
- [fase-01-autenticacion-2026-12-04.txt](kubernetes/fase-01-autenticacion-2026-12-04.txt)
- [fase-01-postgresql-2026-12-04.txt](kubernetes/fase-01-postgresql-2026-12-04.txt)
- [fase-01-validacion-final-2026-12-04.txt](kubernetes/fase-01-validacion-final-2026-12-04.txt)
- [fase-02-imagen-2026-12-04.txt](kubernetes/fase-02-imagen-2026-12-04.txt)
- [fase-02-incidente-arranque-2026-12-04.txt](kubernetes/fase-02-incidente-arranque-2026-12-04.txt)
- [fase-02-previo-2026-12-04.txt](kubernetes/fase-02-previo-2026-12-04.txt)
- [fase-02-procedencia-2026-12-04.txt](kubernetes/fase-02-procedencia-2026-12-04.txt)
- [fase-02-pruebas-2026-12-04.txt](kubernetes/fase-02-pruebas-2026-12-04.txt)
- [fase-02-rollout-2026-12-04.txt](kubernetes/fase-02-rollout-2026-12-04.txt)
- [fase-02-validacion-final-2026-12-04.txt](kubernetes/fase-02-validacion-final-2026-12-04.txt)
- [fase-03-distribucion-2026-12-04.txt](kubernetes/fase-03-distribucion-2026-12-04.txt)
- [fase-03-escalamiento-2026-12-04.txt](kubernetes/fase-03-escalamiento-2026-12-04.txt)
- [fase-03-previo-2026-12-04.txt](kubernetes/fase-03-previo-2026-12-04.txt)
- [fase-03-recuperacion-2026-12-04.txt](kubernetes/fase-03-recuperacion-2026-12-04.txt)
- [fase-03-recuperacion-http-2026-12-04.txt](kubernetes/fase-03-recuperacion-http-2026-12-04.txt)
- [fase-03-resumen-http-2026-12-04.txt](kubernetes/fase-03-resumen-http-2026-12-04.txt)
- [fase-04-final-2026-12-04.txt](kubernetes/fase-04-final-2026-12-04.txt)
- [fase-04-previo-2026-12-04.txt](kubernetes/fase-04-previo-2026-12-04.txt)
- [fase-04-secrets-aislado-2026-12-04.txt](kubernetes/fase-04-secrets-aislado-2026-12-04.txt)
- [fase-04-validacion-2026-12-04.txt](kubernetes/fase-04-validacion-2026-12-04.txt)
- [fase-08-auditoria-2026-12-04.txt](kubernetes/fase-08-auditoria-2026-12-04.txt)
- [fase-08-despliegue-2026-12-04.txt](kubernetes/fase-08-despliegue-2026-12-04.txt)
- [fase-08-limpieza-2026-12-04.txt](kubernetes/fase-08-limpieza-2026-12-04.txt)
- [fase-08-persistencia-2026-12-04.txt](kubernetes/fase-08-persistencia-2026-12-04.txt)
- [fase-08-rbac-2026-12-04.txt](kubernetes/fase-08-rbac-2026-12-04.txt)
- [fase-08-simulador-2026-12-04.txt](kubernetes/fase-08-simulador-2026-12-04.txt)
- [fase-08-simulador-arranque-2026-12-04.txt](kubernetes/fase-08-simulador-arranque-2026-12-04.txt)
- [fase-08-simulador-imagen-2026-12-04.txt](kubernetes/fase-08-simulador-imagen-2026-12-04.txt)
- [logs-db.txt](kubernetes/logs-db.txt)
- [namespaces.txt](kubernetes/namespaces.txt)
- [nodos.txt](kubernetes/nodos.txt)
- [pods-sistema.txt](kubernetes/pods-sistema.txt)
- [recursos-antes-despliegue.txt](kubernetes/recursos-antes-despliegue.txt)
- [versiones.txt](kubernetes/versiones.txt)

## terraform

- [fase-05-acceso-2026-12-04.txt](terraform/fase-05-acceso-2026-12-04.txt)
- [fase-05-ec2-seguridad-2026-12-04.txt](terraform/fase-05-ec2-seguridad-2026-12-04.txt)
- [fase-05-ec2-validacion-2026-12-04.txt](terraform/fase-05-ec2-validacion-2026-12-04.txt)
- [fase-05-final-2026-12-04.txt](terraform/fase-05-final-2026-12-04.txt)
- [fase-05-floci-2026-12-04.txt](terraform/fase-05-floci-2026-12-04.txt)
- [fase-05-git-2026-12-04.txt](terraform/fase-05-git-2026-12-04.txt)
- [fase-05-iam-2026-12-04.txt](terraform/fase-05-iam-2026-12-04.txt)
- [fase-05-inicial-2026-12-04.txt](terraform/fase-05-inicial-2026-12-04.txt)
- [fase-05-plan-floci-2026-12-04.txt](terraform/fase-05-plan-floci-2026-12-04.txt)
- [fase-08-reconciliacion-2026-12-04.txt](terraform/fase-08-reconciliacion-2026-12-04.txt)
- [floci-apply.txt](terraform/floci-apply.txt)
- [floci-plan.txt](terraform/floci-plan.txt)
- [floci-providers.txt](terraform/floci-providers.txt)
- [floci-validate.txt](terraform/floci-validate.txt)

El informe personal de preparación SSH se conserva en el entorno local fuera de la propuesta de versionado.

## Preparación de entrega

- [Propuesta de commits](informes-tecnicos/08-10-preparacion-entrega-infraestructura.md)
- [Lista exacta de evidencias para versionar](08-10-lista-evidencias.txt)
