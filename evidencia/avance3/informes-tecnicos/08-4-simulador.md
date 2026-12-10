# 08-4. Prueba funcional con simulador

Registro del 2026-12-04T23:25:58-05:00, hora de Bogotá.

## Objetivo y estado inicial

Probar generación y consulta con dependencias sintéticas y PostgreSQL persistente en voltrix-equipo7-validacion. Se revisó Simulador.java y k8s/simulador.yaml. El código responde con datos deterministas y no consulta proveedores externos. Una réplica ClusterIP 9090 con 128 MiB solicitados y límite de 256 MiB. La API empezó con URLs externas vacías.

## Ejecución y resultados

Se creó el ConfigMap simulador-codigo, se aplicó el manifiesto únicamente al namespace temporal y se esperó el rollout. El primer intento agotó el tiempo de espera con ImagePullBackOff por fallo DNS para el CDN de Docker Hub. Se precargó en containerd una imagen JDK 21 de Maven disponible en Docker Desktop, con etiqueta exclusiva de fase 8 y arquitectura amd64. Se cambió únicamente el Deployment temporal del simulador. Una segunda espera confirmó 1/1 con 40 plantas simuladas y latencia de 40 ms.

Se apuntaron las dos URLs del ConfigMap temporal al DNS interno del simulador. Tras reiniciar las dos réplicas temporales, /health reportó baseDatos ok y OpenAPI 3.0.3 respondió. Con el periodo ficticio 2098-08 y las dos plantas PL-001/PL-002 se ejecutaron POST secuencial y paralelo con dos trabajadores. Se consultó el periodo después de cada POST y se compararon valores contra la fórmula del simulador. El mismo periodo y las mismas plantas permiten comparar el resultado con upsert, sin acumular filas.

| Comprobación | Observación |
|---|---|
| Generación secuencial | HTTP 200, dos liquidaciones, 9.880.663 COP y 812 ms de procesamiento informado |
| Generación paralela | HTTP 200, dos liquidaciones, 9.880.663 COP y 500 ms de procesamiento informado |
| Consulta y persistencia | PL-001 5.243.554 COP y PL-002 4.637.109 COP. SQL confirmó dos filas tras ambas solicitudes |
| Error seguro | modo inválido devolvió HTTP 400 sin generar |
| Correlación | Ocho llamadas sintéticas de Reportes/Mantenimiento con IDs que concuerdan entre los logs de consumo y del simulador |
| Memoria puntual | API 151 y 155 MiB, PostgreSQL 30 MiB y simulador 72 MiB |

## Estado final y reversión

Se usó la misma imagen API de referencia, no una imagen de entrega. Se conservaron los fallos iniciales y el registro del mecanismo alternativo. Las dos mediciones reflejan un caso funcional de dos plantas. No son un benchmark ni evidencian consumo real. El rollback de la configuración temporal consiste en retirar su namespace tras guardar resultados. El namespace operativo no recibió cambios. [Fallo DNS y precarga](../kubernetes/fase-08-simulador-imagen-2026-12-04.txt) · [Arranque](../kubernetes/fase-08-simulador-arranque-2026-12-04.txt) · [Resultados y logs](../kubernetes/fase-08-simulador-2026-12-04.txt)
