/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del catálogo de idiomas.
 */
class IdiomaTest {

    @Test
    void cadaIdiomaLlevaSuCodigoEtiquetaYLocale() {
        assertEquals("ES", Idioma.ES.codigo());
        assertEquals("es", Idioma.ES.lengua());
        assertEquals("Castellano", Idioma.ES.etiqueta());
        assertEquals(Locale.forLanguageTag("es-ES"), Idioma.ES.locale());

        assertEquals("EU", Idioma.EU.codigo());
        assertEquals("Euskara", Idioma.EU.etiqueta());
        assertEquals(Locale.forLanguageTag("eu-ES"), Idioma.EU.locale());

        assertEquals("EN", Idioma.EN.codigo());
        assertEquals("English", Idioma.EN.etiqueta());
        assertEquals(Locale.forLanguageTag("en-GB"), Idioma.EN.locale());
    }

    @Test
    void reconoceElCodigoYElNombreDeLaLengua() {
        assertEquals(Idioma.EU, Idioma.deCodigo("EU").orElseThrow());
        assertEquals(Idioma.EU, Idioma.deCodigo("eu").orElseThrow());
        assertEquals(Idioma.EN, Idioma.deCodigo(" en ").orElseThrow());
        assertEquals(Idioma.ES, Idioma.deCodigo("es").orElseThrow());
    }

    @Test
    void unCodigoDesconocidoNoDaIdioma() {
        assertTrue(Idioma.deCodigo("de").isEmpty());
        assertTrue(Idioma.deCodigo("").isEmpty());
        assertTrue(Idioma.deCodigo("   ").isEmpty());
        assertTrue(Idioma.deCodigo(null).isEmpty());
    }

    @Test
    void elIdiomaPorDefectoSiempreEsUnoDeLosTres() {
        Idioma defecto = Idioma.porDefecto();

        assertTrue(defecto == Idioma.ES || defecto == Idioma.EU || defecto == Idioma.EN);
    }
}
