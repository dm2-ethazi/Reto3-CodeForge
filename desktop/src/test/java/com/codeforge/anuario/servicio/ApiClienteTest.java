package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.Rol;
import com.codeforge.anuario.modelo.TokenRespuesta;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del cliente HTTP contra un servidor local.
 *
 * <p>Cubren el contrato de ida y vuelta: el cuerpo que se envía al acceso y la
 * traducción del sobre de error del servidor.</p>
 */
class ApiClienteTest {

    /** Respuesta válida de {@code POST /auth/token}. */
    private static final String TOKEN_VALIDO = """
            {"access_token":"jwt.de.prueba","token_type":"bearer","expires_in":1800,
             "rol":"AUROR","correo":"auror@anuario.test"}""";

    /**
     * Comprueba que el acceso envía correo y clave y lee el token.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void enviaCorreoYClaveYLeeElToken() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(200, TOKEN_VALIDO);
            ApiCliente api = new ApiCliente(servidor.ajustes());

            TokenRespuesta token = api.iniciarSesion("auror@anuario.test", "secreta");

            assertEquals("jwt.de.prueba", token.token());
            assertEquals("bearer", token.tipo());
            assertEquals(1800, token.segundos());
            assertEquals(Rol.AUROR, token.rol());
            assertEquals("auror@anuario.test", token.correo());

            JsonNode peticion = servidor.ultimaPeticion();
            assertEquals("auror@anuario.test", peticion.get("correo").asText());
            assertEquals("secreta", peticion.get("clave").asText());
        }
    }

    /**
     * Comprueba que un 401 se convierte en el error del contrato.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void traduceElSobreDeError() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(401, """
                    {"codigo":"NO_AUTENTICADO","mensaje":"Credenciales incorrectas.",
                     "traza_id":"traza-42","detalles":[{"campo":"correo","motivo":"no existe"}]}""");
            ApiCliente api = new ApiCliente(servidor.ajustes());

            ErrorApi error = assertThrows(ErrorApi.class, () -> api.iniciarSesion("nadie@anuario.test", "x"));

            assertEquals(401, error.estado());
            assertEquals("NO_AUTENTICADO", error.codigo());
            assertEquals("Credenciales incorrectas.", error.getMessage());
            assertEquals("traza-42", error.trazaId());
            assertEquals("correo: no existe", error.pista());
        }
    }

    /**
     * Comprueba que un cuerpo que no es JSON conserva el estado HTTP.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void unCuerpoIlegibleConservaElEstado() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(500, "<html>error</html>");
            ApiCliente api = new ApiCliente(servidor.ajustes());

            ErrorApi error = assertThrows(ErrorApi.class, () -> api.iniciarSesion("a@b.test", "x"));

            assertEquals("ERROR_CLIENTE", error.codigo());
            assertTrue(error.getMessage().contains("500"), error.getMessage());
        }
    }

    /**
     * Comprueba que un servidor caído se distingue de un error de la API.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void sinServidorLanzaExcepcionDeConexion() throws Exception {
        SoporteHttp servidor = new SoporteHttp();
        ApiCliente api = new ApiCliente(servidor.ajustes());
        servidor.close();

        assertThrows(ExcepcionConexion.class, () -> api.iniciarSesion("a@b.test", "x"));
    }

    /**
     * Comprueba que una respuesta sin token no se acepta como sesión.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void unaRespuestaSinFormatoSeRechaza() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.responder(200, "no-es-json");
            ApiCliente api = new ApiCliente(servidor.ajustes());

            ErrorApi error = assertThrows(ErrorApi.class, () -> api.iniciarSesion("a@b.test", "x"));

            assertEquals("RESPUESTA_INVALIDA", error.codigo());
        }
    }

    /**
     * Comprueba que el origen mostrado no arrastra la barra final.
     */
    @Test
    void elOrigenSeMuestraSinBarraFinal() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            ApiCliente api = new ApiCliente(servidor.ajustes());
            assertEquals(servidor.base(), api.origen());
        }
    }
}
