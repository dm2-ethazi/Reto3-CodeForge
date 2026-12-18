/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.codeforge.anuario.utiles.I18n;

/**
 * Estado del semáforo de conexión que se muestra en el pie de ventana.
 *
 * <p>Cada estado lleva su clase de hoja de estilo y el texto que lo acompaña,
 * porque el contrato prohíbe comunicar el estado solo con color: el punto y la
 * frase cambian juntos.</p>
 */
public enum EstadoConexion {

    /** Todavía no se ha hablado con la API. */
    SIN_COMPROBAR("conexion--sin", "conexion.sinComprobar"),

    /** La última petición respondió. */
    CONECTADA("conexion--bien", "conexion.conectada"),

    /** Hay una petición en vuelo. */
    CONECTANDO("conexion--espera", "conexion.conectando"),

    /** La última petición no llegó al servidor. */
    SIN_CONEXION("conexion--mal", "conexion.sinConexion");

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
     * @return texto del estado en el idioma activo
     */
    public String texto() {
        return I18n.t(texto);
    }

    @Override
    public String toString() {
        return texto();
    }
}
