package co.edu.univalle.voltrix.liquidacion.client;

import co.edu.univalle.voltrix.liquidacion.exception.DependenciaException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.StringJoiner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cliente HTTP común para llamar a los servicios de otros equipos.
 *
 * <ul>
 *   <li>Envía {@code X-Equipo-Consumidor: equipo-7} (convención común; el proveedor lo registra en sus logs).</li>
 *   <li>Tiempo de espera acotado: una dependencia lenta no deja hilos bloqueados indefinidamente.</li>
 *   <li>Ante 429 respeta {@code Retry-After} y reintenta hasta 2 veces (máximo 5 s de espera por intento).</li>
 *   <li>Cualquier otro error se convierte en {@link DependenciaException} (502 DEPENDENCIA_FALLIDA).</li>
 *   <li>Deja una línea JSON por llamada, con el {@code X-Request-Id} que devolvió el proveedor y el hilo que
 *       la hizo: sirve como evidencia de consumo real y del paralelismo.</li>
 * </ul>
 *
 * Usa {@link java.net.http.HttpClient} del JDK, que es seguro para usarse desde varios hilos a la vez.
 */
public class ClienteHttp {

    public static final String EQUIPO_PROPIO = "equipo-7";

    private static final Logger LOG = LoggerFactory.getLogger("dependencias");
    private static final int MAX_REINTENTOS_429 = 2;
    private static final int MAX_ESPERA_SEG = 5;

    private final String equipo;
    private final String servicio;
    private final String variableUrl;
    private final String urlBase;
    private final Duration timeout;
    private final HttpClient http;
    private final ObjectMapper json;

    public ClienteHttp(String equipo, String servicio, String variableUrl, String urlBase, Duration timeout) {
        this.equipo = equipo;
        this.servicio = servicio;
        this.variableUrl = variableUrl;
        this.urlBase = urlBase == null ? "" : urlBase.trim().replaceAll("/+$", "");
        this.timeout = timeout;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout.compareTo(Duration.ofSeconds(3)) < 0 ? timeout : Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        // Los valores en COP y kWh se leen como BigDecimal, sin pasar por double.
        this.json = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    public String equipo() {
        return equipo;
    }

    public String servicio() {
        return servicio;
    }

    /** GET con parámetros de consulta; devuelve el cuerpo JSON de una respuesta 200. */
    public JsonNode get(String ruta, Map<String, String> parametros, String requestId) {
        if (urlBase.isEmpty()) {
            throw falla("la URL no está configurada (variable " + variableUrl + ")", null);
        }
        String query = codificar(parametros);
        String descripcion = "GET " + ruta + (query.isEmpty() ? "" : "?" + query);
        HttpRequest peticion;
        try {
            peticion = HttpRequest.newBuilder(URI.create(urlBase + ruta + (query.isEmpty() ? "" : "?" + query)))
                    .timeout(timeout)
                    .header("Accept", "application/json")
                    .header("X-Equipo-Consumidor", EQUIPO_PROPIO)
                    .GET()
                    .build();
        } catch (IllegalArgumentException e) {
            throw falla("la URL configurada en " + variableUrl + " no es válida", e);
        }

        for (int intento = 1; ; intento++) {
            long inicio = System.nanoTime();
            HttpResponse<String> respuesta;
            try {
                respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (HttpTimeoutException e) {
                registrar(requestId, ruta, query, 0, "", intento, inicio);
                throw falla(descripcion + " no respondió en " + timeout.toMillis() + " ms", e);
            } catch (IOException e) {
                registrar(requestId, ruta, query, 0, "", intento, inicio);
                throw falla(descripcion + " no se pudo conectar (" + e.getClass().getSimpleName() + ")", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw falla(descripcion + " se interrumpió", e);
            }

            int estado = respuesta.statusCode();
            registrar(requestId, ruta, query, estado,
                    respuesta.headers().firstValue("X-Request-Id").orElse(""), intento, inicio);

            if (estado == 200) {
                try {
                    return json.readTree(respuesta.body());
                } catch (JsonProcessingException e) {
                    throw falla(descripcion + " devolvió un JSON inválido", e);
                }
            }
            if (estado == 429 && intento <= MAX_REINTENTOS_429) {
                esperar(segundosRetryAfter(respuesta), descripcion);
                continue;
            }
            throw falla(descripcion + " respondió " + estado + codigoError(respuesta.body()), null);
        }
    }

    DependenciaException falla(String problema, Throwable causa) {
        return new DependenciaException(equipo, servicio, problema, causa);
    }

    private void registrar(String requestId, String ruta, String query, int estado, String requestIdProveedor,
                           int intento, long inicioNanos) {
        long duracionMs = (System.nanoTime() - inicioNanos) / 1_000_000;
        LOG.info("{\"evento\":\"llamada_dependencia\",\"requestId\":\"{}\",\"proveedor\":\"{}\",\"metodo\":\"GET\","
                        + "\"ruta\":\"{}\",\"query\":\"{}\",\"estado\":{},\"requestIdProveedor\":\"{}\","
                        + "\"intento\":{},\"duracionMs\":{},\"hilo\":\"{}\"}",
                limpiar(requestId), equipo, limpiar(ruta), limpiar(query), estado, limpiar(requestIdProveedor),
                intento, duracionMs, limpiar(Thread.currentThread().getName()));
    }

    private void esperar(int segundos, String descripcion) {
        try {
            Thread.sleep(segundos * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw falla(descripcion + " se interrumpió mientras esperaba Retry-After", e);
        }
    }

    private static int segundosRetryAfter(HttpResponse<?> respuesta) {
        try {
            int seg = Integer.parseInt(respuesta.headers().firstValue("Retry-After").orElse("1").trim());
            return Math.max(1, Math.min(seg, MAX_ESPERA_SEG));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** Si el proveedor respondió con el esquema de error común, agrega su código al mensaje. */
    private String codigoError(String cuerpo) {
        try {
            JsonNode error = json.readTree(cuerpo);
            String codigo = error == null ? "" : error.path("codigo").asText("");
            return codigo.isEmpty() ? "" : " (" + limpiar(codigo) + ")";
        } catch (JsonProcessingException | RuntimeException e) {
            return "";
        }
    }

    private static String codificar(Map<String, String> parametros) {
        StringJoiner query = new StringJoiner("&");
        parametros.forEach((nombre, valor) -> {
            if (valor != null) {
                query.add(nombre + "=" + URLEncoder.encode(valor, StandardCharsets.UTF_8));
            }
        });
        return query.toString();
    }

    /** Evita que un valor externo rompa el formato JSON del log. */
    private static String limpiar(String valor) {
        return valor == null ? "" : valor.replaceAll("[^A-Za-z0-9_.:/=&%{}-]", "");
    }
}
