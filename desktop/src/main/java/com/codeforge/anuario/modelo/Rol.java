/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.codeforge.anuario.utiles.I18n;
import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * Roles que reconoce la API del anuario.
 *
 * <p>El servidor es la autoridad: aquí solo se traduce el rol para decidir qué
 * botones se ofrecen. Ninguna comprobación local sustituye al
 * {@code 403 SIN_PERMISO} del servidor.</p>
 */
public enum Rol {

    /** Consulta el catálogo; no puede escribir. */
    VISITANTE("rol.visitante"),

    /** Crea y edita fichas, ubicaciones y medios. */
    AUROR("rol.auror"),

    /** Además de lo anterior, borra, importa y edita el bloque editorial. */
    ADMIN("rol.administracion");

    /** Clave de la etiqueta en el bundle. */
    private final String etiqueta;

    Rol(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    /**
     * Nombre que se muestra en la interfaz.
     *
     * @return etiqueta en el idioma activo
     */
    public String etiqueta() {
        return I18n.t(etiqueta);
    }

    /**
     * Convierte el rol que devuelve la API.
     *
     * @param valor texto del campo {@code rol}
     * @return rol reconocido
     * @throws IllegalArgumentException si el servidor envía un rol desconocido
     */
    @JsonCreator
    public static Rol desde(String valor) {
        if (valor == null) {
            throw new IllegalArgumentException("El servidor no indicó ningún rol.");
        }
        return Rol.valueOf(valor.trim().toUpperCase(java.util.Locale.ROOT));
    }
}
