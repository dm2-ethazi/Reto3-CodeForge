/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

/**
 * Documento XML de una ficha, con la etiqueta de versión que exige la edición.
 *
 * <p>El {@code ETag} es lo que permite editar el editorial sin pisar a otra
 * persona: se manda en {@code If-Match} y el servidor responde
 * {@code 409 CONFLICTO_EDICION} si el documento cambió desde que se leyó.</p>
 *
 * @param xml  documento completo
 * @param etag etiqueta de versión, o {@code null} si el servidor no la envió
 */
public record DocumentoXml(String xml, String etag) {

    /**
     * Indica si hay etiqueta con la que condicionar la escritura.
     *
     * @return {@code true} si el servidor envió {@code ETag}
     */
    public boolean conEtiqueta() {
        return etag != null && !etag.isBlank();
    }
}
