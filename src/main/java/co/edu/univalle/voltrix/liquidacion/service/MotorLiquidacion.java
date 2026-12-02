package co.edu.univalle.voltrix.liquidacion.service;

import co.edu.univalle.voltrix.liquidacion.model.Advertencia;
import co.edu.univalle.voltrix.liquidacion.model.Liquidacion;
import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Liquidación del periodo con DESCOMPOSICIÓN DE TAREAS (técnica exigida al Equipo 7).
 *
 * <p>Cada planta es una tarea independiente: consulta su energía (Eq 4), consulta su costo de
 * mantenimiento (Eq 6) y calcula {@code total = energía × tarifa − costo}. Ninguna tarea lee ni escribe
 * datos de otra, así que no hay estado compartido ni necesidad de locks.
 *
 * <ul>
 *   <li><b>Secuencial (línea base):</b> las tareas se ejecutan una tras otra en el hilo de la petición.</li>
 *   <li><b>Paralelo:</b> las mismas tareas se reparten en un pool fijo de {@code workers} hilos.</li>
 * </ul>
 *
 * Ambos modos ejecutan exactamente el mismo método {@link #liquidarPlanta}; solo cambia cómo se planifican
 * las tareas. Al final, los resultados se combinan en el hilo de la petición, en orden de planta, sumando
 * con {@link BigDecimal}: el total consolidado es idéntico en los dos modos (se verifica en las pruebas
 * y en el benchmark).
 */
public class MotorLiquidacion {

    public static final String MONEDA = "COP";

    public enum Modo {
        SECUENCIAL("secuencial"), PARALELO("paralelo");

        private final String texto;

        Modo(String texto) {
            this.texto = texto;
        }

        public String texto() {
            return texto;
        }

        public static Modo de(String texto) {
            for (Modo m : values()) {
                if (m.texto.equals(texto)) {
                    return m;
                }
            }
            throw new IllegalArgumentException("modo desconocido: " + texto);
        }
    }

    /** Resultado combinado del periodo. {@code hilos} es el número real de hilos usados. */
    public record Resultado(List<Liquidacion> liquidaciones, List<Advertencia> advertencias,
                            BigDecimal totalConsolidado, int tareas, int hilos) {
    }

    /** Resultado de una tarea: o una liquidación, o una advertencia (planta sin datos). */
    record ResultadoPlanta(String plantaId, Liquidacion liquidacion, String advertencia) {
    }

    private static final AtomicInteger SECUENCIA_POOLS = new AtomicInteger();

    private final FuenteEnergia energia;
    private final FuenteCostos costos;
    private final BigDecimal tarifaPorKwh;

    public MotorLiquidacion(FuenteEnergia energia, FuenteCostos costos, BigDecimal tarifaPorKwh) {
        this.energia = energia;
        this.costos = costos;
        this.tarifaPorKwh = tarifaPorKwh.setScale(2, RoundingMode.HALF_EVEN);
    }

    public Resultado liquidar(Periodo periodo, List<String> plantaIds, Modo modo, int workers, String requestId) {
        boolean todasLasPlantas = plantaIds == null || plantaIds.isEmpty();
        List<String> plantas = todasLasPlantas
                ? energia.plantasConDatos(periodo, requestId)
                : plantaIds.stream().distinct().sorted().toList();
        OffsetDateTime generadoEn = OffsetDateTime.now(Periodo.ZONA).truncatedTo(ChronoUnit.SECONDS);

        List<ResultadoPlanta> resultados;
        int hilos;
        if (modo == Modo.SECUENCIAL) {
            hilos = 1;
            resultados = new ArrayList<>(plantas.size());
            for (String plantaId : plantas) {
                resultados.add(liquidarPlanta(plantaId, periodo, generadoEn, requestId));
            }
        } else {
            hilos = Math.max(1, Math.min(workers, plantas.size()));
            resultados = ejecutarEnParalelo(plantas, periodo, generadoEn, requestId, hilos);
        }

        // Combinación (fase "reduce"): en el hilo de la petición, en orden de planta.
        List<Liquidacion> liquidaciones = new ArrayList<>();
        List<Advertencia> advertencias = new ArrayList<>();
        BigDecimal totalConsolidado = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN);
        for (ResultadoPlanta r : resultados) {
            if (r.liquidacion() != null) {
                liquidaciones.add(r.liquidacion());
                totalConsolidado = totalConsolidado.add(r.liquidacion().total());
            } else {
                advertencias.add(new Advertencia(r.plantaId(), r.advertencia()));
            }
        }
        if (todasLasPlantas && plantas.isEmpty()) {
            advertencias.add(new Advertencia(null, "Reportes de Generación no tiene agregados del periodo "
                    + periodo.texto() + "; no se generó ninguna liquidación."));
        }
        return new Resultado(List.copyOf(liquidaciones), List.copyOf(advertencias), totalConsolidado,
                plantas.size(), hilos);
    }

    /**
     * Reparte una tarea por planta en un pool fijo. Se recogen en orden de terminación para fallar rápido:
     * si una dependencia falla en cualquier tarea, se cancelan las demás y se propaga el error (502).
     */
    private List<ResultadoPlanta> ejecutarEnParalelo(List<String> plantas, Periodo periodo,
                                                     OffsetDateTime generadoEn, String requestId, int hilos) {
        ResultadoPlanta[] porPosicion = new ResultadoPlanta[plantas.size()];
        ExecutorService pool = Executors.newFixedThreadPool(hilos, fabricaDeHilos());
        try {
            CompletionService<Integer> terminadas = new ExecutorCompletionService<>(pool);
            for (int i = 0; i < plantas.size(); i++) {
                final int posicion = i;
                terminadas.submit(() -> {
                    porPosicion[posicion] = liquidarPlanta(plantas.get(posicion), periodo, generadoEn, requestId);
                    return posicion;
                });
            }
            for (int i = 0; i < plantas.size(); i++) {
                Future<Integer> lista = terminadas.take();
                try {
                    lista.get();
                } catch (ExecutionException e) {
                    throw relanzable(e.getCause());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La liquidación en paralelo fue interrumpida.", e);
        } finally {
            pool.shutdownNow();
        }
        // take() + get() establecen la relación happens-before: las escrituras de los workers son visibles aquí.
        return Arrays.asList(porPosicion);
    }

    /** La tarea independiente de una planta. Es el mismo código en modo secuencial y paralelo. */
    ResultadoPlanta liquidarPlanta(String plantaId, Periodo periodo, OffsetDateTime generadoEn, String requestId) {
        Optional<BigDecimal> energiaKwh = energia.energiaEntregadaKwh(plantaId, periodo, requestId);
        if (energiaKwh.isEmpty()) {
            return new ResultadoPlanta(plantaId, null,
                    "Reportes de Generación no tiene agregados de la planta en el periodo; no se liquidó.");
        }
        BigDecimal costo = costos.costoMantenimiento(plantaId, periodo, requestId);
        return new ResultadoPlanta(plantaId, calcular(plantaId, periodo, energiaKwh.get(), costo, generadoEn), null);
    }

    /** total = energiaEntregadaKwh × tarifaPorKwh − costoMantenimiento, con 2 decimales (HALF_EVEN). */
    Liquidacion calcular(String plantaId, Periodo periodo, BigDecimal energiaKwh, BigDecimal costo,
                         OffsetDateTime generadoEn) {
        BigDecimal energia2 = energiaKwh.setScale(2, RoundingMode.HALF_EVEN);
        BigDecimal valorEnergia = energia2.multiply(tarifaPorKwh).setScale(2, RoundingMode.HALF_EVEN);
        BigDecimal costo2 = costo.setScale(2, RoundingMode.HALF_EVEN);
        return new Liquidacion("LIQ-" + periodo.texto() + "-" + plantaId, periodo.texto(), plantaId, null,
                energia2, tarifaPorKwh, valorEnergia, costo2, valorEnergia.subtract(costo2), MONEDA, generadoEn);
    }

    private static ThreadFactory fabricaDeHilos() {
        int pool = SECUENCIA_POOLS.incrementAndGet();
        AtomicInteger numero = new AtomicInteger();
        return tarea -> {
            Thread hilo = new Thread(tarea, "liq-p" + pool + "-w" + numero.incrementAndGet());
            hilo.setDaemon(true);
            return hilo;
        };
    }

    private static RuntimeException relanzable(Throwable causa) {
        if (causa instanceof RuntimeException r) {
            return r;
        }
        if (causa instanceof Error e) {
            throw e;
        }
        return new IllegalStateException(causa);
    }
}
