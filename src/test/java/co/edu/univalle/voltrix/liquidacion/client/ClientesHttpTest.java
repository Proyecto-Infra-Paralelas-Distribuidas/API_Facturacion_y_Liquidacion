package co.edu.univalle.voltrix.liquidacion.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.edu.univalle.voltrix.liquidacion.exception.DependenciaException;
import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Prueba los clientes contra un servidor HTTP local que responde con JSON con la forma de los contratos
 * de los equipos 4 y 6 (sin red externa).
 */
class ClientesHttpTest {

    private static final Periodo NOV = Periodo.de("2026-11");
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private HttpServer servidor;
    private String url;
    private final List<Map<String, String>> consultas = new CopyOnWriteArrayList<>();
    private final List<String> equiposConsumidores = new CopyOnWriteArrayList<>();
    private final Map<String, Function<Map<String, String>, Respuesta>> rutas = new ConcurrentHashMap<>();

    record Respuesta(int estado, String cuerpo, Map<String, String> cabeceras) {
        static Respuesta ok(String cuerpo) {
            return new Respuesta(200, cuerpo, Map.of("X-Request-Id", "prov-123"));
        }
    }

    @BeforeEach
    void iniciar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/", this::atender);
        servidor.start();
        url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/";   // con "/" final a propósito
    }

    @AfterEach
    void detener() {
        servidor.stop(0);
    }

    private void atender(HttpExchange ex) throws IOException {
        Map<String, String> query = new ConcurrentHashMap<>();
        String crudo = ex.getRequestURI().getRawQuery();
        if (crudo != null) {
            for (String par : crudo.split("&")) {
                String[] kv = par.split("=", 2);
                query.put(kv[0], URLDecoder.decode(kv.length > 1 ? kv[1] : "", StandardCharsets.UTF_8));
            }
        }
        query.put("_ruta", ex.getRequestURI().getPath());
        consultas.add(query);
        equiposConsumidores.add(String.valueOf(ex.getRequestHeaders().getFirst("X-Equipo-Consumidor")));
        Function<Map<String, String>, Respuesta> manejador = rutas.get(ex.getRequestURI().getPath());
        Respuesta r = manejador == null ? new Respuesta(404, "{}", Map.of()) : manejador.apply(query);
        byte[] cuerpo = r.cuerpo().getBytes(StandardCharsets.UTF_8);
        r.cabeceras().forEach((k, v) -> ex.getResponseHeaders().add(k, v));
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(r.estado(), cuerpo.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(cuerpo);
        }
    }

    private static String agregado(String plantaId, String activoId, String granularidad, String energia) {
        return """
                {"plantaId":"%s","activoId":%s,"tipoActivo":null,"granularidad":"%s",
                 "periodoInicio":"2026-11-01T00:00:00-05:00","periodoFin":"2026-12-01T00:00:00-05:00",
                 "energiaKwh":%s,"potenciaPromedioKw":17.29,"potenciaMaximaKw":212.4,"numeroLecturas":960,
                 "capacidadNominalKw":250,"factorPlanta":0.3072,"generadoEn":"2026-11-08T02:15:44Z"}
                """.formatted(plantaId, activoId == null ? "null" : "\"" + activoId + "\"", granularidad, energia);
    }

    private static String pagina(int total, String... datos) {
        return "{\"datos\":[" + String.join(",", datos) + "],\"total\":" + total + ",\"limit\":200,\"offset\":0}";
    }

    @Test
    void reportesSumaSoloLosAgregadosDePlantaYEnviaLosParametrosDelContrato() {
        rutas.put("/reportes/generacion", q -> Respuesta.ok(pagina(2,
                agregado("PL-001", null, "mes", "12450.50"),
                agregado("PL-001", "PL-001-PS-07", "mes", "999.99"))));   // agregado de activo: se ignora

        Optional<BigDecimal> energia = new ClienteReportes(url, TIMEOUT).energiaEntregadaKwh("PL-001", NOV, "rid");

        assertEquals(0, energia.orElseThrow().compareTo(new BigDecimal("12450.50")), "energía: " + energia);
        Map<String, String> q = consultas.get(0);
        assertEquals("PL-001", q.get("plantaId"));
        assertEquals("mes", q.get("granularidad"));
        assertEquals("2026-11-01T00:00:00-05:00", q.get("desde"));
        assertEquals("2026-12-01T00:00:00-05:00", q.get("hasta"));
        assertEquals("equipo-7", equiposConsumidores.get(0));
    }

    @Test
    void reportesUsaGranularidadDiaSiNoHayAgregadoMensual() {
        rutas.put("/reportes/generacion", q -> q.get("granularidad").equals("mes")
                ? Respuesta.ok(pagina(0))
                : Respuesta.ok(pagina(2, agregado("PL-001", null, "dia", "1843.52"),
                        agregado("PL-001", null, "dia", "1702.09"))));

        Optional<BigDecimal> energia = new ClienteReportes(url, TIMEOUT).energiaEntregadaKwh("PL-001", NOV, "rid");

        assertEquals(0, energia.orElseThrow().compareTo(new BigDecimal("3545.61")), "energía: " + energia);
        assertEquals(2, consultas.size());
    }

    @Test
    void reportesSinDatosDevuelveVacio() {
        rutas.put("/reportes/generacion", q -> Respuesta.ok(pagina(0)));
        assertTrue(new ClienteReportes(url, TIMEOUT).energiaEntregadaKwh("PL-009", NOV, "rid").isEmpty());
    }

    @Test
    void reportesRecorrePaginasParaDescubrirPlantas() {
        rutas.put("/reportes/generacion", q -> q.get("offset").equals("0")
                ? Respuesta.ok(pagina(3, agregado("PL-002", null, "mes", "1"), agregado("PL-001", null, "mes", "2")))
                : Respuesta.ok(pagina(3, agregado("PL-003", null, "mes", "3"))));

        List<String> plantas = new ClienteReportes(url, TIMEOUT).plantasConDatos(NOV, "rid");

        assertEquals(List.of("PL-001", "PL-002", "PL-003"), plantas);
        assertEquals("2", consultas.get(1).get("offset"));
        assertTrue(!consultas.get(0).containsKey("plantaId"), "sin plantaId para traer todas las plantas");
    }

    @Test
    void mantenimientoLeeCostoTotalEstimadoConFiltroDeCompletadas() {
        rutas.put("/mantenimiento/ordenes", q -> Respuesta.ok(
                "{\"datos\":[],\"total\":3,\"costoTotalEstimado\":360000.50,\"limit\":1,\"offset\":0}"));

        BigDecimal costo = new ClienteMantenimiento(url, TIMEOUT).costoMantenimiento("PL-001", NOV, "rid");

        assertEquals(0, costo.compareTo(new BigDecimal("360000.50")), "costo: " + costo);
        Map<String, String> q = consultas.get(0);
        assertEquals("/mantenimiento/ordenes", q.get("_ruta"));
        assertEquals("completada", q.get("estado"));
        assertEquals("1", q.get("limit"));
        assertEquals("2026-11-30T23:59:59-05:00", q.get("hasta"));
    }

    @Test
    void reintentaUn429RespetandoRetryAfter() {
        AtomicInteger llamadas = new AtomicInteger();
        rutas.put("/mantenimiento/ordenes", q -> llamadas.incrementAndGet() == 1
                ? new Respuesta(429, "{\"codigo\":\"SOBRECARGA\",\"mensaje\":\"x\",\"requestId\":\"r\"}",
                        Map.of("Retry-After", "1"))
                : Respuesta.ok("{\"datos\":[],\"total\":0,\"costoTotalEstimado\":0,\"limit\":1,\"offset\":0}"));

        BigDecimal costo = new ClienteMantenimiento(url, TIMEOUT).costoMantenimiento("PL-001", NOV, "rid");

        assertEquals(0, costo.signum());
        assertEquals(2, llamadas.get());
    }

    @Test
    void un503SeConvierteEnDependenciaFallida() {
        rutas.put("/mantenimiento/ordenes", q -> new Respuesta(503,
                "{\"codigo\":\"NO_DISPONIBLE\",\"mensaje\":\"x\",\"requestId\":\"r\"}", Map.of()));

        DependenciaException e = assertThrows(DependenciaException.class,
                () -> new ClienteMantenimiento(url, TIMEOUT).costoMantenimiento("PL-001", NOV, "rid"));

        assertEquals("equipo-6", e.equipo());
        assertTrue(e.problema().contains("respondió 503 (NO_DISPONIBLE)"), e.problema());
    }

    @Test
    void sinUrlConfiguradaEsDependenciaFallida() {
        DependenciaException e = assertThrows(DependenciaException.class,
                () -> new ClienteReportes("", TIMEOUT).plantasConDatos(NOV, "rid"));
        assertTrue(e.problema().contains("URL_REPORTES"));
    }

    @Test
    void servicioCaidoEsDependenciaFallida() {
        servidor.stop(0);
        assertThrows(DependenciaException.class,
                () -> new ClienteReportes(url, Duration.ofSeconds(1)).energiaEntregadaKwh("PL-001", NOV, "rid"));
    }
}
