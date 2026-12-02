package co.edu.univalle.voltrix.liquidacion.model;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Periodo mensual AAAA-MM convertido a los rangos RFC 3339 que piden los otros equipos.
 * Se usa la zona horaria de Colombia (-05:00), la misma de los ejemplos de los contratos.
 *
 * <ul>
 *   <li>Reportes (Eq 4): {@code desde} inclusivo y {@code hasta} EXCLUSIVO, así que va del día 1
 *       del mes a las 00:00:00 al día 1 del mes siguiente a las 00:00:00.</li>
 *   <li>Mantenimiento (Eq 6): el contrato no dice si {@code hasta} es inclusivo; se usa el último
 *       segundo del mes (23:59:59), como en su ejemplo, para no contar órdenes del mes siguiente.</li>
 * </ul>
 */
public record Periodo(String texto, OffsetDateTime inicio, OffsetDateTime inicioSiguiente) {

    public static final ZoneOffset ZONA = ZoneOffset.of("-05:00");

    /** Formato con segundos siempre presentes (ISO_OFFSET_DATE_TIME los omite cuando son 0). */
    private static final DateTimeFormatter RFC3339 = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    public static Periodo de(String aaaaMm) {
        YearMonth mes = YearMonth.parse(aaaaMm);
        OffsetDateTime inicio = OffsetDateTime.of(LocalDateTime.of(mes.getYear(), mes.getMonth(), 1, 0, 0), ZONA);
        return new Periodo(aaaaMm, inicio, inicio.plusMonths(1));
    }

    /** Inicio del mes, inclusivo. Ejemplo: 2026-11-01T00:00:00-05:00 */
    public String desde() {
        return RFC3339.format(inicio);
    }

    /** Inicio del mes siguiente, para filtros con {@code hasta} exclusivo. Ejemplo: 2026-12-01T00:00:00-05:00 */
    public String hastaExclusivo() {
        return RFC3339.format(inicioSiguiente);
    }

    /** Último segundo del mes, para filtros con {@code hasta} inclusivo. Ejemplo: 2026-11-30T23:59:59-05:00 */
    public String hastaInclusivo() {
        return RFC3339.format(inicioSiguiente.minusSeconds(1));
    }
}
