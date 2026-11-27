package com.codeforge.anuario.config;

import java.net.URI;
import java.util.Optional;
import java.util.prefs.Preferences;

/**
 * Preferencias locales del cliente.
 *
 * <p>Solo se guarda la dirección del servidor. Ni la contraseña ni el token
 * tocan el disco: la sesión vive en memoria y se descarta al cerrar. El valor
 * queda en las preferencias del usuario del sistema, fuera del repositorio.</p>
 */
public final class Preferencias {

    /** Clave de la dirección base de la API. */
    private static final String SERVIDOR = "servidor";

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
