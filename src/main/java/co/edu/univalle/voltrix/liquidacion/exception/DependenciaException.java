package co.edu.univalle.voltrix.liquidacion.exception;

/**
 * Un servicio de otro equipo no respondió o respondió con error.
 * El controlador la traduce a 502 DEPENDENCIA_FALLIDA con el esquema de error común.
 */
public class DependenciaException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String equipo;
    private final String servicio;
    private final String problema;

    public DependenciaException(String equipo, String servicio, String problema, Throwable causa) {
        super(servicio + " (" + equipo + "): " + problema, causa);
        this.equipo = equipo;
        this.servicio = servicio;
        this.problema = problema;
    }

    public DependenciaException(String equipo, String servicio, String problema) {
        this(equipo, servicio, problema, null);
    }

    /** Ejemplo: equipo-6 */
    public String equipo() {
        return equipo;
    }

    /** Ejemplo: Mantenimiento Predictivo */
    public String servicio() {
        return servicio;
    }

    /** Ejemplo: GET /mantenimiento/ordenes?plantaId=PL-001 respondió 503 */
    public String problema() {
        return problema;
    }
}
