/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import com.codeforge.anuario.modelo.Idioma;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprueba que los FXML solo usan claves que existen en los tres idiomas.
 *
 * <p>Un {@code %clave} que falte rompe la pantalla al cargarla, y el error solo
 * aparece cuando alguien abre esa vista. Este test lo caza antes: lee los doce
 * FXML, recoge las claves y las busca en los tres bundles.</p>
 */
class TextosFxmlTest {

    /** Claves tal y como se escriben en los FXML: {@code %barra.ajustes}. */
    private static final Pattern CLAVE = Pattern.compile("%([a-zA-Z][a-zA-Z0-9.]*)");

    @Test
    void cadaClaveDeLosFxmlExisteEnLosTresIdiomas() throws Exception {
        Set<String> usadas = new HashSet<>();
        Path vistas = Path.of(Objects.requireNonNull(
                getClass().getResource("/com/codeforge/anuario/vista")).toURI());
        try (Stream<Path> ficheros = Files.list(vistas)) {
            for (Path fichero : ficheros.filter(ruta -> ruta.toString().endsWith(".fxml")).toList()) {
                Matcher matcher = CLAVE.matcher(Files.readString(fichero, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    usadas.add(matcher.group(1));
                }
            }
        }

        assertTrue(usadas.size() > 100, "los FXML solo declaran " + usadas.size() + " claves");

        for (Idioma idioma : Idioma.values()) {
            ResourceBundle bundle = ResourceBundle.getBundle(
                    "com.codeforge.anuario.i18n.mensajes", idioma.locale());
            for (String clave : usadas) {
                assertTrue(bundle.containsKey(clave),
                        "falta " + clave + " en " + idioma);
            }
        }
    }
}
