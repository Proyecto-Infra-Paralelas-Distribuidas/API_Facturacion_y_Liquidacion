package co.edu.univalle.voltrix.liquidacion.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import co.edu.univalle.voltrix.liquidacion.model.Liquidacion;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Varias generaciones del MISMO periodo guardan a la vez (dos peticiones admitidas en una réplica, o una en
 * cada réplica). Antes del bloqueo por periodo, sus DELETE e INSERT se intercalaban y una fallaba con clave
 * duplicada en liquidacion_pkey o con un deadlock, y la API respondía 503 (cierre-infra/causa-503.md).
 *
 * <p>Usa la transacción real de Spring (el repositorio es un bean con @Transactional) y PostgreSQL real.
 * Necesita Docker; si no hay, se omite.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GuardadoConcurrenteTest {

    private static final String PERIODO = "2026-11";
    private static final int PLANTAS = 80;
    private static final int ESCRITORES = 8;
    private static final int RONDAS = 25;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registro.add("spring.datasource.username", POSTGRES::getUsername);
        registro.add("spring.datasource.password", POSTGRES::getPassword);
        registro.add("spring.datasource.hikari.maximum-pool-size", () -> String.valueOf(ESCRITORES + 2));
        registro.add("app.url-reportes", () -> "");
        registro.add("app.url-mantenimiento", () -> "");
    }

    @Autowired
    LiquidacionRepository repositorio;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void generacionesSimultaneasDelMismoPeriodoNoChocan() throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(ESCRITORES);
        try {
            for (int ronda = 1; ronda <= RONDAS; ronda++) {
                // Periodo vacío: es el caso en que nadie espera en el DELETE y los INSERT se cruzan
                jdbc.update("DELETE FROM liquidacion WHERE periodo = ?", PERIODO);

                CountDownLatch salida = new CountDownLatch(1);
                List<Future<?>> escrituras = new ArrayList<>();
                for (int e = 0; e < ESCRITORES; e++) {
                    BigDecimal total = BigDecimal.valueOf(1000L * (e + 1));
                    escrituras.add(hilos.submit(() -> {
                        salida.await();
                        repositorio.guardar(PERIODO, filas(total), true);
                        return null;
                    }));
                }
                salida.countDown();
                for (Future<?> escritura : escrituras) {
                    escritura.get(60, TimeUnit.SECONDS);   // si alguna falló, lanza su excepción aquí
                }

                assertEquals(PLANTAS, repositorio.contar(PERIODO, null),
                        "deben quedar exactamente las plantas de una generación (ronda " + ronda + ")");
                Integer distintos = jdbc.queryForObject(
                        "SELECT COUNT(DISTINCT total) FROM liquidacion WHERE periodo = ?", Integer.class, PERIODO);
                assertEquals(1, distintos,
                        "el periodo debe quedar completo de UNA sola generación, sin mezclar (ronda " + ronda + ")");
            }
        } finally {
            hilos.shutdownNow();
        }
    }

    private static List<Liquidacion> filas(BigDecimal total) {
        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);
        List<Liquidacion> filas = new ArrayList<>();
        for (int i = 1; i <= PLANTAS; i++) {
            String planta = String.format("PL-%03d", i);
            filas.add(new Liquidacion("LIQ-" + PERIODO + "-" + planta, PERIODO, planta, null,
                    BigDecimal.ONE, new BigDecimal("450.00"), new BigDecimal("450.00"), BigDecimal.ZERO,
                    total, "COP", ahora));
        }
        return filas;
    }
}
