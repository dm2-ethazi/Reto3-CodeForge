/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;

/**
 * Traducción de fallos a mensajes de formulario.
 *
 * <p>Los diálogos de escritura comparten estos textos para que un mismo error
 * se cuente igual en todos: el mensaje del contrato, la pista de los campos
 * rechazados y el identificador de traza, que es lo que permite buscar el fallo
 * en el registro del servidor.</p>
 */
public final class Avisos {

    /** Utilidad estática: no se instancia. */
    private Avisos() {
    }

    /**
     * Resume un fallo para mostrarlo bajo el formulario.
     *
     * @param causa excepción recibida
     * @return mensaje legible en castellano
     */
    public static String mensaje(Throwable causa) {
        if (causa instanceof ErrorApi error) {
            if (sesionCaducada(error)) {
                return "La sesión ha caducado. Cierra esta ventana y vuelve a entrar.";
            }
            StringBuilder texto = new StringBuilder(error.getMessage());
            String pista = error.pista();
            if (!pista.isBlank()) {
                texto.append(" ").append(pista);
            }
            texto.append(" (").append(error.codigo()).append(")");
            if (error.trazaId() != null) {
                texto.append(" · traza ").append(error.trazaId());
            }
            return texto.toString();
        }
        if (causa instanceof ExcepcionConexion conexion) {
            return "Sin conexión con la API. Comprueba que esté en marcha y vuelve a intentarlo. "
                    + conexion.getMessage();
        }
        return "Algo falló al guardar. Vuelve a intentarlo.";
    }

    /**
     * Indica si el fallo es un token caducado o ausente.
     *
     * @param causa excepción recibida
     * @return {@code true} si hay que volver a entrar
     */
    public static boolean sesionCaducada(Throwable causa) {
        return causa instanceof ErrorApi error
                && ("NO_AUTENTICADO".equals(error.codigo()) || "SIN_PERMISO".equals(error.codigo()));
    }

    /**
     * Convierte un número escrito a mano.
     *
     * @param texto  texto del campo, puede estar vacío
     * @param nombre nombre del campo para el mensaje
     * @return número leído, o {@code null} si el campo está vacío
     * @throws IllegalArgumentException si no es un número
     */
    public static Double decimal(String texto, String nombre) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return Double.valueOf(texto.trim().replace(',', '.'));
        } catch (NumberFormatException fallo) {
            throw new IllegalArgumentException(nombre + ": escribe un número, por ejemplo 38,5.");
        }
    }
}
