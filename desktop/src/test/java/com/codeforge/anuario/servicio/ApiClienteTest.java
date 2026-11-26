package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.ImportacionResultado;
import com.codeforge.anuario.modelo.ImportacionSolicitud;
import com.codeforge.anuario.modelo.Orden;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.Rol;
import com.codeforge.anuario.modelo.TokenRespuesta;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    // --- Escrituras ---------------------------------------------------------

    /**
     * Comprueba que las escrituras llevan el token y el verbo correcto.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void lasEscriturasLlevanElToken() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/characters", 201, FICHA);
            ApiCliente api = new ApiCliente(servidor.ajustes());
            api.usarToken("jwt.prueba");
            ObjectNode cuerpo = new ObjectMapper().createObjectNode()
                    .put("nombre", "Nueva Ficha")
                    .put("casa", "Gryffindor");

            Personaje creado = api.crearPersonaje(cuerpo);

            assertEquals(FICHA_ID, creado.id());
            assertEquals("POST", servidor.ultimoMetodo());
            assertEquals("Bearer jwt.prueba", servidor.ultimaAutorizacion());
            assertEquals("Nueva Ficha", servidor.ultimaPeticion().get("nombre").asText());
        }
    }

    /**
     * Comprueba que el parche usa {@code PATCH} en la ruta de la ficha.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void elParcheUsaPatchSobreLaFicha() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            String ruta = "/api/v1/characters/" + FICHA_ID;
            servidor.json(ruta, FICHA);
            ApiCliente api = new ApiCliente(servidor.ajustes());
            ObjectNode parche = new ObjectMapper().createObjectNode().put("rol", "Director");

            api.parchearPersonaje(FICHA_ID, parche);

            assertEquals("PATCH", servidor.ultimoMetodo());
            assertEquals("Director", servidor.ultimaPeticion().get("rol").asText());
        }
    }

    /**
     * Comprueba que el borrado acepta la respuesta sin cuerpo.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void elBorradoAceptaElNoContenido() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");
            servidor.json("/api/v1/characters/" + id, 204, "");
            ApiCliente api = new ApiCliente(servidor.ajustes());
            api.usarToken("jwt.prueba");

            api.eliminarPersonaje(id);

            assertEquals("DELETE", servidor.ultimoMetodo());
            assertEquals("Bearer jwt.prueba", servidor.ultimaAutorizacion());
        }
    }

    /**
     * Comprueba el formulario de subida de medios.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void elMedioViajaComoFormularioMultipart() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/characters/" + FICHA_ID + "/imagen", 201, FICHA);
            ApiCliente api = new ApiCliente(servidor.ajustes());

            api.subirMedio(FICHA_ID, "imagen", "cara.png", "image/png",
                    "PNG-DE-PRUEBA".getBytes(StandardCharsets.UTF_8));

            assertTrue(servidor.ultimoTipo().startsWith("multipart/form-data; boundary="),
                    servidor.ultimoTipo());
            String cuerpo = servidor.ultimoCuerpo();
            assertTrue(cuerpo.contains("name=\"archivo\""), cuerpo);
            assertTrue(cuerpo.contains("filename=\"cara.png\""), cuerpo);
            assertTrue(cuerpo.contains("Content-Type: image/png"), cuerpo);
            assertTrue(cuerpo.contains("PNG-DE-PRUEBA"), cuerpo);
        }
    }

    /**
     * Comprueba que la exportación manda los filtros y devuelve los bytes.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void laExportacionLlevaLosFiltros() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            byte[] csv = "id,nombre\n84d9,Albus\n".getBytes(StandardCharsets.UTF_8);
            servidor.binario("/api/v1/export/csv", "text/csv; charset=utf-8", csv);
            ApiCliente api = new ApiCliente(servidor.ajustes());

            byte[] datos = api.exportarCsv(new FiltroPersonajes("dum", Casa.GRYFFINDOR, null,
                    Orden.NOMBRE, 1, 20));

            assertEquals("id,nombre\n84d9,Albus\n", new String(datos, StandardCharsets.UTF_8));
            assertEquals("q=dum&casa=Gryffindor&orden=nombre", servidor.consulta("/api/v1/export/csv"));
        }
    }

    /**
     * Comprueba la solicitud de importación y la lectura de candidatos.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void laImportacionEnviaLaBusquedaYLeeCandidatos() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/import/potterdb", """
                    {"importados":0,"actualizados":0,"conservados":0,"reutilizados":0,
                     "descartados":0,"origen":"potterdb",
                     "candidatos":[{"slug":"albus-dumbledore","nombre":"Albus Dumbledore"}]}""");
            ApiCliente api = new ApiCliente(servidor.ajustes());

            ImportacionResultado informe = api.importarPotterDb(
                    ImportacionSolicitud.buscando("Dumbledore", Casa.GRYFFINDOR, 5));

            assertTrue(informe.hayCandidatos());
            assertEquals("albus-dumbledore", informe.candidatos().get(0).slug());
            JsonNode peticion = servidor.ultimaPeticion();
            assertEquals("Dumbledore", peticion.get("busqueda").asText());
            assertEquals("Gryffindor", peticion.get("casa").asText());
            assertEquals(5, peticion.get("maximo").asInt());
            assertFalse(peticion.get("forzarOrigen").asBoolean());
        }
    }

    /** Identificador de la ficha de prueba. */
    private static final UUID FICHA_ID = UUID.fromString("84d9e815-947c-45be-9670-0bd4aad9748e");

    /** Ficha mínima que devuelve el servidor al guardar. */
    private static final String FICHA = """
            {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"nueva-ficha",
             "nombre":"Nueva Ficha","casa":"Gryffindor","alias":[]}""";
}
