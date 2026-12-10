package co.edu.univalle.voltrix.liquidacion.repository;

import co.edu.univalle.voltrix.liquidacion.model.Liquidacion;
import java.math.BigDecimal;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class LiquidacionRepository {

    private static final String BASE = """
            SELECT id, periodo, planta_id, cliente_id, energia_entregada_kwh, tarifa_por_kwh,
                   valor_energia, costo_mantenimiento, total, moneda, generado_en
            FROM liquidacion
            """;

    private static final RowMapper<Liquidacion> MAPEO = (rs, fila) -> new Liquidacion(
            rs.getString("id"),
            rs.getString("periodo"),
            rs.getString("planta_id"),
            rs.getString("cliente_id"),
            rs.getBigDecimal("energia_entregada_kwh"),
            rs.getBigDecimal("tarifa_por_kwh"),
            rs.getBigDecimal("valor_energia"),
            rs.getBigDecimal("costo_mantenimiento"),
            rs.getBigDecimal("total"),
            rs.getString("moneda"),
            rs.getObject("generado_en", OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    public LiquidacionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Todas las liquidaciones de un periodo, ordenadas por planta. */
    public List<Liquidacion> listarPeriodo(String periodo) {
        return jdbc.query(BASE + " WHERE periodo = ? ORDER BY planta_id", MAPEO, periodo);
    }

    /** Una página de liquidaciones del periodo, opcionalmente de una sola planta. */
    public List<Liquidacion> pagina(String periodo, String plantaId, int limit, int offset) {
        if (plantaId == null) {
            return jdbc.query(BASE + " WHERE periodo = ? ORDER BY planta_id LIMIT ? OFFSET ?",
                    MAPEO, periodo, limit, offset);
        }
        return jdbc.query(BASE + " WHERE periodo = ? AND planta_id = ? ORDER BY planta_id LIMIT ? OFFSET ?",
                MAPEO, periodo, plantaId, limit, offset);
    }

    public int contar(String periodo, String plantaId) {
        Integer n;
        if (plantaId == null) {
            n = jdbc.queryForObject("SELECT COUNT(*) FROM liquidacion WHERE periodo = ?",
                    Integer.class, periodo);
        } else {
            n = jdbc.queryForObject("SELECT COUNT(*) FROM liquidacion WHERE periodo = ? AND planta_id = ?",
                    Integer.class, periodo, plantaId);
        }
        return n == null ? 0 : n;
    }

    /** Suma de los totales de todas las plantas del periodo (no solo de una página). */
    public BigDecimal totalPeriodo(String periodo) {
        BigDecimal suma = jdbc.queryForObject(
                "SELECT COALESCE(SUM(total), 0) FROM liquidacion WHERE periodo = ?",
                BigDecimal.class, periodo);
        return suma == null ? BigDecimal.ZERO : suma;
    }

    private static final String UPSERT = """
            INSERT INTO liquidacion (id, periodo, planta_id, cliente_id, energia_entregada_kwh, tarifa_por_kwh,
                                     valor_energia, costo_mantenimiento, total, moneda, generado_en)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (periodo, planta_id) DO UPDATE SET
                cliente_id            = EXCLUDED.cliente_id,
                energia_entregada_kwh = EXCLUDED.energia_entregada_kwh,
                tarifa_por_kwh        = EXCLUDED.tarifa_por_kwh,
                valor_energia         = EXCLUDED.valor_energia,
                costo_mantenimiento   = EXCLUDED.costo_mantenimiento,
                total                 = EXCLUDED.total,
                moneda                = EXCLUDED.moneda,
                generado_en           = EXCLUDED.generado_en
            """;

    /**
     * Bloqueo transaccional por periodo (forma de dos enteros; la clave 8 no se cruza con la 7 de la migración).
     * Se libera solo al confirmar o deshacer la transacción.
     */
    private static final String BLOQUEAR_PERIODO = "SELECT pg_advisory_xact_lock(8, hashtext(?))";

    /**
     * Guarda las liquidaciones calculadas en una sola transacción.
     * Si {@code reemplazarPeriodo} es verdadero (se liquidaron todas las plantas), antes se borran las del
     * periodo, para que no queden plantas de una generación anterior. Si se pidieron plantas concretas,
     * solo se reemplazan esas.
     *
     * <p>Dos generaciones del mismo periodo (en la misma réplica o en réplicas distintas) se serializan con
     * un bloqueo de PostgreSQL por periodo. Sin él, sus DELETE e INSERT se intercalaban y una fallaba con
     * una clave duplicada en liquidacion_pkey o con un deadlock (evidencia/avance3/cierre-infra/causa-503.md).
     * Periodos distintos no se bloquean entre sí.
     */
    @Transactional
    public void guardar(String periodo, List<Liquidacion> filas, boolean reemplazarPeriodo) {
        jdbc.query(BLOQUEAR_PERIODO, rs -> null, periodo);
        if (reemplazarPeriodo) {
            jdbc.update("DELETE FROM liquidacion WHERE periodo = ?", periodo);
        }
        if (filas.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(UPSERT, filas, filas.size(), (ps, l) -> {
            ps.setString(1, l.id());
            ps.setString(2, l.periodo());
            ps.setString(3, l.plantaId());
            if (l.clienteId() == null) {
                ps.setNull(4, Types.VARCHAR);
            } else {
                ps.setString(4, l.clienteId());
            }
            ps.setBigDecimal(5, l.energiaEntregadaKwh());
            ps.setBigDecimal(6, l.tarifaPorKwh());
            ps.setBigDecimal(7, l.valorEnergia());
            ps.setBigDecimal(8, l.costoMantenimiento());
            ps.setBigDecimal(9, l.total());
            ps.setString(10, l.moneda());
            ps.setObject(11, l.generadoEn());
        });
    }

    /** Comprobación de conectividad para /health. */
    public void ping() {
        jdbc.queryForObject("SELECT 1", Integer.class);
    }
}
