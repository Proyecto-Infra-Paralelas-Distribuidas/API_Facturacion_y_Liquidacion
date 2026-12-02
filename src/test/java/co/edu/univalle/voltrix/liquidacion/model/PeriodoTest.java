package co.edu.univalle.voltrix.liquidacion.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PeriodoTest {

    @Test
    void noviembre() {
        Periodo p = Periodo.de("2026-11");
        assertEquals("2026-11-01T00:00:00-05:00", p.desde());
        assertEquals("2026-12-01T00:00:00-05:00", p.hastaExclusivo());
        assertEquals("2026-11-30T23:59:59-05:00", p.hastaInclusivo());
    }

    @Test
    void diciembrePasaAlAnoSiguiente() {
        Periodo p = Periodo.de("2026-12");
        assertEquals("2027-01-01T00:00:00-05:00", p.hastaExclusivo());
        assertEquals("2026-12-31T23:59:59-05:00", p.hastaInclusivo());
    }

    @Test
    void febreroBisiesto() {
        assertEquals("2028-02-29T23:59:59-05:00", Periodo.de("2028-02").hastaInclusivo());
    }
}
