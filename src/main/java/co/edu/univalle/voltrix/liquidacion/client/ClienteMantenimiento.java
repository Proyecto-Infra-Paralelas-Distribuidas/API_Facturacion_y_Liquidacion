package co.edu.univalle.voltrix.liquidacion.client;

import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import co.edu.univalle.voltrix.liquidacion.service.FuenteCostos;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cliente de Mantenimiento Predictivo (Equipo 6): {@code GET /mantenimiento/ordenes}.
 *
 * <p>Su respuesta trae {@code costoTotalEstimado}: la suma de {@code costoEstimado} de TODAS las órdenes que
 * cumplen el filtro, no solo de la página. Por eso basta con {@code limit=1} y no hay que recorrer páginas.
 * El filtro {@code desde/hasta} se aplica a {@code generadoEn} (fecha de creación de la orden).
 */
public class ClienteMantenimiento implements FuenteCostos {

    static final String RUTA = "/mantenimiento/ordenes";

    private final ClienteHttp http;

    public ClienteMantenimiento(String urlBase, Duration timeout) {
        this.http = new ClienteHttp("equipo-6", "Mantenimiento Predictivo", "URL_MANTENIMIENTO", urlBase, timeout);
    }

    @Override
    public BigDecimal costoMantenimiento(String plantaId, Periodo periodo, String requestId) {
        Map<String, String> parametros = new LinkedHashMap<>();
        parametros.put("plantaId", plantaId);
        parametros.put("estado", "completada");
        parametros.put("desde", periodo.desde());
        parametros.put("hasta", periodo.hastaInclusivo());
        parametros.put("limit", "1");

        JsonNode costo = http.get(RUTA, parametros, requestId).get("costoTotalEstimado");
        if (costo == null || !costo.isNumber()) {
            throw http.falla("GET " + RUTA + " devolvió una página sin costoTotalEstimado numérico", null);
        }
        return costo.decimalValue();
    }
}
