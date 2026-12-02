package co.edu.univalle.voltrix.liquidacion.client;

import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import co.edu.univalle.voltrix.liquidacion.service.FuenteEnergia;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Cliente de Reportes de Generación (Equipo 4): {@code GET /reportes/generacion}.
 *
 * <p>Según su contrato: sin {@code activoId} los agregados son por planta; {@code desde} es inclusivo y
 * {@code hasta} exclusivo; si no hay coincidencias responde 200 con una página vacía; los agregados solo
 * existen si el Equipo 4 ejecutó antes su {@code POST /reportes/generar}.
 *
 * <p>Se pide {@code granularidad=mes}. Si el Equipo 4 no generó agregados mensuales, se intenta con
 * {@code granularidad=dia} y se suman los días del mes (el rango es el mismo, así que no hay doble conteo).
 */
public class ClienteReportes implements FuenteEnergia {

    static final String RUTA = "/reportes/generacion";
    private static final List<String> GRANULARIDADES = List.of("mes", "dia");
    private static final int LIMITE = 200;          // máximo que admite su contrato
    private static final int MAX_PAGINAS = 50;      // protección ante una paginación que no termina

    private final ClienteHttp http;

    public ClienteReportes(String urlBase, Duration timeout) {
        this.http = new ClienteHttp("equipo-4", "Reportes de Generación", "URL_REPORTES", urlBase, timeout);
    }

    @Override
    public List<String> plantasConDatos(Periodo periodo, String requestId) {
        for (String granularidad : GRANULARIDADES) {
            TreeSet<String> plantas = new TreeSet<>();
            for (JsonNode agregado : recorrer(null, granularidad, periodo, requestId)) {
                if (esDePlanta(agregado) && agregado.hasNonNull("plantaId")) {
                    plantas.add(agregado.get("plantaId").asText());
                }
            }
            if (!plantas.isEmpty()) {
                return List.copyOf(plantas);
            }
        }
        return List.of();
    }

    @Override
    public Optional<BigDecimal> energiaEntregadaKwh(String plantaId, Periodo periodo, String requestId) {
        for (String granularidad : GRANULARIDADES) {
            BigDecimal suma = BigDecimal.ZERO;
            int encontrados = 0;
            for (JsonNode agregado : recorrer(plantaId, granularidad, periodo, requestId)) {
                if (!esDePlanta(agregado) || !plantaId.equals(agregado.path("plantaId").asText())) {
                    continue;
                }
                JsonNode energia = agregado.get("energiaKwh");
                if (energia == null || !energia.isNumber()) {
                    throw http.falla("GET " + RUTA + " devolvió un agregado sin energiaKwh numérico", null);
                }
                suma = suma.add(energia.decimalValue());
                encontrados++;
            }
            if (encontrados > 0) {
                return Optional.of(suma);
            }
        }
        return Optional.empty();
    }

    /** Recorre todas las páginas de agregados del periodo (por lo general cabe en una sola). */
    private List<JsonNode> recorrer(String plantaId, String granularidad, Periodo periodo, String requestId) {
        List<JsonNode> agregados = new ArrayList<>();
        int offset = 0;
        for (int pagina = 0; pagina < MAX_PAGINAS; pagina++) {
            Map<String, String> parametros = new LinkedHashMap<>();
            parametros.put("plantaId", plantaId);
            parametros.put("granularidad", granularidad);
            parametros.put("desde", periodo.desde());
            parametros.put("hasta", periodo.hastaExclusivo());
            parametros.put("limit", String.valueOf(LIMITE));
            parametros.put("offset", String.valueOf(offset));

            JsonNode respuesta = http.get(RUTA, parametros, requestId);
            JsonNode datos = respuesta.path("datos");
            if (!datos.isArray()) {
                throw http.falla("GET " + RUTA + " devolvió una página sin el arreglo datos", null);
            }
            datos.forEach(agregados::add);
            offset += datos.size();
            if (datos.isEmpty() || offset >= respuesta.path("total").asInt(0)) {
                break;
            }
        }
        return agregados;
    }

    /** Agregado de toda la planta (no de un activo). */
    private static boolean esDePlanta(JsonNode agregado) {
        return !agregado.hasNonNull("activoId");
    }
}
