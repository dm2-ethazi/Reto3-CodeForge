/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import com.codeforge.anuario.modelo.Idioma;

import java.text.MessageFormat;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Textos de la interfaz en el idioma activo.
 *
 * <p>Los tres ficheros {@code mensajes_es/_eu/_en.properties} viven en
 * {@code /com/codeforge/anuario/i18n/} y comparten las mismas claves: un test
 * falla si alguno se queda corto, así que añadir una cadena nueva obliga a
 * escribirla en los tres idiomas.</p>
 *
 * <p>Las vistas lo usan de dos maneras: desde el FXML con {@code %clave} —el
 * cargador recibe {@link #bundle()}— y desde el código con {@link #t(String)}
 * o su versión con datos. Si una clave no existe se devuelve la propia clave,
 * que se ve raro en pantalla pero no tumba la ventana.</p>
 */
public final class I18n {

    /** Raíz de los bundles dentro de los recursos. */
    private static final String BASE = "com.codeforge.anuario.i18n.mensajes";

    /** Idioma activo; lo cambia la barra o Ajustes. */
    private static volatile Idioma idioma = Idioma.porDefecto();

    /** Bundle del idioma activo. */
    private static volatile ResourceBundle bundle = cargar(idioma);

    private I18n() {
    }

    /**
     * Cambia el idioma activo y recarga su bundle.
     *
     * @param nuevo idioma elegido; nulo no cambia nada
     */
    public static synchronized void fijar(Idioma nuevo) {
        if (nuevo == null || nuevo == idioma) {
            return;
        }
        idioma = nuevo;
        bundle = cargar(nuevo);
    }

    /**
     * Idioma activo.
     *
     * @return idioma con el que se están pintando las vistas
     */
    public static Idioma idioma() {
        return idioma;
    }

    /**
     * Bundle del idioma activo, para el {@code FXMLLoader}.
     *
     * @return bundle de textos
     */
    public static ResourceBundle bundle() {
        return bundle;
    }

    /**
     * Texto de una clave en el idioma activo.
     *
     * @param clave clave del bundle
     * @return texto, o la propia clave si no existe
     */
    public static String t(String clave) {
        return buscar(clave);
    }

    /**
     * Texto de una clave con datos.
     *
     * <p>El patrón usa la sintaxis de {@link MessageFormat}: {@code {0}} fichas.</p>
     *
     * @param clave clave del bundle
     * @param datos valores que entran en el texto
     * @return texto compuesto, o la clave si no existe
     */
    public static String t(String clave, Object... datos) {
        String patron = buscar(clave);
        if (datos == null || datos.length == 0) {
            return patron;
        }
        return new MessageFormat(patron, idioma.locale()).format(datos);
    }

    /** Lee una clave sin romper la vista si falta. */
    private static String buscar(String clave) {
        try {
            return bundle.getString(clave);
        } catch (MissingResourceException falta) {
            return clave;
        }
    }

    /** Carga el bundle de un idioma. */
    private static ResourceBundle cargar(Idioma cual) {
        return ResourceBundle.getBundle(BASE, cual.locale());
    }
}
