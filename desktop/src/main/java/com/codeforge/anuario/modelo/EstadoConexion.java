package com.codeforge.anuario.modelo;

/**
 * Estado del semáforo de conexión que se muestra en el pie de ventana.
 *
 * <p>Cada estado lleva su clase de hoja de estilo y el texto que lo acompaña,
 * porque el contrato prohíbe comunicar el estado solo con color: el punto y la
 * frase cambian juntos.</p>
 */
public enum EstadoConexion {

    /** Todavía no se ha hablado con la API. */
    SIN_COMPROBAR("conexion--sin", "Servidor sin comprobar"),

    /** La última petición respondió. */
    CONECTADA("conexion--bien", "API conectada"),

    /** Hay una petición en vuelo. */
    CONECTANDO("conexion--espera", "Conectando con la API"),

    /** La última petición no llegó al servidor. */
    SIN_CONEXION("conexion--mal", "Sin conexión con la API");

    private final String clase;
    private final String texto;

    EstadoConexion(String clase, String texto) {
        this.clase = clase;
        this.texto = texto;
    }

    /**
     * Clase que pinta el punto.
     *
     * @return nombre de la clase de la hoja de estilo
     */
    public String clase() {
        return clase;
    }

    /**
     * Frase que acompaña al punto.
     *
     * @return texto del estado
     */
    public String texto() {
        return texto;
    }

    @Override
    public String toString() {
        return texto;
    }
}
