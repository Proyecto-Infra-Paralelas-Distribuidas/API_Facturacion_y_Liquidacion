package co.edu.univalle.voltrix.liquidacion.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.edu.univalle.voltrix.liquidacion.exception.DependenciaException;
import co.edu.univalle.voltrix.liquidacion.model.Liquidacion;
import co.edu.univalle.voltrix.liquidacion.model.Periodo;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

class MotorLiquidacionTest {

    private static final Periodo NOV = Periodo.de("2026-11");

    /** Dependencias falsas con latencia, que registran qué hilos las llamaron. */
    static final class Fuentes implements FuenteEnergia, FuenteCostos {
        final Map<String, BigDecimal> energia;
        final Map<String, BigDecimal> costos;
        final long latenciaMs;
        final Set<String> hilos = ConcurrentHashMap.newKeySet();
        String plantaQueFalla;

        Fuentes(Map<String, BigDecimal> energia, Map<String, BigDecimal> costos, long latenciaMs) {
            this.energia = energia;
            this.costos = costos;
            this.latenciaMs = latenciaMs;
        }

        @Override
        public List<String> plantasConDatos(Periodo periodo, String requestId) {
            return energia.keySet().stream().sorted().toList();
        }

        @Override
        public Optional<BigDecimal> energiaEntregadaKwh(String plantaId, Periodo periodo, String requestId) {
            dormir();
            return Optional.ofNullable(energia.get(plantaId));
        }

        @Override
        public BigDecimal costoMantenimiento(String plantaId, Periodo periodo, String requestId) {
            dormir();
            if (plantaId.equals(plantaQueFalla)) {
                throw new DependenciaException("equipo-6", "Mantenimiento Predictivo",
                        "GET /mantenimiento/ordenes?plantaId=" + plantaId + " respondió 503");
            }
            return costos.getOrDefault(plantaId, BigDecimal.ZERO);
        }

        private void dormir() {
            hilos.add(Thread.currentThread().getName());
            if (latenciaMs > 0) {
                try {
                    Thread.sleep(latenciaMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    private static Fuentes plantas(int n, long latenciaMs) {
        Map<String, BigDecimal> energia = new ConcurrentHashMap<>();
        Map<String, BigDecimal> costos = new ConcurrentHashMap<>();
        for (int i = 1; i <= n; i++) {
            String id = String.format("PL-%03d", i);
            energia.put(id, new BigDecimal("1000.25").add(BigDecimal.valueOf(i * 37L)));
            costos.put(id, BigDecimal.valueOf((i % 5) * 120_000L));
        }
        return new Fuentes(energia, costos, latenciaMs);
    }

    @Test
    void calculaConLosValoresDelContrato() {
        Fuentes f = new Fuentes(
                Map.of("PL-001", new BigDecimal("12450.50"), "PL-002", new BigDecimal("8300")),
                Map.of("PL-001", new BigDecimal("360000"), "PL-002", new BigDecimal("650000")), 0);
        MotorLiquidacion motor = new MotorLiquidacion(f, f, new BigDecimal("450"));

        MotorLiquidacion.Resultado r = motor.liquidar(NOV, null, MotorLiquidacion.Modo.PARALELO, 4, "t");

        assertEquals(2, r.liquidaciones().size());
        Liquidacion pl1 = r.liquidaciones().get(0);
        assertEquals("LIQ-2026-11-PL-001", pl1.id());
        assertEquals(new BigDecimal("5602725.00"), pl1.valorEnergia());
        assertEquals(new BigDecimal("5242725.00"), pl1.total());
        assertEquals(new BigDecimal("3085000.00"), r.liquidaciones().get(1).total());
        assertEquals(new BigDecimal("8327725.00"), r.totalConsolidado());
        assertTrue(r.advertencias().isEmpty());
    }

    @Test
    void secuencialYParaleloDanExactamenteElMismoResultado() {
        Fuentes f = plantas(40, 0);
        MotorLiquidacion motor = new MotorLiquidacion(f, f, new BigDecimal("450"));

        MotorLiquidacion.Resultado sec = motor.liquidar(NOV, null, MotorLiquidacion.Modo.SECUENCIAL, 1, "t");
        for (int workers : new int[] {2, 3, 8, 64}) {
            MotorLiquidacion.Resultado par = motor.liquidar(NOV, null, MotorLiquidacion.Modo.PARALELO, workers, "t");
            assertEquals(sec.totalConsolidado(), par.totalConsolidado());
            List<String> idsSec = new ArrayList<>();
            sec.liquidaciones().forEach(l -> idsSec.add(l.id() + "=" + l.total()));
            List<String> idsPar = new ArrayList<>();
            par.liquidaciones().forEach(l -> idsPar.add(l.id() + "=" + l.total()));
            assertEquals(idsSec, idsPar, "mismo orden y mismos totales con " + workers + " workers");
        }
    }

    @Test
    void elModoParaleloUsaVariosHilosYReduceElTiempo() {
        Fuentes secF = plantas(16, 25);
        long t0 = System.nanoTime();
        MotorLiquidacion.Resultado sec = new MotorLiquidacion(secF, secF, new BigDecimal("450"))
                .liquidar(NOV, null, MotorLiquidacion.Modo.SECUENCIAL, 1, "t");
        long secMs = (System.nanoTime() - t0) / 1_000_000;

        Fuentes parF = plantas(16, 25);
        long t1 = System.nanoTime();
        MotorLiquidacion.Resultado par = new MotorLiquidacion(parF, parF, new BigDecimal("450"))
                .liquidar(NOV, null, MotorLiquidacion.Modo.PARALELO, 8, "t");
        long parMs = (System.nanoTime() - t1) / 1_000_000;

        assertEquals(1, sec.hilos());
        assertEquals(1, secF.hilos.size(), "en secuencial todo corre en el hilo de la prueba");
        assertEquals(8, par.hilos());
        assertEquals(8, parF.hilos.size(), "en paralelo se usan los 8 hilos del pool");
        // 16 plantas × 2 llamadas × 25 ms ≈ 800 ms en secuencial; con 8 hilos ≈ 100 ms. Margen amplio.
        assertTrue(parMs * 2 < secMs, "paralelo=" + parMs + " ms, secuencial=" + secMs + " ms");
    }

    @Test
    void plantaSinDatosQuedaComoAdvertenciaYNoSeLiquida() {
        Fuentes f = plantas(3, 0);
        MotorLiquidacion motor = new MotorLiquidacion(f, f, new BigDecimal("450"));

        MotorLiquidacion.Resultado r = motor.liquidar(NOV, List.of("PL-002", "PL-999", "PL-001"),
                MotorLiquidacion.Modo.PARALELO, 4, "t");

        assertEquals(2, r.liquidaciones().size());
        assertEquals("PL-001", r.liquidaciones().get(0).plantaId(), "se liquidan en orden de planta");
        assertEquals(1, r.advertencias().size());
        assertEquals("PL-999", r.advertencias().get(0).plantaId());
        assertEquals(3, r.tareas());
    }

    @Test
    void periodoSinDatosDevuelveAdvertenciaGeneral() {
        Fuentes f = new Fuentes(Map.of(), Map.of(), 0);
        MotorLiquidacion.Resultado r = new MotorLiquidacion(f, f, new BigDecimal("450"))
                .liquidar(NOV, null, MotorLiquidacion.Modo.PARALELO, 4, "t");

        assertEquals(0, r.liquidaciones().size());
        assertEquals(0, r.tareas());
        assertEquals(1, r.advertencias().size());
        assertNull(r.advertencias().get(0).plantaId());
        assertEquals(new BigDecimal("0.00"), r.totalConsolidado());
    }

    @Test
    void unaDependenciaFallidaSePropagaEnAmbosModos() {
        Fuentes f = plantas(10, 5);
        f.plantaQueFalla = "PL-007";
        MotorLiquidacion motor = new MotorLiquidacion(f, f, new BigDecimal("450"));

        DependenciaException sec = assertThrows(DependenciaException.class,
                () -> motor.liquidar(NOV, null, MotorLiquidacion.Modo.SECUENCIAL, 1, "t"));
        DependenciaException par = assertThrows(DependenciaException.class,
                () -> motor.liquidar(NOV, null, MotorLiquidacion.Modo.PARALELO, 4, "t"));
        assertEquals("equipo-6", sec.equipo());
        assertEquals("equipo-6", par.equipo());
    }

    @Test
    void redondeaADosDecimalesConHalfEven() {
        Fuentes f = new Fuentes(Map.of("PL-001", new BigDecimal("100.125")), Map.of("PL-001", new BigDecimal("0.005")), 0);
        Liquidacion l = new MotorLiquidacion(f, f, new BigDecimal("450"))
                .liquidar(NOV, null, MotorLiquidacion.Modo.SECUENCIAL, 1, "t").liquidaciones().get(0);
        assertEquals(new BigDecimal("100.12"), l.energiaEntregadaKwh());
        assertEquals(new BigDecimal("45054.00"), l.valorEnergia());
        assertEquals(new BigDecimal("0.00"), l.costoMantenimiento());
        assertEquals(new BigDecimal("45054.00"), l.total());
    }
}
