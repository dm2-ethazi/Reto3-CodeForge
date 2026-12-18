/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de los formatos en castellano.
 *
 * <p>Fijan las decisiones que se repiten en todas las pantallas: mes abreviado,
 * coma decimal, seis decimales en las coordenadas y plurales correctos.</p>
 */
class FormatoTest {

    /** Instante de referencia del catálogo. */
    private static final Instant MOMENTO = Instant.parse("2026-11-26T11:03:36Z");

    /** Comprueba la fecha corta. */
    @Test
    void formateaLaFechaCorta() {
        String fecha = Formato.fecha(MOMENTO);
        assertTrue(fecha.contains("2026"), fecha);
        assertTrue(fecha.contains("nov"), fecha);
        assertEquals("—", Formato.fecha(null));
    }

    /** Comprueba la hora y la fecha con hora. */
    @Test
    void formateaLaHora() {
        assertEquals(5, Formato.hora(MOMENTO).length());
        assertTrue(Formato.fechaHora(MOMENTO).contains("·"));
        assertEquals("—", Formato.hora(null));
    }

    /** Comprueba las longitudes de varita. */
    @Test
    void formateaCentimetros() {
        assertEquals("38 cm", Formato.centimetros(38.0));
        assertEquals("38,5 cm", Formato.centimetros(38.5));
        assertEquals("—", Formato.centimetros(null));
    }

    /** Comprueba las coordenadas con seis decimales y coma. */
    @Test
    void formateaCoordenadas() {
        assertEquals("40,416775", Formato.coordenada(40.416775));
        assertEquals("-3,703790", Formato.coordenada(-3.70379));
    }

    /** Comprueba el plural de las fichas. */
    @Test
    void pluralizaLasFichas() {
        assertEquals("1 ficha", Formato.fichas(1));
        assertEquals("6 fichas", Formato.fichas(6));
        assertEquals("0 fichas", Formato.fichas(0));
    }

    /** Comprueba las iniciales del retrato de respaldo. */
    @Test
    void extraeIniciales() {
        assertEquals("AD", Formato.iniciales("Albus Dumbledore"));
        assertEquals("AD", Formato.iniciales("  albus   dumbledore  "));
        assertEquals("?", Formato.iniciales(null));
        assertEquals("?", Formato.iniciales("   "));
    }

    /** Comprueba el guion de los textos vacíos. */
    @Test
    void sustituyeVacios() {
        assertEquals("—", Formato.oGuion(null));
        assertEquals("—", Formato.oGuion("  "));
        assertEquals("Director", Formato.oGuion("Director"));
    }
}
