package co.edu.univalle.voltrix.liquidacion.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

@Configuration(proxyBeanMethods = false)
class MigracionesConfig {

    @Bean
    FlywayMigrationStrategy migracionConBloqueo(DataSourceProperties propiedades) {
        // La conexión del bloqueo queda fuera del pool que Flyway necesita para migrar.
        SimpleDriverDataSource bloqueos = propiedades.initializeDataSourceBuilder()
                .type(SimpleDriverDataSource.class)
                .build();

        return flyway -> {
            try (Connection conexion = bloqueos.getConnection(); Statement consulta = conexion.createStatement()) {
                conexion.setAutoCommit(false);
                // El bloqueo de Flyway no abarca la decisión inicial de registrar el baseline.
                // Este bloqueo dura toda la migración y PostgreSQL lo libera al cerrar la transacción.
                consulta.execute("SELECT pg_advisory_xact_lock(1448037460, 1)");
                flyway.migrate();
                conexion.commit();
            } catch (SQLException error) {
                throw new IllegalStateException("No fue posible coordinar las migraciones en PostgreSQL", error);
            }
        };
    }
}
