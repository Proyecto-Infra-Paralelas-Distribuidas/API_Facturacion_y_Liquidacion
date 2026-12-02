package co.edu.univalle.voltrix.liquidacion.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Respuesta de POST /liquidaciones/generar.
 * {@code advertencias} solo aparece si alguna planta no se pudo liquidar (por ejemplo, sin datos en Reportes).
 */
public record ResultadoLiquidacion(
        String periodo,
        int generados,
        BigDecimal totalConsolidado,
        String moneda,
        MetricasProcesamiento metricas,
        List<Advertencia> advertencias) {
}
