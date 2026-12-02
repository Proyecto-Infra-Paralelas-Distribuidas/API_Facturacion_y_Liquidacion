package co.edu.univalle.voltrix.liquidacion.config;

import co.edu.univalle.voltrix.liquidacion.client.ClienteMantenimiento;
import co.edu.univalle.voltrix.liquidacion.client.ClienteReportes;
import co.edu.univalle.voltrix.liquidacion.service.FuenteCostos;
import co.edu.univalle.voltrix.liquidacion.service.FuenteEnergia;
import co.edu.univalle.voltrix.liquidacion.service.MotorLiquidacion;
import java.math.BigDecimal;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Las URL de los otros equipos llegan por configuración (variables de entorno), nunca en el código. */
@Configuration
public class DependenciasConfig {

    private static final Logger LOG = LoggerFactory.getLogger(DependenciasConfig.class);

    @Bean
    public FuenteEnergia fuenteEnergia(@Value("${app.url-reportes:}") String url,
                                       @Value("${app.timeout-dependencias-ms:5000}") long timeoutMs) {
        LOG.info("Reportes de Generación (equipo-4): URL_REPORTES={}", url.isBlank() ? "(sin configurar)" : url);
        return new ClienteReportes(url, Duration.ofMillis(timeoutMs));
    }

    @Bean
    public FuenteCostos fuenteCostos(@Value("${app.url-mantenimiento:}") String url,
                                     @Value("${app.timeout-dependencias-ms:5000}") long timeoutMs) {
        LOG.info("Mantenimiento Predictivo (equipo-6): URL_MANTENIMIENTO={}", url.isBlank() ? "(sin configurar)" : url);
        return new ClienteMantenimiento(url, Duration.ofMillis(timeoutMs));
    }

    @Bean
    public MotorLiquidacion motorLiquidacion(FuenteEnergia energia, FuenteCostos costos,
                                             @Value("${app.tarifa-por-kwh:450}") BigDecimal tarifaPorKwh) {
        return new MotorLiquidacion(energia, costos, tarifaPorKwh);
    }
}
