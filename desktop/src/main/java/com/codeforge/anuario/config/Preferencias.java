/**
 * @author Alain
 */
package com.codeforge.anuario.config;

import com.codeforge.anuario.modelo.Idioma;

import java.net.URI;
import java.util.Optional;
import java.util.prefs.Preferences;

/**
 * Preferencias locales del cliente.
 *
 * <p>Solo se guardan la dirección del servidor y el idioma de la interfaz. Ni
 * la contraseña ni el token tocan el disco: la sesión vive en memoria y se
 * descarta al cerrar. Los valores quedan en las preferencias del usuario del
 * sistema, fuera del repositorio.</p>
 */
public final class Preferencias {

    /** Clave de la dirección base de la API. */
    private static final String SERVIDOR = "servidor";

    /** Clave del idioma de la interfaz. */
    private static final String IDIOMA = "idioma";

    /** Nodo propio para no mezclar claves con otras aplicaciones Java. */
    private static final Preferences NODO =
            Preferences.userRoot().node("com/codeforge/anuario");

    private Preferencias() {
    }

    /**
     * Lee la dirección guardada, si la hay y es válida.
     *
     * @return dirección absoluta, o vacío si no hay ninguna guardada
     */
    public static Optional<String> servidor() {
        String valor = NODO.get(SERVIDOR, null);
        if (valor == null || valor.isBlank() || !valida(valor)) {
            return Optional.empty();
        }
        return Optional.of(valor.trim());
    }

    /**
     * Guarda la dirección del servidor.
     *
     * @param direccion dirección absoluta, con o sin {@code /api/v1}
     * @throws IllegalArgumentException si la dirección no es válida
     */
    public static void guardarServidor(String direccion) {
        if (!valida(direccion)) {
            throw new IllegalArgumentException("La dirección de la API no es válida: " + direccion);
        }
        NODO.put(SERVIDOR, direccion.trim());
    }

    /** Olvida la dirección guardada y vuelve a la de por defecto. */
    public static void borrarServidor() {
        NODO.remove(SERVIDOR);
    }

    /**
     * Lee el idioma guardado.
     *
     * <p>Si no hay ninguno o el guardado ya no existe —un valor viejo, por
     * ejemplo— se usa el del sistema si es uno de los tres, y si no el
     * castellano.</p>
     *
     * @return idioma con el que abrir la interfaz
     */
    public static Idioma idioma() {
        return Idioma.deCodigo(NODO.get(IDIOMA, null)).orElseGet(Idioma::porDefecto);
    }

    /**
     * Guarda el idioma de la interfaz.
     *
     * @param idioma idioma elegido
     * @throws IllegalArgumentException si no se indica ninguno
     */
    public static void guardarIdioma(Idioma idioma) {
        if (idioma == null) {
            throw new IllegalArgumentException("Falta el idioma que se quiere guardar.");
        }
        NODO.put(IDIOMA, idioma.codigo());
    }

    /** Olvida el idioma guardado y vuelve al del sistema. */
    public static void borrarIdioma() {
        NODO.remove(IDIOMA);
    }

    /**
     * Comprueba que sea una URL absoluta http o https.
     *
     * @param direccion texto a validar
     * @return {@code true} si se puede usar como base
     */
    public static boolean valida(String direccion) {
        if (direccion == null || direccion.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(direccion.trim());
            return uri.isAbsolute()
                    && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException fallo) {
            return false;
        }
    }
}
