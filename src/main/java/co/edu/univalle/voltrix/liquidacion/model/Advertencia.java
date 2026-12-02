package co.edu.univalle.voltrix.liquidacion.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Planta que no se pudo liquidar sin que eso sea un error de la petición.
 * Ejemplo: Reportes de Generación no tiene agregados de esa planta en el periodo.
 * {@code plantaId} es nulo cuando la advertencia es de todo el periodo.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Advertencia(String plantaId, String problema) {
}
