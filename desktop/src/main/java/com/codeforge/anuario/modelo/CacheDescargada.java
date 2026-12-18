/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

/**
 * Respuesta binaria del sobre {@code .anu}.
 *
 * <p>Se conservan los bytes tal y como llegaron: son los que se guardan en
 * disco y los que permiten comprobar la huella del archivo contra el
 * {@code ETag} de la respuesta, sin recomponer nada.</p>
 *
 * @param datos cuerpo MessagePack recibido
 * @param etag  {@code ETag} de la respuesta, o {@code null} si no vino
 */
public record CacheDescargada(byte[] datos, String etag) {

    /**
     * Etiqueta sin comillas, como la compara el cliente.
     *
     * @return huella del archivo, o {@code null} si no hay etiqueta
     */
    public String etiquetaLimpia() {
        if (etag == null) {
            return null;
        }
        return etag.replace("\"", "").trim();
    }
}
