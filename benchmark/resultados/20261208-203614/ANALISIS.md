# **Análisis del benchmark definitivo · Facturación y Liquidación (Equipo 7)** 

Resultados: mediciones.csv y resumen.md en esta misma carpeta. Ejecución del 2026-12-08, imagen 1.2.0. 

# **1. Equipo de medición** 

|**Dato**|**Valor**|
|---|---|
|Procesador|12th Gen Intel(R) Core(TM) i5-12450H 8 cores fisicos|
|Núcleos lógicos del PC|12|
|RAM del PC|12 GB(11,7 Gb utilisable)|
|Sistema operativo|Windows 11 Famille 26H2|
|Docker|Docker Desktop con backend WSL2 (kernel 6.6.87.2-microsoft-<br>standard-WSL2)|
|Recursos asignados a<br>Docker|12 núcleos lógicos, 5.6 GiB de RAM (vistos por la JVM del<br>benchmark)|
|Java|21(Eclipse Temurin)|



La API, PostgreSQL, el simulador de los equipos 4 y 6 y el benchmark corren en contenedores en el mismo PC (docker-compose.yml + docker-compose.bench.yml). La medición es local, como pide el enunciado, no en EC2. 

# **2. Método** 

- **Operación medida:** POST /liquidaciones/generar para el periodo 2026-11, con **80 plantas** (el volumen objetivo del caso). 

- **Datos:** simulador determinista de Reportes (Eq 4) y Mantenimiento (Eq 6), con **40 ms de latencia fija** por llamada. Así la medición es reproducible y no depende de la red ni del estado de los otros equipos. 

- **Configuraciones:** secuencial (línea base) y paralelo con 2, 4, 8 y 16 workers. 

- ● **Calentamiento:** 3 ejecuciones por configuración, descartadas (compilación JIT, conexiones, caché). 

- **Repeticiones:** 10 rondas intercaladas (cada ronda ejecuta todas las configuraciones), para que una variación del PC afecte a todas por igual. Se reporta la **mediana** . 

- **Métrica:** duracionMs, medida por la API: descubrimiento de plantas + tareas por planta + combinación. El guardado en PostgreSQL queda fuera porque es idéntico en los dos modos (la columna "pared" lo incluye). 

- **Fórmulas:** speedup S = T_secuencial / T_paralelo; eficiencia E = S / p; fracción serial experimental (Karp-Flatt) e = (1/S − 1/p) / (1 − 1/p). 

# **3. Resultados** 

|**Configuración**|**Workers (p)**|**Mediana**<br>**(ms)**|**Desv. est.**<br>**(ms)**|**Speedup**<br>**S**|**Eficiencia E**|<sup>**Karp-Flatt**</sup><br>**e**|
|---|---|---|---|---|---|---|
|secuencial|1|6744.5|63.6|1.00|1.00|—|
|paralelo-2|2|3404.5|23.3|1.98|0.99|0.010|
|paralelo-4|4|1731.5|14.8|3.90|0.97|0.009|
|paralelo-8|8|892.5|10.5|7.56|0.94|0.008|
|paralelo-16|16|515.5|7.0|13.08|0.82|0.015|



**Corrección:** las 65 ejecuciones medidas dieron el **mismo total consolidado (294 266 560,00 COP)** y las mismas 80 liquidaciones. El modo paralelo no cambia el resultado, solo el tiempo. 

# **4. Interpretación** 

Escala casi linealmente hasta 8 workers (eficiencia ≥ 0,94) y sigue mejorando con 16 (S = 13,08). 

Por qué el speedup es tan alto, incluso con 16 workers en 12 núcleos lógicos. Cada tarea por planta hace dos llamadas HTTP (energía al Eq 4 y costo al Eq 6). Con 40 ms de latencia cada una, una planta tarda unos 84 ms (6744,5 ms / 80), y casi todo ese tiempo el hilo está esperando la red, no usando CPU. Mientras un hilo espera, los otros avanzan con sus plantas: la descomposición por tareas solapa las esperas. Por eso el límite no son los núcleos sino cuántas esperas se pueden superponer, y 16 hilos rinden más que 12 núcleos. Si la tarea fuera de cálculo puro, el speedup se detendría cerca de los 12 núcleos lógicos (o de los físicos). 

**Por qué baja la eficiencia con 16 workers (0,82).** El tiempo ideal sería unos 420 ms (80 plantas / 16 = 5 olas de 84 ms). Se midieron 515,5 ms. La diferencia viene de: 

1. Parte secuencial fija: el descubrimiento de plantas (plantasConDatos, una llamada a Eq 4 de ~40 ms) y la combinación final se hacen en un solo hilo. Según Amdahl, su peso crece a medida que la parte paralela se reduce. 

2. Costo de coordinación: crear el pool, repartir las 80 tareas y recoger resultados con CompletionService. 

3. Contención compartida: con 16 hilos hay 16 conexiones simultáneas al simulador y más cambios de contexto dentro de la VM de Docker. 

La fracción serial de Karp-Flatt se mantiene casi constante (≈ 0,9 %) hasta 8 workers, lo que indica que la pérdida es sobre todo la parte secuencial fija. Con 16 sube a 1,5 %: aparece el sobrecosto de coordinación y contención. 

**Variabilidad baja:** la desviación estándar es menor al 1 % de la mediana en todas las configuraciones, así que las diferencias entre configuraciones son reales y no ruido. 

# **5. Justificación de la técnica: descomposición de tareas** 

- **Las liquidaciones de plantas distintas son independientes:** cada una solo necesita su energía, su costo y la tarifa. Por eso cada planta es una tarea. 

- **No hay estado compartido ni locks:** cada tarea escribe en su propia posición del arreglo de resultados. La única sincronización es esperar a que terminen todas (take() + get(), que además garantiza la visibilidad de memoria). 

- **Mismo código en los dos modos:** el método liquidarPlanta es el mismo en secuencial y en paralelo. Solo cambia cómo se planifican las tareas (bucle vs. ExecutorService de tamaño fijo). Así la comparación es justa. 

- **Combinación determinista:** la suma del total consolidado se hace en un solo hilo, en orden de planta, con BigDecimal. Por eso el resultado es idéntico en ambos modos (verificado en las 65 ejecuciones y en MotorLiquidacionTest). 

- **Granularidad adecuada:** 80 tareas de ~84 ms. Son suficientes para repartir entre 16 hilos (5 por hilo, sin desbalance) y lo bastante grandes para que el costo de planificarlas sea despreciable. 

- **Escala con el negocio:** al pasar de 40 a 80 plantas (o más) solo aumenta el número de tareas; el diseño no cambia. 

# **6. Recomendación de configuración** 

El valor por defecto WORKERS_POR_DEFECTO=4 es conservador y adecuado para EC2 (1 GiB de RAM compartida, pocos núcleos). Como la carga real está dominada por la latencia de los equipos 4 y 6, más workers reducen el tiempo, pero también multiplican las peticiones simultáneas hacia esos servicios. Por eso no conviene subirlo sin acordarlo con ellos (sus límites de tasa devolverían 429). 

# **7. Limitaciones** 

- La latencia del simulador es fija (40 ms). Con los servicios reales variará, y con ella los tiempos absolutos; el comportamiento relativo (solapamiento de esperas) se mantiene. 

- Todo corre en el mismo PC: API, base, simulador y benchmark compiten por los mismos recursos. 

- En el diseño original (sección 5) se planteó medir solo la fase de cálculo, con los datos obtenidos antes del cronómetro. La implementación obtiene los datos de cada planta dentro de su tarea, así que duracionMs incluye esas esperas. Esa es justamente la parte que la descomposición paraleliza. 

