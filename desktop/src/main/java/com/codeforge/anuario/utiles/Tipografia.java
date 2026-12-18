/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import javafx.scene.Parent;
import javafx.scene.text.Font;

import java.util.Locale;

/**
 * Escala tipográfica común de las pantallas y los diálogos.
 *
 * <p>El apartado 9.4 del contrato pide respetar el tamaño de fuente del
 * sistema. JavaFX no aplica ese tamaño a las hojas de estilo, así que la
 * tipografía base se calcula una vez —a partir de {@link Font#getDefault()}— y
 * se escribe en la raíz de cada vista. La hoja de estilo usa {@code em} para
 * todas las medidas de texto, de modo que el resto de tamaños se reescala con
 * ella sin tocar la composición.</p>
 *
 * <p>Además se puede forzar una escala mayor con
 * {@code -Danuario.texto=1.25}, útil para comprobar la interfaz con lectores de
 * pantalla o en pantallas alejadas. La escala nunca reduce el diseño por debajo
 * de su tamaño base.</p>
 */
public final class Tipografia {

    /** Tamaño base con el que se compuso la interfaz, en píxeles. */
    public static final double BASE = 13;

    /** Escala máxima admitida, para que la ventana siga cabiendo. */
    private static final double MAXIMA = 1.6;

    /** Propiedad de sistema con la escala elegida por el usuario. */
    public static final String CLAVE_SISTEMA = "anuario.texto";

    /** Utilidad estática: no se instancia. */
    private Tipografia() {
    }

    /**
     * Calcula el factor de escala activo.
     *
     * <p>Toma el mayor entre el tamaño de fuente del sistema y el valor de
     * {@code anuario.texto}; si no hay ninguno, se queda en 1.</p>
     *
     * @return factor entre 1 y 1,6
     */
    public static double factor() {
        double sistema = Font.getDefault() == null ? BASE : Font.getDefault().getSize();
        double escala = Math.max(1, sistema / BASE);
        String elegida = System.getProperty(CLAVE_SISTEMA);
        if (elegida != null && !elegida.isBlank()) {
            try {
                escala = Math.max(escala, Double.parseDouble(elegida.trim().replace(',', '.')));
            } catch (NumberFormatException ignorada) {
                // Una propiedad mal escrita no debe impedir abrir la aplicación.
            }
        }
        return Math.min(MAXIMA, Math.max(1, escala));
    }

    /**
     * Tamaño base en píxeles, ya escalado.
     *
     * @return medida para {@code -fx-font-size}
     */
    public static String tamanoBase() {
        return String.format(Locale.ROOT, "%.2fpx", BASE * factor());
    }

    /**
     * Aplica la escala a la raíz de una vista.
     *
     * <p>La hoja de estilo mide los textos en {@code em}, así que basta con
     * fijar el tamaño en la raíz para que se ajusten títulos, etiquetas y
     * campos a la vez.</p>
     *
     * @param raiz raíz de la pantalla o del diálogo
     */
    public static void aplicar(Parent raiz) {
        if (raiz != null) {
            raiz.setStyle("-fx-font-size: " + tamanoBase() + ";");
        }
    }
}
