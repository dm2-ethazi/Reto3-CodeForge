/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Comprueba que cada estado del semáforo lleva su clase y su texto. */
class EstadoConexionTest {

    @Test
    void cadaEstadoTieneClasePropia() {
        assertEquals("conexion--bien", EstadoConexion.CONECTADA.clase());
        assertEquals("conexion--espera", EstadoConexion.CONECTANDO.clase());
        assertEquals("conexion--mal", EstadoConexion.SIN_CONEXION.clase());
        assertEquals("conexion--sin", EstadoConexion.SIN_COMPROBAR.clase());
        assertNotEquals(EstadoConexion.CONECTADA.clase(), EstadoConexion.SIN_CONEXION.clase());
    }

    @Test
    void elTextoCambiaConElEstado() {
        assertEquals("API conectada", EstadoConexion.CONECTADA.texto());
        assertEquals("Conectando con la API", EstadoConexion.CONECTANDO.texto());
        assertEquals("Sin conexión con la API", EstadoConexion.SIN_CONEXION.texto());
        assertNotEquals(EstadoConexion.CONECTANDO.texto(), EstadoConexion.CONECTADA.texto());
    }

    @Test
    void elTextoEsElQueSeMuestra() {
        assertEquals(EstadoConexion.CONECTADA.texto(), EstadoConexion.CONECTADA.toString());
    }
}
