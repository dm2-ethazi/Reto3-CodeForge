/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import java.util.Locale;
import java.util.Optional;

/**
 * Idioma de la interfaz.
 *
 * <p>Los tres idiomas del cliente: castellano, euskera e inglés. El código de
 * dos letras es el que se ve en la barra y el que queda guardado en las
 * preferencias; la etiqueta es el nombre del idioma escrito en sí mismo, como
 * se lee en la sección de Ajustes.</p>
 */
public enum Idioma {

    /** Castellano, idioma de partida del catálogo. */
    ES("es", "ES", "Castellano", Locale.forLanguageTag("es-ES")),

    /** Euskera. */
    EU("eu", "EU", "Euskara", Locale.forLanguageTag("eu-ES")),

    /** Inglés británico, el de las fichas de PotterDB. */
    EN("en", "EN", "English", Locale.forLanguageTag("en-GB"));

    /** Código ISO de la lengua, para los bundles. */
    private final String lengua;

    /** Código corto que se ve y se guarda. */
    private final String codigo;

    /** Nombre del idioma en sí mismo. */
    private final String etiqueta;

    /** Configuración regional que usan fechas y números. */
    private final Locale locale;

    Idioma(String lengua, String codigo, String etiqueta, Locale locale) {
        this.lengua = lengua;
        this.codigo = codigo;
        this.etiqueta = etiqueta;
        this.locale = locale;
    }

    /**
     * Código ISO de la lengua.
     *
     * @return {@code es}, {@code eu} o {@code en}
     */
    public String lengua() {
        return lengua;
    }

    /**
     * Código corto de la interfaz.
     *
     * @return {@code ES}, {@code EU} o {@code EN}
     */
    public String codigo() {
        return codigo;
    }

    /**
     * Nombre del idioma en sí mismo.
     *
     * @return {@code Castellano}, {@code Euskara} o {@code English}
     */
    public String etiqueta() {
        return etiqueta;
    }

    /**
     * Configuración regional del idioma.
     *
     * @return locale del idioma
     */
    public Locale locale() {
        return locale;
    }

    /**
     * Idioma que corresponde al sistema, si es uno de los tres.
     *
     * <p>Un equipo en alemán abre el cliente en castellano: el catálogo y las
     * traducciones de partida están en ese idioma.</p>
     *
     * @return idioma del sistema o {@link #ES}
     */
    public static Idioma porDefecto() {
        return deCodigo(Locale.getDefault().getLanguage()).orElse(ES);
    }

    /**
     * Busca un idioma por su código o por el nombre de su lengua.
     *
     * <p>Acepta lo que se guarda en las preferencias ({@code ES}) y lo que
     * devuelve {@link Locale} ({@code es}); no distingue mayúsculas.</p>
     *
     * @param valor código guardado, puede ser nulo
     * @return el idioma, o vacío si no es ninguno de los tres
     */
    public static Optional<Idioma> deCodigo(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        String limpio = valor.trim();
        for (Idioma idioma : values()) {
            if (idioma.codigo.equalsIgnoreCase(limpio) || idioma.lengua.equalsIgnoreCase(limpio)) {
                return Optional.of(idioma);
            }
        }
        return Optional.empty();
    }
}
