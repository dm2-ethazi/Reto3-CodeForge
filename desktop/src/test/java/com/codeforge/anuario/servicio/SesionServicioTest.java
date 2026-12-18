/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.Idioma;
import com.codeforge.anuario.modelo.Rol;
import com.codeforge.anuario.modelo.Sesion;
import com.codeforge.anuario.utiles.I18n;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del servicio que guarda la sesión.
 *
 * <p>Verifican la caducidad calculada a partir de {@code expires_in} y la
 * traducción de rol a permisos de interfaz.</p>
 */
class SesionServicioTest {

    /**
     * Comprueba que la sesión de administración dura lo que dice el servidor.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void guardaLaSesionConSuCaducidad() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(200, """
                    {"access_token":"jwt.admin","token_type":"bearer","expires_in":1800,
                     "rol":"ADMIN","correo":"admin@anuario.test"}""");
            SesionServicio servicio = new SesionServicio(new ApiCliente(servidor.ajustes()));

            Sesion sesion = servicio.entrar("admin@anuario.test", "secreta");

            assertEquals("jwt.admin", sesion.token());
            assertEquals("admin@anuario.test", sesion.correo());
            assertEquals(Rol.ADMIN, sesion.rol());
            assertTrue(sesion.esAdmin());
            assertTrue(sesion.puedeEscribir());
            assertFalse(sesion.caducada());
            assertTrue(sesion.vigenciaRestante().compareTo(Duration.ofMinutes(29)) > 0);
            assertTrue(servicio.vigente());
            assertEquals(sesion, servicio.sesion().orElseThrow());
        }
    }

    /**
     * Comprueba que un visitante no recibe permisos de escritura.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void elVisitanteNoEscribe() throws Exception {
        // El idioma de la máquina decide la etiqueta: la prueba fija el suyo.
        Idioma previo = I18n.idioma();
        I18n.fijar(Idioma.ES);
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(200, """
                    {"access_token":"jwt.visitante","token_type":"bearer","expires_in":1800,
                     "rol":"VISITANTE","correo":"visita@anuario.test"}""");
            SesionServicio servicio = new SesionServicio(new ApiCliente(servidor.ajustes()));

            Sesion sesion = servicio.entrar("visita@anuario.test", "secreta");

            assertFalse(sesion.puedeEscribir());
            assertFalse(sesion.esAdmin());
            assertEquals("Visitante", sesion.rol().etiqueta());
        } finally {
            I18n.fijar(previo);
        }
    }

    /**
     * Comprueba que un token vacío se rechaza aunque el estado sea 200.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void rechazaUnTokenVacio() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(200, """
                    {"access_token":"","token_type":"bearer","expires_in":1800,
                     "rol":"AUROR","correo":"auror@anuario.test"}""");
            SesionServicio servicio = new SesionServicio(new ApiCliente(servidor.ajustes()));

            ErrorApi error = assertThrows(ErrorApi.class, () -> servicio.entrar("auror@anuario.test", "x"));

            assertEquals("RESPUESTA_INVALIDA", error.codigo());
            assertTrue(servicio.sesion().isEmpty());
            assertFalse(servicio.vigente());
        }
    }

    /**
     * Comprueba que cerrar sesión olvida el token.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void salirOlvidaLaSesion() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(200, """
                    {"access_token":"jwt.auror","token_type":"bearer","expires_in":1800,
                     "rol":"AUROR","correo":"auror@anuario.test"}""");
            SesionServicio servicio = new SesionServicio(new ApiCliente(servidor.ajustes()));
            servicio.entrar("auror@anuario.test", "secreta");

            servicio.salir();

            assertTrue(servicio.sesion().isEmpty());
            assertFalse(servicio.vigente());
        }
    }
}
