/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprueba qué concede cada rol.
 *
 * <p>La pantalla enseña «Nueva ficha» a quien puede escribir y esconde
 * «Importar» y «Caché .anu» a quien no administra; estas pruebas fijan ese
 * reparto para que no se deshaga sin darse cuenta.</p>
 */
class SesionRolTest {

    /**
     * Sesión de prueba con un rol.
     *
     * @param rol permisos que se quieren comprobar
     * @return sesión vigente
     */
    private static Sesion sesion(Rol rol) {
        return new Sesion("jwt.prueba", "cuenta@anuario.local", rol, Instant.now().plusSeconds(600));
    }

    @Test
    @DisplayName("un auror crea y edita fichas, pero no importa ni borra")
    void aurorEscribeSinAdministrar() {
        Sesion auror = sesion(Rol.AUROR);
        assertTrue(auror.puedeEscribir(), "el auror tiene que poder crear fichas");
        assertFalse(auror.esAdmin(), "importar, borrar y el editorial son de administración");
    }

    @Test
    @DisplayName("un visitante solo consulta")
    void visitanteNoEscribe() {
        Sesion visitante = sesion(Rol.VISITANTE);
        assertFalse(visitante.puedeEscribir());
        assertFalse(visitante.esAdmin());
    }

    @Test
    @DisplayName("administración puede escribir y administrar")
    void adminPuedeTodo() {
        Sesion admin = sesion(Rol.ADMIN);
        assertTrue(admin.puedeEscribir());
        assertTrue(admin.esAdmin());
    }
}
