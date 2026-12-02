import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Benchmark LOCAL de POST /liquidaciones/generar: secuencial (línea base) contra paralelo con varios workers.
 *
 * Método:
 *   1. Calentamiento: cada configuración se ejecuta N veces y se descarta (JIT, conexiones, caché de la base).
 *   2. Medición por rondas: en cada ronda se ejecutan TODAS las configuraciones una vez, intercaladas,
 *      para que una variación del equipo (otro programa, temperatura) afecte a todas por igual.
 *   3. Se reporta la MEDIANA (menos sensible a valores atípicos que el promedio), además de mín, máx y
 *      desviación estándar. Speedup = mediana secuencial / mediana paralela. Eficiencia = speedup / workers.
 *   4. Se verifica que todas las ejecuciones dan el MISMO total consolidado y la misma cantidad de liquidaciones.
 *
 * Mide dos tiempos: metricas.duracionMs (lo mide la API: descubrimiento + tareas + combinación) y el tiempo
 * de pared de la petición HTTP completa (incluye el guardado en base de datos y la red local).
 *
 * Solo usa el JDK (Java 21). Ejemplo:
 *   java benchmark/Benchmark.java --url http://localhost:8080 --simulador http://localhost:9090
 *
 * Opciones: --url, --periodo 2026-11, --workers 2,4,8,16, --calentamiento 3, --repeticiones 10,
 *           --salida benchmark/resultados, --simulador (URL del simulador, para anotar su configuración)
 */
public class Benchmark {

    record Config(String modo, int workers) {
        String nombre() {
            return modo.equals("secuencial") ? "secuencial" : "paralelo-" + workers;
        }
    }

    record Medicion(Config config, int ronda, long duracionMs, long paredMs, int generados, int elementos,
                    int workersReportados, String total) {
    }

    private static final Pattern DURACION = Pattern.compile("\"duracionMs\"\\s*:\\s*(\\d+)");
    private static final Pattern GENERADOS = Pattern.compile("\"generados\"\\s*:\\s*(\\d+)");
    private static final Pattern ELEMENTOS = Pattern.compile("\"elementos\"\\s*:\\s*(\\d+)");
    private static final Pattern WORKERS = Pattern.compile("\"workers\"\\s*:\\s*(\\d+)");
    private static final Pattern TOTAL = Pattern.compile("\"totalConsolidado\"\\s*:\\s*(-?[0-9.Ee+-]+)");

    public static void main(String[] args) throws Exception {
        Map<String, String> op = new LinkedHashMap<>();
        op.put("--url", "http://localhost:8080");
        op.put("--periodo", "2026-11");
        op.put("--workers", "2,4,8,16");
        op.put("--calentamiento", "3");
        op.put("--repeticiones", "10");
        op.put("--salida", "benchmark/resultados");
        op.put("--simulador", "");
        for (int i = 0; i + 1 < args.length; i += 2) {
            if (!op.containsKey(args[i])) {
                throw new IllegalArgumentException("opción desconocida: " + args[i]);
            }
            op.put(args[i], args[i + 1]);
        }
        String url = op.get("--url").replaceAll("/+$", "");
        int calentamiento = Integer.parseInt(op.get("--calentamiento"));
        int repeticiones = Integer.parseInt(op.get("--repeticiones"));

        List<Config> configs = new ArrayList<>();
        configs.add(new Config("secuencial", 1));
        for (String w : op.get("--workers").split(",")) {
            configs.add(new Config("paralelo", Integer.parseInt(w.trim())));
        }

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        String salud = get(http, url + "/health");
        System.out.println("API: " + salud);
        String simulador = op.get("--simulador").isBlank() ? "" : get(http, op.get("--simulador").replaceAll("/+$", "")
                + "/simulador/config");

        System.out.printf("Calentamiento: %d por configuración...%n", calentamiento);
        for (Config c : configs) {
            for (int i = 0; i < calentamiento; i++) {
                ejecutar(http, url, op.get("--periodo"), c, 0);
            }
        }

        List<Medicion> mediciones = new ArrayList<>();
        for (int ronda = 1; ronda <= repeticiones; ronda++) {
            for (Config c : configs) {
                Medicion m = ejecutar(http, url, op.get("--periodo"), c, ronda);
                mediciones.add(m);
            }
            System.out.printf("Ronda %d/%d lista%n", ronda, repeticiones);
        }

        String fecha = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path carpeta = Path.of(op.get("--salida"), fecha);
        Files.createDirectories(carpeta);
        escribirCsv(carpeta.resolve("mediciones.csv"), mediciones);
        String resumen = resumen(op, configs, mediciones, salud, simulador, calentamiento, repeticiones);
        Files.writeString(carpeta.resolve("resumen.md"), resumen, StandardCharsets.UTF_8);
        System.out.println();
        System.out.println(resumen);
        System.out.println("Archivos: " + carpeta.toAbsolutePath());
    }

    private static Medicion ejecutar(HttpClient http, String url, String periodo, Config c, int ronda)
            throws IOException, InterruptedException {
        String destino = url + "/liquidaciones/generar?modo=" + c.modo()
                + (c.modo().equals("paralelo") ? "&workers=" + c.workers() : "");
        HttpRequest req = HttpRequest.newBuilder(URI.create(destino))
                .timeout(Duration.ofMinutes(2))
                .header("Content-Type", "application/json")
                .header("X-Equipo-Consumidor", "equipo-7")
                .POST(HttpRequest.BodyPublishers.ofString("{\"periodo\":\"" + periodo + "\"}"))
                .build();
        long inicio = System.nanoTime();
        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
        long paredMs = (System.nanoTime() - inicio) / 1_000_000;
        if (r.statusCode() != 200) {
            throw new IllegalStateException(c.nombre() + " respondió " + r.statusCode() + ": " + r.body());
        }
        String b = r.body();
        return new Medicion(c, ronda, numero(DURACION, b), paredMs, (int) numero(GENERADOS, b),
                (int) numero(ELEMENTOS, b), (int) numero(WORKERS, b), texto(TOTAL, b));
    }

    private static String resumen(Map<String, String> op, List<Config> configs, List<Medicion> mediciones,
                                  String salud, String simulador, int calentamiento, int repeticiones) {
        StringBuilder s = new StringBuilder();
        s.append("# Benchmark local · Facturación y Liquidación (Equipo 7)\n\n");
        s.append("Fecha: ").append(LocalDateTime.now().withNano(0)).append("\n\n");

        s.append("## Equipo donde se midió\n\n");
        s.append("| Dato | Valor |\n|---|---|\n");
        s.append("| Núcleos lógicos vistos por la JVM del benchmark | ")
                .append(Runtime.getRuntime().availableProcessors()).append(" |\n");
        s.append("| RAM total vista por la JVM del benchmark | ").append(ramTotal()).append(" |\n");
        s.append("| Sistema operativo | ").append(System.getProperty("os.name")).append(' ')
                .append(System.getProperty("os.version")).append(" (").append(System.getProperty("os.arch"))
                .append(") |\n");
        s.append("| Java del benchmark | ").append(System.getProperty("java.version")).append(" |\n\n");
        s.append("> Si el benchmark corre dentro de Docker, estos datos son los de la máquina virtual de Docker. ")
                .append("Agrega a mano los del PC (procesador, núcleos, RAM, sistema operativo) y los recursos ")
                .append("asignados a Docker Desktop.\n\n");

        s.append("## Parámetros\n\n");
        s.append("- API: `").append(op.get("--url")).append("` → ").append(salud).append('\n');
        s.append("- Periodo: `").append(op.get("--periodo")).append("`\n");
        s.append("- Calentamiento: ").append(calentamiento).append(" ejecuciones por configuración (descartadas)\n");
        s.append("- Repeticiones: ").append(repeticiones).append(" rondas intercaladas\n");
        if (!simulador.isBlank()) {
            s.append("- Simulador de Eq 4 y Eq 6: ").append(simulador).append('\n');
        }
        int elementos = mediciones.get(0).elementos();
        s.append("- Plantas procesadas por ejecución (tareas): ").append(elementos).append("\n\n");

        s.append("## Resultados (milisegundos)\n\n");
        s.append("`duracionMs` lo mide la API (descubrimiento de plantas + tareas + combinación). ")
                .append("`pared` es la petición HTTP completa (incluye el guardado en la base).\n\n");
        s.append("| Configuración | Workers | Mediana duracionMs | Mín | Máx | Desv. est. | Mediana pared | Speedup | Eficiencia |\n");
        s.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        double medianaSec = mediana(valores(mediciones, configs.get(0), false));
        for (Config c : configs) {
            List<Long> d = valores(mediciones, c, false);
            double med = mediana(d);
            double speedup = medianaSec / med;
            int workers = mediciones.stream().filter(m -> m.config().equals(c)).findFirst().orElseThrow()
                    .workersReportados();
            s.append(String.format(Locale.ROOT, "| %s | %d | %.1f | %d | %d | %.1f | %.1f | %.2f | %.2f |%n",
                    c.nombre(), workers, med, d.stream().mapToLong(x -> x).min().orElse(0),
                    d.stream().mapToLong(x -> x).max().orElse(0), desviacion(d),
                    mediana(valores(mediciones, c, true)), speedup, speedup / workers));
        }

        Set<String> totales = new LinkedHashSet<>();
        Set<Integer> generados = new LinkedHashSet<>();
        mediciones.forEach(m -> {
            totales.add(m.total());
            generados.add(m.generados());
        });
        s.append("\n## Verificación de resultados\n\n");
        s.append("- Totales consolidados distintos entre todas las ejecuciones: ").append(totales.size())
                .append(" → ").append(totales).append('\n');
        s.append("- Liquidaciones generadas por ejecución: ").append(generados).append('\n');
        s.append("- ¿Mismo resultado en secuencial y en paralelo?: **")
                .append(totales.size() == 1 && generados.size() == 1 ? "SÍ" : "NO, revisar").append("**\n");
        return s.toString();
    }

    private static List<Long> valores(List<Medicion> mediciones, Config c, boolean pared) {
        return mediciones.stream().filter(m -> m.config().equals(c))
                .map(m -> pared ? m.paredMs() : m.duracionMs()).sorted().toList();
    }

    private static double mediana(List<Long> ordenados) {
        int n = ordenados.size();
        return n % 2 == 1 ? ordenados.get(n / 2) : (ordenados.get(n / 2 - 1) + ordenados.get(n / 2)) / 2.0;
    }

    private static double desviacion(List<Long> v) {
        double prom = v.stream().mapToLong(x -> x).average().orElse(0);
        double suma = v.stream().mapToDouble(x -> (x - prom) * (x - prom)).sum();
        return v.size() > 1 ? Math.sqrt(suma / (v.size() - 1)) : 0;
    }

    private static void escribirCsv(Path archivo, List<Medicion> mediciones) throws IOException {
        StringBuilder csv = new StringBuilder("configuracion,modo,workers,ronda,duracionMs,paredMs,generados,elementos,totalConsolidado\n");
        for (Medicion m : mediciones) {
            csv.append(String.join(",", m.config().nombre(), m.config().modo(), String.valueOf(m.workersReportados()),
                    String.valueOf(m.ronda()), String.valueOf(m.duracionMs()), String.valueOf(m.paredMs()),
                    String.valueOf(m.generados()), String.valueOf(m.elementos()), m.total())).append('\n');
        }
        Files.writeString(archivo, csv, StandardCharsets.UTF_8);
    }

    private static String ramTotal() {
        try {
            if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
                return String.format(Locale.ROOT, "%.1f GiB", os.getTotalMemorySize() / (1024.0 * 1024 * 1024));
            }
        } catch (RuntimeException | LinkageError e) {
            // sin datos de RAM en esta JVM
        }
        return "no disponible";
    }

    private static String get(HttpClient http, String destino) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(destino))
                .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) {
            throw new IllegalStateException(destino + " respondió " + r.statusCode() + ": " + r.body());
        }
        return r.body().trim();
    }

    private static long numero(Pattern p, String cuerpo) {
        Matcher m = p.matcher(cuerpo);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    private static String texto(Pattern p, String cuerpo) {
        Matcher m = p.matcher(cuerpo);
        return m.find() ? m.group(1) : "?";
    }
}
