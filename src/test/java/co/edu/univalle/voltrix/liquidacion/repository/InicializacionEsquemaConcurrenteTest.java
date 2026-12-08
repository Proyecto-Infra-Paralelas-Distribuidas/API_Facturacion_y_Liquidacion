package co.edu.univalle.voltrix.liquidacion.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.edu.univalle.voltrix.liquidacion.Application;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Reproduce el incidente de Floci EKS: varias réplicas de la API arrancan AL MISMO TIEMPO contra la misma
 * base PostgreSQL. Cada "réplica" es un contexto completo de Spring Boot (misma configuración que la imagen),
 * así que se prueba exactamente el arranque real: Hikari + Flyway + application.properties.
 *
 * <p>Con el inicializador anterior (spring.sql.init.mode=always + schema.sql) este escenario fallaba de forma
 * intermitente con {@code duplicate key value violates unique constraint "pg_type_typname_nsp_index"}.
 *
 * <p>Necesita Docker (Testcontainers). Si no hay Docker la clase se omite; en GitHub Actions sí se ejecuta.
 */
@Testcontainers(disabledWithoutDocker = true)
class InicializacionEsquemaConcurrenteTest {

    private static final int REPLICAS = 3;
    private static final int RONDAS_BASE_VACIA = 3;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Esquema creado por la versión 1.1.0 (schema.sql), para simular las bases que ya existen en EC2 y Floci. */
    private static final String ESQUEMA_ANTERIOR = """
            CREATE TABLE IF NOT EXISTS liquidacion (
                id                    VARCHAR(64)   PRIMARY KEY,
                periodo               VARCHAR(7)    NOT NULL,
                planta_id             VARCHAR(64)   NOT NULL,
                cliente_id            VARCHAR(64),
                energia_entregada_kwh NUMERIC(14,2) NOT NULL,
                tarifa_por_kwh        NUMERIC(14,2) NOT NULL,
                valor_energia         NUMERIC(16,2) NOT NULL,
                costo_mantenimiento   NUMERIC(16,2) NOT NULL,
                total                 NUMERIC(16,2) NOT NULL,
                moneda                VARCHAR(3)    NOT NULL DEFAULT 'COP',
                generado_en           TIMESTAMPTZ   NOT NULL DEFAULT now(),
                UNIQUE (periodo, planta_id)
            );
            CREATE INDEX IF NOT EXISTS idx_liquidacion_periodo ON liquidacion (periodo, planta_id);
            """;

    /**
     * En Kubernetes cada réplica es una JVM distinta. Aquí las réplicas comparten una sola JVM, y el sistema de
     * logs de Spring Boot (Logback) es global: si varios contextos lo reconfiguran a la vez lanza
     * ConcurrentModificationException. Eso no tiene que ver con la base de datos, así que en esta prueba Spring
     * no reconfigura los logs (Logback se inicializa una sola vez, por su cuenta). El arranque de Hikari y
     * Flyway, que es lo que se prueba, no cambia.
     */
    private static final String PROPIEDAD_LOGS = "org.springframework.boot.logging.LoggingSystem";
    private static String logsAnterior;

    @BeforeAll
    static void desactivarReconfiguracionDeLogs() {
        logsAnterior = System.getProperty(PROPIEDAD_LOGS);
        System.setProperty(PROPIEDAD_LOGS, "none");
    }

    @AfterAll
    static void restaurarLogs() {
        if (logsAnterior == null) {
            System.clearProperty(PROPIEDAD_LOGS);
        } else {
            System.setProperty(PROPIEDAD_LOGS, logsAnterior);
        }
    }

    @Test
    void variasReplicasSimultaneasSobreBaseVaciaCreanElEsquemaUnaSolaVez() throws Exception {
        for (int ronda = 1; ronda <= RONDAS_BASE_VACIA; ronda++) {
            String base = crearBase("vacia_" + ronda);

            arrancarReplicasALaVez(base);

            assertTrue(existeTabla(base, "liquidacion"), "la tabla liquidacion debe existir (ronda " + ronda + ")");
            assertEquals(1, contar(base, "SELECT COUNT(*) FROM flyway_schema_history "
                    + "WHERE version = '1' AND success"), "V1 debe aplicarse exactamente una vez (ronda " + ronda + ")");
            assertEquals(0, contar(base, "SELECT COUNT(*) FROM flyway_schema_history WHERE NOT success"),
                    "no debe quedar ninguna migración fallida (ronda " + ronda + ")");
        }
    }

    @Test
    void baseExistenteSinHistorialConservaSusDatos() throws Exception {
        String base = crearBase("existente");
        ejecutar(base, ESQUEMA_ANTERIOR);
        ejecutar(base, """
                INSERT INTO liquidacion (id, periodo, planta_id, energia_entregada_kwh, tarifa_por_kwh,
                                         valor_energia, costo_mantenimiento, total)
                VALUES ('LIQ-2026-11-PL-001', '2026-11', 'PL-001', 1000.00, 450.00, 450000.00, 50000.00, 400000.00)
                """);

        arrancarReplicasALaVez(base);

        assertEquals(1, contar(base, "SELECT COUNT(*) FROM liquidacion"), "la fila existente debe conservarse");
        assertEquals(0, new BigDecimal("400000.00").compareTo(
                        valorDecimal(base, "SELECT total FROM liquidacion WHERE id = 'LIQ-2026-11-PL-001'")),
                "el total de la fila existente no debe cambiar");
        assertEquals(1, contar(base, "SELECT COUNT(*) FROM flyway_schema_history WHERE type = 'BASELINE'"),
                "debe registrarse una sola línea base");
        assertEquals(1, contar(base, "SELECT COUNT(*) FROM flyway_schema_history "
                + "WHERE version = '1' AND success"), "V1 debe quedar registrada una vez");
    }

    @Test
    void reiniciarUnaReplicaConElEsquemaYaMigradoNoVuelveAMigrar() throws Exception {
        String base = crearBase("reinicio");
        arrancarReplicasALaVez(base);
        int antes = contar(base, "SELECT COUNT(*) FROM flyway_schema_history");

        arrancarReplicasALaVez(base);

        assertEquals(antes, contar(base, "SELECT COUNT(*) FROM flyway_schema_history"),
                "un segundo arranque no debe agregar migraciones");
    }

    // ---------------------------------------------------------------------------------------------------

    /** Arranca {@link #REPLICAS} contextos de Spring a la vez (como dos pods del Deployment) y los cierra. */
    private static void arrancarReplicasALaVez(String base) throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(REPLICAS);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<ConfigurableApplicationContext>> replicas = new ArrayList<>();
        try {
            for (int i = 0; i < REPLICAS; i++) {
                replicas.add(hilos.submit(() -> {
                    salida.await();
                    // Se pasan como argumentos de línea de comandos (igual que en el contenedor) porque tienen
                    // prioridad sobre application.properties. Con .properties(...) serían "propiedades por
                    // defecto" y application.properties las taparía (DB_URL -> localhost:5432).
                    return new SpringApplicationBuilder(Application.class)
                            .run("--server.port=0",
                                    "--spring.datasource.url=" + urlJdbc(base),
                                    "--spring.datasource.username=" + POSTGRES.getUsername(),
                                    "--spring.datasource.password=" + POSTGRES.getPassword(),
                                    "--app.url-reportes=",
                                    "--app.url-mantenimiento=");
                }));
            }
            salida.countDown();   // todas las réplicas arrancan en el mismo instante
            List<Throwable> errores = new ArrayList<>();
            for (Future<ConfigurableApplicationContext> replica : replicas) {
                try {
                    replica.get(120, TimeUnit.SECONDS).close();
                } catch (Exception e) {
                    errores.add(e);
                }
            }
            if (!errores.isEmpty()) {
                AssertionError fallo = new AssertionError(errores.size() + " de " + REPLICAS
                        + " réplicas no arrancaron sobre la base " + base + ". Causa: " + causaRaiz(errores.get(0)));
                errores.forEach(fallo::addSuppressed);
                throw fallo;
            }
        } finally {
            hilos.shutdownNow();
        }
    }

    private static String causaRaiz(Throwable e) {
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
        }
        return raiz.getClass().getSimpleName() + ": " + raiz.getMessage();
    }

    private static String crearBase(String nombre) throws SQLException {
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + nombre);
        }
        return nombre;
    }

    private static String urlJdbc(String base) {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + base;
    }

    private static Connection conectar(String base) throws SQLException {
        return DriverManager.getConnection(urlJdbc(base), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void ejecutar(String base, String sql) throws SQLException {
        try (Connection c = conectar(base); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static int contar(String base, String sql) throws SQLException {
        try (Connection c = conectar(base); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static BigDecimal valorDecimal(String base, String sql) throws SQLException {
        try (Connection c = conectar(base); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getBigDecimal(1);
        }
    }

    private static boolean existeTabla(String base, String tabla) throws SQLException {
        return contar(base, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public' "
                + "AND table_name = '" + tabla + "'") == 1;
    }
}