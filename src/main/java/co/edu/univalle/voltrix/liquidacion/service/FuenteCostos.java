package co.edu.univalle.voltrix.liquidacion.service;

import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import java.math.BigDecimal;

/** De dónde sale el costo de mantenimiento por planta. En producción es Mantenimiento Predictivo (Eq 6). */
public interface FuenteCostos {

    /** Suma, en COP, de los costos de las órdenes completadas de la planta en el periodo (0 si no hay). */
    BigDecimal costoMantenimiento(String plantaId, Periodo periodo, String requestId);
}
