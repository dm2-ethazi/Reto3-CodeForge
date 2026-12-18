/**
 * @author Alain
 */
package com.codeforge.anuario.config;

import com.codeforge.anuario.modelo.Idioma;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreferenciasTest {

    @AfterEach
    void limpiar() {
        Preferencias.borrarServidor();
        Preferencias.borrarIdioma();
    }

    @Test
    void guardaYLeeElIdioma() {
        Preferencias.guardarIdioma(Idioma.EU);

        assertEquals(Idioma.EU, Preferencias.idioma());
    }

    @Test
    void sinIdiomaGuardadoVuelveAlDelSistema() {
        Preferencias.borrarIdioma();

        Idioma esperado = Idioma.porDefecto();

        assertEquals(esperado, Preferencias.idioma());
    }

    @Test
    void avisaSiNoSeIndicaIdioma() {
        assertThrows(IllegalArgumentException.class, () -> Preferencias.guardarIdioma(null));
    }

    @Test
    void guardaYLeeLaDireccion() {
        Preferencias.guardarServidor("https://anuario-api.tailcfa8c2.ts.net/api/v1");
        assertEquals("https://anuario-api.tailcfa8c2.ts.net/api/v1",
                Preferencias.servidor().orElseThrow());
    }

    @Test
    void borrarVuelveAlVacio() {
        Preferencias.guardarServidor("http://127.0.0.1:8000/api/v1");
        Preferencias.borrarServidor();
        assertTrue(Preferencias.servidor().isEmpty());
    }

    @Test
    void validaSoloHttpAbsoluta() {
        assertTrue(Preferencias.valida("https://ejemplo.test/api/v1"));
        assertTrue(Preferencias.valida("http://127.0.0.1:8000/api/v1"));
        assertFalse(Preferencias.valida("localhost:8000"));
        assertFalse(Preferencias.valida("ftp://ejemplo.test"));
        assertFalse(Preferencias.valida(""));
        assertFalse(Preferencias.valida(null));
    }

    @Test
    void guardarUnaDireccionInvalidaFalla() {
        assertThrows(IllegalArgumentException.class,
                () -> Preferencias.guardarServidor("sin-esquema"));
    }
}
