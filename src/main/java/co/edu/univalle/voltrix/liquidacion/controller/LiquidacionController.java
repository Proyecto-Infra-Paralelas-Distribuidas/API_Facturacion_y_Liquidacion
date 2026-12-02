package co.edu.univalle.voltrix.liquidacion.controller;

import co.edu.univalle.voltrix.liquidacion.exception.ApiException;
import co.edu.univalle.voltrix.liquidacion.filter.TrazabilidadFilter;
import co.edu.univalle.voltrix.liquidacion.model.Liquidacion;
import co.edu.univalle.voltrix.liquidacion.model.MetricasProcesamiento;
import co.edu.univalle.voltrix.liquidacion.model.PaginaLiquidaciones;
import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import co.edu.univalle.voltrix.liquidacion.model.ResultadoLiquidacion;
import co.edu.univalle.voltrix.liquidacion.model.SolicitudLiquidacion;
import co.edu.univalle.voltrix.liquidacion.repository.LiquidacionRepository;
import co.edu.univalle.voltrix.liquidacion.service.MotorLiquidacion;
import co.edu.univalle.voltrix.liquidacion.validation.Validaciones;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Avance 2: la generación consulta a Reportes de Generación (Eq 4) y a Mantenimiento Predictivo (Eq 6),
 * calcula una liquidación por planta (secuencial o en paralelo) y guarda el resultado.
 */
@RestController
public class LiquidacionController {

    private static final Logger LOG = LoggerFactory.getLogger("procesamiento");

    private final LiquidacionRepository repositorio;
    private final MotorLiquidacion motor;
    private final Semaphore cupos;
    private final int workersPorDefecto;

    public LiquidacionController(LiquidacionRepository repositorio,
                                 MotorLiquidacion motor,
                                 @Value("${app.max-concurrent:2}") int maxConcurrentes,
                                 @Value("${app.workers-por-defecto:4}") int workersPorDefecto) {
        this.repositorio = repositorio;
        this.motor = motor;
        this.cupos = new Semaphore(Math.max(1, maxConcurrentes));
        this.workersPorDefecto = Math.max(1, Math.min(workersPorDefecto, 64));
    }

    @PostMapping("/liquidaciones/generar")
    public ResultadoLiquidacion generar(
            @RequestBody SolicitudLiquidacion solicitud,
            @RequestParam(name = "modo", defaultValue = "paralelo") String modo,
            @RequestParam(name = "workers", required = false) Integer workers,
            HttpServletRequest peticion) {

        if (solicitud == null) {
            throw ApiException.solicitudInvalida("solicitud", "el cuerpo es obligatorio");
        }
        Validaciones.periodo("periodo", solicitud.periodo());
        if (solicitud.plantaIds() != null) {
            for (String id : solicitud.plantaIds()) {
                Validaciones.identificador("plantaIds", id);
            }
        }
        if (!modo.equals("secuencial") && !modo.equals("paralelo")) {
            throw ApiException.solicitudInvalida("modo", "debe ser secuencial o paralelo");
        }
        if (workers != null) {
            Validaciones.rango("workers", workers, 1, 64);
        }

        // Control de carga: si ya hay MAX_CONCURRENT_JOBS generaciones en curso, se rechaza con 429.
        if (!cupos.tryAcquire()) {
            throw ApiException.sobrecarga();
        }
        try {
            String requestId = String.valueOf(peticion.getAttribute(TrazabilidadFilter.ATRIBUTO_REQUEST_ID));
            MotorLiquidacion.Modo m = MotorLiquidacion.Modo.de(modo);
            int hilosPedidos = workers != null ? workers : workersPorDefecto;

            long inicio = System.nanoTime();
            MotorLiquidacion.Resultado r = motor.liquidar(Periodo.de(solicitud.periodo()), solicitud.plantaIds(),
                    m, hilosPedidos, requestId);
            long duracionMs = (System.nanoTime() - inicio) / 1_000_000;

            // El guardado no entra en duracionMs: es idéntico en los dos modos y no forma parte de la técnica.
            boolean todasLasPlantas = solicitud.plantaIds() == null || solicitud.plantaIds().isEmpty();
            if (!(todasLasPlantas && r.tareas() == 0)) {
                repositorio.guardar(solicitud.periodo(), r.liquidaciones(), todasLasPlantas);
            }

            LOG.info("{\"evento\":\"generacion\",\"requestId\":\"{}\",\"periodo\":\"{}\",\"modo\":\"{}\","
                            + "\"workers\":{},\"plantas\":{},\"generados\":{},\"advertencias\":{},"
                            + "\"totalConsolidado\":\"{}\",\"duracionMs\":{}}",
                    requestId, solicitud.periodo(), m.texto(), r.hilos(), r.tareas(), r.liquidaciones().size(),
                    r.advertencias().size(), r.totalConsolidado().toPlainString(), duracionMs);

            return new ResultadoLiquidacion(solicitud.periodo(), r.liquidaciones().size(), r.totalConsolidado(),
                    MotorLiquidacion.MONEDA,
                    new MetricasProcesamiento(m.texto(), r.hilos(), r.tareas(), duracionMs),
                    r.advertencias().isEmpty() ? null : r.advertencias());
        } finally {
            cupos.release();
        }
    }

    @GetMapping("/liquidaciones/{periodo}")
    public PaginaLiquidaciones consultar(
            @PathVariable("periodo") String periodo,
            @RequestParam(name = "plantaId", required = false) String plantaId,
            @RequestParam(name = "limit", defaultValue = "50") int limit,
            @RequestParam(name = "offset", defaultValue = "0") int offset) {

        Validaciones.periodo("periodo", periodo);
        if (plantaId != null) {
            Validaciones.identificador("plantaId", plantaId);
        }
        Validaciones.rango("limit", limit, 1, 200);
        if (offset < 0) {
            throw ApiException.solicitudInvalida("offset", "debe ser mayor o igual a 0");
        }

        int total = repositorio.contar(periodo, plantaId);
        if (total == 0) {
            throw ApiException.noEncontrado("No hay liquidaciones generadas para el periodo " + periodo + ".");
        }
        List<Liquidacion> datos = repositorio.pagina(periodo, plantaId, limit, offset);
        return new PaginaLiquidaciones(periodo, MotorLiquidacion.MONEDA, repositorio.totalPeriodo(periodo),
                datos, total, limit, offset);
    }
}
