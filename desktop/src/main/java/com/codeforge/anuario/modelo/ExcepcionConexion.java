/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import java.net.URI;

/**
 * Fallo de transporte: no hubo respuesta que interpretar.
 *
 * <p>Se separa de {@link ErrorApi} a propósito: aquí el servidor no llegó a
 * contestar —está parado, la dirección es incorrecta o la red no responde— y lo
 * que corresponde es invitar a revisar la conexión, no a corregir un dato.</p>
 */
public final class ExcepcionConexion extends Exception {

    /** Versión de la clase para la serialización de Java. */
    private static final long serialVersionUID = 1L;

    /** Dirección a la que se intentó llamar. */
    private final transient URI destino;

    /**
     * Envuelve el fallo de transporte.
     *
     * @param destino dirección de la petición
     * @param causa   excepción original de la capa HTTP
     */
    public ExcepcionConexion(URI destino, Throwable causa) {
        super("No se pudo conectar con " + destino, causa);
        this.destino = destino;
    }

    /**
     * Dirección que no respondió.
     *
     * @return destino de la petición fallida
     */
    public URI destino() {
        return destino;
    }
}
