package co.edu.univalle.voltrix.liquidacion.service;

import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** De dónde sale la energía entregada por planta. En producción es Reportes de Generación (Eq 4). */
public interface FuenteEnergia {

    /** Plantas que tienen agregados de energía en el periodo (se usa cuando no se piden plantas concretas). */
    List<String> plantasConDatos(Periodo periodo, String requestId);

    /** Energía entregada por la planta en el periodo, o vacío si no hay agregados para ella. */
    Optional<BigDecimal> energiaEntregadaKwh(String plantaId, Periodo periodo, String requestId);
}
