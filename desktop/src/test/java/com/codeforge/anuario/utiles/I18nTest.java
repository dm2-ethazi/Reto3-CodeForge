/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import com.codeforge.anuario.modelo.Idioma;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.ResourceBundle;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del servicio de textos.
 *
 * <p>La importante es la paridad: si una clave existe en castellano tiene que
 * existir en euskera y en inglés. Es lo que impide que una pantalla nueva se
 * quede a medias.</p>
 */
class I18nTest {

    private static final String BASE = "com.codeforge.anuario.i18n.mensajes";

    @BeforeEach
    @AfterEach
    void enCastellano() {
        I18n.fijar(Idioma.ES);
    }

    @Test
    void losTresIdiomasTienenLasMismasClaves() {
        Set<String> castellano = claves(Idioma.ES);
        Set<String> euskera = claves(Idioma.EU);
        Set<String> ingles = claves(Idioma.EN);

        assertTrue(castellano.size() > 80, "el bundle salió con " + castellano.size() + " claves");
        assertEquals(castellano, euskera, "faltan o sobran claves en euskera");
        assertEquals(castellano, ingles, "faltan o sobran claves en inglés");
    }

    @Test
    void traduceEnElIdiomaActivo() {
        assertEquals("Ajustes", I18n.t("barra.ajustes"));

        I18n.fijar(Idioma.EU);
        assertEquals(Idioma.EU, I18n.idioma());
        assertEquals("Ezarpenak", I18n.t("barra.ajustes"));

        I18n.fijar(Idioma.EN);
        assertEquals("Settings", I18n.t("barra.ajustes"));
    }

    @Test
    void elBundleAcompanaAlIdioma() {
        I18n.fijar(Idioma.EN);

        assertEquals("Search by name, alias or place", I18n.bundle().getString("barra.buscar"));
        assertNotNull(I18n.bundle());
    }

    @Test
    void respetaLosAcentos() {
        assertEquals("Contraseña", I18n.t("login.contrasena"));

        I18n.fijar(Idioma.EU);
        assertEquals("Pasahitza", I18n.t("login.contrasena"));
    }

    @Test
    void unaClaveDesconocidaDevuelveLaClave() {
        assertEquals("no.existe.esta", I18n.t("no.existe.esta"));
    }

    @Test
    void componeLosTextosConDatos() {
        assertEquals("9 fichas", I18n.t("listado.referencia", 9));

        I18n.fijar(Idioma.EN);
        assertEquals("9 records", I18n.t("listado.referencia", 9));
    }

    @Test
    void fijarNuloNoCambiaElIdioma() {
        I18n.fijar(Idioma.EU);

        I18n.fijar(null);

        assertEquals(Idioma.EU, I18n.idioma());
    }

    /** Claves de un bundle, leído aparte del servicio para no depender de él. */
    private static Set<String> claves(Idioma idioma) {
        ResourceBundle bundle = ResourceBundle.getBundle(BASE, idioma.locale());
        return new HashSet<>(bundle.keySet());
    }
}
