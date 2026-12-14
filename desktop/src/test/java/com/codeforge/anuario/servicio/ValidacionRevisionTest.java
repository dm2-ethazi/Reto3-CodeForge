package com.codeforge.anuario.servicio;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de la validación previa de los datos dudosos.
 *
 * <p>Comprueban que la ventana avisa con las mismas reglas que el servidor y
 * que el texto se canoniza antes de enviarlo: la casa pasa a su forma exacta y
 * la longitud de la varita, a un decimal.</p>
 */
class ValidacionRevisionTest {

    /**
     * La casa y el rol se aceptan sin distinguir mayúsculas y se envían
     * canónicos.
     */
    @Test
    void canonizaCasasYRoles() {
        assertEquals("Gryffindor", ValidacionRevision.validar("casa", "gryffindor").valor());
        assertEquals("Sin casa", ValidacionRevision.validar("casa", "sin casa").valor());
        assertEquals("Profesor", ValidacionRevision.validar("rol", "PROFESOR").valor());
        assertFalse(ValidacionRevision.validar("casa", "Beauxbatons").valido());
        assertFalse(ValidacionRevision.validar("rol", "Fantasma").valido());
    }

    /**
     * El año admite vacío y rechaza lo que está fuera de rango.
     */
    @Test
    void validaElAnioDeNacimiento() {
        assertEquals("1980", ValidacionRevision.validar("anioNacimiento", " 1980 ").valor());
        assertEquals("", ValidacionRevision.validar("anioNacimiento", "").valor());
        assertFalse(ValidacionRevision.validar("anioNacimiento", "900").valido());
        assertFalse(ValidacionRevision.validar("anioNacimiento", "mil").valido());
    }

    /**
     * La longitud de la varita se escribe con coma o con punto y sale con un
     * decimal; el alias largo se rechaza con su propio mensaje.
     */
    @Test
    void validaLaVaritaYElAlias() {
        assertEquals("38.5", ValidacionRevision.validar("varitaLongitudCm", "38,5").valor());
        assertFalse(ValidacionRevision.validar("varitaLongitudCm", "9,5").valido());
        assertFalse(ValidacionRevision.validar("varitaLongitudCm", "45").valido());
        assertFalse(ValidacionRevision.validar("varitaLongitudCm", "larga").valido());
        assertTrue(ValidacionRevision.validar("alias", "Neville Longbottom").valido());
        assertFalse(ValidacionRevision.validar("alias", "a".repeat(61)).valido());
        assertFalse(ValidacionRevision.validar("alias", "  ").valido());
    }

    /**
     * El nombre exige entre 2 y 80 caracteres y el identificador de origen, un
     * UUID.
     */
    @Test
    void validaElNombreYElOrigen() {
        assertTrue(ValidacionRevision.validar("nombre", "Neville Longbottom").valido());
        assertFalse(ValidacionRevision.validar("nombre", "N").valido());
        String origen = UUID.randomUUID().toString();
        assertEquals(origen, ValidacionRevision.validar("origenId", origen).valor());
        assertFalse(ValidacionRevision.validar("origenId", "0000").valido());
    }
}
