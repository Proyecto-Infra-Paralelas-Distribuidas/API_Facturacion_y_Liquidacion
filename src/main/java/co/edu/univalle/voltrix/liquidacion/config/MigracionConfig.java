package co.edu.univalle.voltrix.liquidacion.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Serializa la migración de Flyway entre réplicas con un bloqueo de PostgreSQL propio.
 *
 * <p>Flyway ya bloquea mientras APLICA las migraciones, pero la decisión previa ("¿existe la tabla de
 * historial? ¿hay que crear una línea base?") la toma antes de ese bloqueo. Con dos réplicas a la vez sobre
 * una base vacía puede pasar esto: la réplica A crea flyway_schema_history; la réplica B ve el esquema "no
 * vacío" (por esa tabla), intenta la línea base y falla con "Unable to baseline schema history table ... as
 * it already exists, and is empty". Lo detectó InicializacionEsquemaConcurrenteTest.
 *
 * <p>Por eso toda la llamada a {@code migrate()} se hace dentro de {@code pg_advisory_lock}: la primera
 * réplica crea el historial y aplica V1; las demás esperan y, al entrar, ven el esquema ya migrado.
 * El bloqueo es de sesión y PostgreSQL lo libera solo si la réplica muere a mitad de camino.
 */
@Configuration
public class MigracionConfig {

    private static final Logger LOG = LoggerFactory.getLogger(MigracionConfig.class);

    /** Clave del bloqueo (forma de dos enteros: no se cruza con la clave bigint que usa Flyway). */
    private static final String BLOQUEAR = "SELECT pg_advisory_lock(7, 1)";
    private static final String DESBLOQUEAR = "SELECT pg_advisory_unlock(7, 1)";

    @Bean
    public FlywayMigrationStrategy migracionCoordinada(DataSource dataSource) {
        return flyway -> {
            try (Connection conexion = dataSource.getConnection(); Statement sentencia = conexion.createStatement()) {
                long inicio = System.nanoTime();
                sentencia.execute(BLOQUEAR);
                LOG.info("Bloqueo de migración obtenido en {} ms", (System.nanoTime() - inicio) / 1_000_000);
                try {
                    flyway.migrate();
                } finally {
                    sentencia.execute(DESBLOQUEAR);
                }
            } catch (SQLException e) {
                throw new IllegalStateException("No se pudo coordinar la migración del esquema", e);
            }
        };
    }
}
