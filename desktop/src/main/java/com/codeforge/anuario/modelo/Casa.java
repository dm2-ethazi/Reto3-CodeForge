/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.codeforge.anuario.utiles.I18n;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;
import java.util.Locale;

/**
 * Casas del anuario.
 *
 * <p>El dominio es cerrado y lo comparte con el SGBD y el XSD. El valor que
 * viaja en JSON es el que se escribe en la base —«SinCasa», sin espacio— y la
 * etiqueta es solo para la interfaz. La clave de estilo alimenta las clases
 * {@code casa--gryffindor}, etc., que dan el acento de cada casa sin salir de
 * la paleta del contrato.</p>
 */
public enum Casa {

    /** Valorada por el valor y la osadía. */
    GRYFFINDOR("Gryffindor", "Gryffindor", "gryffindor"),

    /** Astucia y ambición. */
    SLYTHERIN("Slytherin", "Slytherin", "slytherin"),

    /** Ingenio y erudición. */
    RAVENCLAW("Ravenclaw", "Ravenclaw", "ravenclaw"),

    /** Lealtad y constancia. */
    HUFFLEPUFF("Hufflepuff", "Hufflepuff", "hufflepuff"),

    /** Sin casa asignada: criaturas, fantasmas y personal externo. */
    SIN_CASA("SinCasa", "Sin casa", "sincasa");

    private final String valor;
    private final String etiqueta;
    private final String clave;

    Casa(String valor, String etiqueta, String clave) {
        this.valor = valor;
        this.etiqueta = etiqueta;
        this.clave = clave;
    }

    /**
     * Valor que usa la API.
     *
     * @return texto del contrato, por ejemplo {@code SinCasa}
     */
    @JsonValue
    public String valor() {
        return valor;
    }

    /**
     * Nombre para la interfaz, en el idioma activo.
     *
     * <p>Las casas son las mismas en los tres idiomas salvo «Sin casa», pero
     * pasan por el bundle para que el cambio de idioma las alcance igual que
     * al resto de etiquetas propias.</p>
     *
     * @return etiqueta traducida
     */
    public String etiqueta() {
        return I18n.t(this == SIN_CASA ? "casa.sinCasa" : "casa." + clave);
    }

    /**
     * Sufijo de la clase de estilo.
     *
     * @return clave en minúsculas, por ejemplo {@code gryffindor}
     */
    public String clave() {
        return clave;
    }

    /**
     * Convierte el valor del contrato.
     *
     * @param texto casa devuelta por el servidor
     * @return casa reconocida
     * @throws IllegalArgumentException si no es una casa del dominio
     */
    @JsonCreator
    public static Casa desde(String texto) {
        if (texto == null) {
            throw new IllegalArgumentException("El servidor no indicó ninguna casa.");
        }
        // El servidor devuelve «Sin casa» en las fichas y el contrato usa
        // «SinCasa» en las peticiones: se aceptan las dos formas.
        String buscado = normalizar(texto);
        return Arrays.stream(values())
                .filter(casa -> normalizar(casa.valor).equals(buscado)
                        || normalizar(casa.name()).equals(buscado))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Casa desconocida: " + texto));
    }

    /**
     * Deja el texto en minúsculas y sin separadores, para compararlo.
     *
     * @param texto valor de la casa
     * @return texto comparable, por ejemplo {@code sincasa}
     */
    private static String normalizar(String texto) {
        return texto.trim().toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "");
    }
}
