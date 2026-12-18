/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import javafx.scene.text.Font;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Carga las tipografías del contrato desde los recursos de la aplicación.
 *
 * <p>JavaFX no entiende {@code @font-face}: hay que registrar cada archivo antes
 * de aplicar la hoja de estilo y después referirse a él por el nombre de familia
 * que trae el propio TTF. Los nombres no son los del diseño —«Inter»,
 * «Inter Medium», «Source Serif 4 Semibold»…— sino los que el archivo declara,
 * que es lo que {@code -fx-font-family} busca.</p>
 */
public final class Fuentes {

    private static final System.Logger REGISTRO = System.getLogger(Fuentes.class.getName());

    /** Carpeta de recursos con los TTF y sus licencias OFL. */
    private static final String CARPETA = "/com/codeforge/anuario/fuentes/";

    /** Familias necesarias: texto, énfasis, titulación y cifras. */
    private static final List<String> ARCHIVOS = List.of(
            "Inter-Regular.ttf",
            "Inter-Medium.ttf",
            "Inter-SemiBold.ttf",
            "SourceSerif4-Semibold.ttf",
            "JetBrainsMono-Regular.ttf");

    /** Evita registrar dos veces las mismas caras. */
    private static boolean cargadas;

    /** Utilidad estática: no se instancia. */
    private Fuentes() {
    }

    /**
     * Registra las cinco caras en el motor de fuentes de JavaFX.
     *
     * <p>Si algún archivo falta, se anota y se sigue: la aplicación usa la
     * tipografía del sistema en lugar de no arrancar.</p>
     */
    public static synchronized void cargar() {
        if (cargadas) {
            return;
        }
        for (String archivo : ARCHIVOS) {
            try (InputStream entrada = Fuentes.class.getResourceAsStream(CARPETA + archivo)) {
                if (entrada == null) {
                    REGISTRO.log(System.Logger.Level.WARNING, "Falta la tipografía {0}", archivo);
                    continue;
                }
                if (Font.loadFont(entrada, 13) == null) {
                    REGISTRO.log(System.Logger.Level.WARNING, "JavaFX no reconoce la tipografía {0}", archivo);
                }
            } catch (IOException fallo) {
                REGISTRO.log(System.Logger.Level.WARNING, "No se pudo leer la tipografía " + archivo, fallo);
            }
        }
        cargadas = true;
    }
}
