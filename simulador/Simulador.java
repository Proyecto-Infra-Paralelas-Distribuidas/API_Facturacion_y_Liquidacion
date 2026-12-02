import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * Simulador LOCAL de Reportes de Generación (Eq 4) y Mantenimiento Predictivo (Eq 6).
 *
 * Responde con la misma forma de JSON que los contratos de esos equipos, con datos deterministas
 * (siempre los mismos para la misma configuración) y con una latencia fija por llamada. Sirve para:
 *   - el benchmark local (el curso exige medir en local, no en EC2), con un número de plantas controlado;
 *   - probar la API sin depender de que los otros equipos estén desplegados.
 * NO reemplaza el consumo real: la evidencia de consumo se hace contra los EC2 de los equipos 4 y 6.
 *
 * Solo usa el JDK (Java 21). Ejecutar:  java simulador/Simulador.java --plantas 80 --latencia-ms 40
 *
 * Opciones:
 *   --puerto 9090          puerto HTTP
 *   --plantas 80           número de plantas (PL-001 ... PL-080)
 *   --latencia-ms 40       espera fija por llamada (simula red + procesamiento del proveedor)
 *   --hilos 64             hilos del servidor (para que atienda llamadas simultáneas)
 *   --sin-datos PL-005     plantas sin agregados en Reportes, separadas por coma
 *   --falla ninguno        ninguno | reportes | mantenimiento  (responde 503 para probar el 502)
 */
public class Simulador {

    private static int plantas = 80;
    private static long latenciaMs = 40;
    private static String falla = "ninguno";
    private static Set<String> sinDatos = Set.of();

    public static void main(String[] args) throws IOException {
        int puerto = 9090;
        int hilos = 64;
        for (int i = 0; i + 1 < args.length; i += 2) {
            switch (args[i]) {
                case "--puerto" -> puerto = Integer.parseInt(args[i + 1]);
                case "--plantas" -> plantas = Integer.parseInt(args[i + 1]);
                case "--latencia-ms" -> latenciaMs = Long.parseLong(args[i + 1]);
                case "--hilos" -> hilos = Integer.parseInt(args[i + 1]);
                case "--sin-datos" -> sinDatos = Set.of(args[i + 1].split(","));
                case "--falla" -> falla = args[i + 1];
                default -> throw new IllegalArgumentException("opción desconocida: " + args[i]);
            }
        }
        HttpServer servidor = HttpServer.create(new InetSocketAddress(puerto), 256);
        servidor.setExecutor(Executors.newFixedThreadPool(hilos));
        servidor.createContext("/", Simulador::atender);
        servidor.start();
        System.out.printf(Locale.ROOT, "{\"evento\":\"inicio\",\"puerto\":%d,\"plantas\":%d,\"latenciaMs\":%d,"
                + "\"hilos\":%d,\"sinDatos\":\"%s\",\"falla\":\"%s\"}%n",
                puerto, plantas, latenciaMs, hilos, String.join(",", sinDatos), falla);
    }

    private static void atender(HttpExchange ex) throws IOException {
        long inicio = System.nanoTime();
        String ruta = ex.getRequestURI().getPath();
        Map<String, String> q = parametros(ex.getRequestURI().getRawQuery());
        int estado;
        String cuerpo;
        try {
            switch (ruta) {
                case "/health" -> {
                    estado = 200;
                    cuerpo = "{\"estado\":\"disponible\",\"baseDatos\":\"ok\",\"version\":\"simulador\"}";
                }
                case "/simulador/config" -> {
                    estado = 200;
                    cuerpo = String.format(Locale.ROOT, "{\"plantas\":%d,\"latenciaMs\":%d,\"sinDatos\":\"%s\","
                            + "\"falla\":\"%s\"}", plantas, latenciaMs, String.join(",", sinDatos), falla);
                }
                case "/reportes/generacion" -> {
                    dormir();
                    if (falla.equals("reportes")) {
                        estado = 503;
                        cuerpo = error("NO_DISPONIBLE", "Simulador: falla forzada de Reportes.");
                    } else {
                        estado = 200;
                        cuerpo = reportes(q);
                    }
                }
                case "/mantenimiento/ordenes" -> {
                    dormir();
                    if (falla.equals("mantenimiento")) {
                        estado = 503;
                        cuerpo = error("NO_DISPONIBLE", "Simulador: falla forzada de Mantenimiento.");
                    } else {
                        estado = 200;
                        cuerpo = mantenimiento(q);
                    }
                }
                default -> {
                    estado = 404;
                    cuerpo = error("NO_ENCONTRADO", "Ruta no simulada.");
                }
            }
        } catch (IllegalArgumentException e) {
            estado = 400;
            cuerpo = error("SOLICITUD_INVALIDA", e.getMessage());
        }

        String requestId = UUID.randomUUID().toString();
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.getResponseHeaders().add("X-Request-Id", requestId);
        ex.sendResponseHeaders(estado, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
        String consumidor = ex.getRequestHeaders().getFirst("X-Equipo-Consumidor");
        System.out.printf(Locale.ROOT, "{\"evento\":\"peticion\",\"hora\":\"%s\",\"requestId\":\"%s\",\"ruta\":\"%s\","
                        + "\"plantaId\":\"%s\",\"estado\":%d,\"equipoConsumidor\":\"%s\",\"duracionMs\":%d}%n",
                Instant.now(), requestId, ruta, q.getOrDefault("plantaId", ""), estado,
                consumidor == null ? "" : consumidor.replaceAll("[^A-Za-z0-9-]", ""),
                (System.nanoTime() - inicio) / 1_000_000);
    }

    // ------------------------------------------------------------------ Reportes (Eq 4)

    private static String reportes(Map<String, String> q) {
        int limit = entero(q, "limit", 50, 1, 200);
        int offset = entero(q, "offset", 0, 0, Integer.MAX_VALUE);
        String granularidad = q.getOrDefault("granularidad", "dia");
        String plantaId = q.get("plantaId");

        List<Integer> coincidencias = new ArrayList<>();
        // Solo se simulan agregados mensuales por planta (sin activoId).
        if (granularidad.equals("mes") && !q.containsKey("activoId")) {
            for (int i = 1; i <= plantas; i++) {
                String id = id(i);
                if (!sinDatos.contains(id) && (plantaId == null || plantaId.equals(id))) {
                    coincidencias.add(i);
                }
            }
        }
        StringBuilder datos = new StringBuilder();
        for (int k = offset; k < Math.min(offset + limit, coincidencias.size()); k++) {
            int i = coincidencias.get(k);
            if (datos.length() > 0) {
                datos.append(',');
            }
            datos.append(String.format(Locale.ROOT,
                    "{\"plantaId\":\"%s\",\"activoId\":null,\"tipoActivo\":null,\"granularidad\":\"mes\","
                            + "\"periodoInicio\":\"%s\",\"periodoFin\":\"%s\",\"energiaKwh\":%s,"
                            + "\"potenciaPromedioKw\":%.2f,\"potenciaMaximaKw\":%.2f,\"numeroLecturas\":%d,"
                            + "\"capacidadNominalKw\":250,\"factorPlanta\":0.31,\"generadoEn\":\"2026-12-01T05:00:00Z\"}",
                    id(i), q.getOrDefault("desde", ""), q.getOrDefault("hasta", ""), energia(i),
                    energiaNum(i) / 720.0, 212.4, 28_800));
        }
        return String.format(Locale.ROOT, "{\"datos\":[%s],\"total\":%d,\"limit\":%d,\"offset\":%d}",
                datos, coincidencias.size(), limit, offset);
    }

    /** Energía determinista entre ~4 000 y ~13 000 kWh, con 2 decimales. */
    private static double energiaNum(int i) {
        return 4000 + (i * 7919L % 9000) + (i % 100) / 100.0;
    }

    private static String energia(int i) {
        return String.format(Locale.ROOT, "%.2f", energiaNum(i));
    }

    // ------------------------------------------------------------- Mantenimiento (Eq 6)

    private static String mantenimiento(Map<String, String> q) {
        int limit = entero(q, "limit", 50, 1, 200);
        int offset = entero(q, "offset", 0, 0, Integer.MAX_VALUE);
        String plantaId = q.get("plantaId");
        boolean completadas = "completada".equals(q.get("estado"));
        long ordenes = 0;
        double costo = 0;
        for (int i = 1; i <= plantas; i++) {
            if (plantaId == null || plantaId.equals(id(i))) {
                ordenes += i % 4;
                costo += completadas ? (i % 5) * 120_000 + (i % 2) * 0.5 : 0;
            }
        }
        // La lista de órdenes se deja vacía: el cliente del Equipo 7 solo usa costoTotalEstimado.
        return String.format(Locale.ROOT, "{\"datos\":[],\"total\":%d,\"costoTotalEstimado\":%.2f,"
                + "\"limit\":%d,\"offset\":%d}", ordenes, costo, limit, offset);
    }

    // --------------------------------------------------------------------- utilidades

    private static String id(int i) {
        return String.format(Locale.ROOT, "PL-%03d", i);
    }

    private static void dormir() {
        if (latenciaMs <= 0) {
            return;
        }
        try {
            Thread.sleep(latenciaMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String error(String codigo, String mensaje) {
        return "{\"codigo\":\"" + codigo + "\",\"mensaje\":\"" + mensaje.replace("\"", "'")
                + "\",\"requestId\":\"" + UUID.randomUUID() + "\"}";
    }

    private static int entero(Map<String, String> q, String nombre, int defecto, int min, int max) {
        String valor = q.get(nombre);
        if (valor == null) {
            return defecto;
        }
        try {
            int n = Integer.parseInt(valor);
            if (n < min || n > max) {
                throw new IllegalArgumentException(nombre + " fuera de rango");
            }
            return n;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(nombre + " debe ser un entero");
        }
    }

    private static Map<String, String> parametros(String crudo) {
        Map<String, String> q = new HashMap<>();
        if (crudo == null || crudo.isEmpty()) {
            return q;
        }
        for (String par : crudo.split("&")) {
            String[] kv = par.split("=", 2);
            q.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
        return q;
    }
}
