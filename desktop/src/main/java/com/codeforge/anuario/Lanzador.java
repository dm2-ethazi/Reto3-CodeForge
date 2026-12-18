/**
 * @author Alain
 */
package com.codeforge.anuario;

import javafx.application.Application;

/**
 * Punto de entrada real del cliente.
 *
 * <p>JavaFX comprueba, al arrancar, si la clase con {@code main} es a su vez una
 * {@link Application}. Cuando las librerías viajan en el <em>classpath</em> —es
 * el caso del JAR con dependencias— esa comprobación falla con «JavaFX runtime
 * components are missing». Este lanzador intermedio evita el problema sin
 * renunciar a un proyecto modular: su único trabajo es delegar en
 * {@link AnuarioApp}.</p>
 */
public final class Lanzador {

    /** Utilidad estática: no se instancia. */
    private Lanzador() {
    }

    /**
     * Arranca la interfaz del anuario.
     *
     * @param args argumentos de JavaFX; no se interpreta ninguno
     */
    public static void main(String[] args) {
        Application.launch(AnuarioApp.class, args);
    }
}
