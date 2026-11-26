package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.DatosFicha;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de los cuerpos de escritura.
 *
 * <p>Comprueban lo que distingue un alta de un parche: el alta manda todo lo
 * rellenado y el parche solo las diferencias, con {@code null} explícito cuando
 * se vacía un campo. Son las reglas que evitan que dos ediciones simultáneas se
 * pisen.</p>
 */
class FichaServicioTest {

    /** Constructor de los cuerpos esperados. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Servicio con un cliente que no se llega a usar. */
    private final FichaServicio servicio = new FichaServicio(
            new ApiCliente(new com.codeforge.anuario.config.AjustesCliente(
                    java.net.URI.create("http://127.0.0.1:1/api/v1"),
                    java.time.Duration.ofMillis(200), java.time.Duration.ofMillis(200))));

    /**
     * El alta envía casa, alias, varita y ubicación.
     */
    @Test
    void elAltaIncluyeTodosLosDatos() {
        DatosFicha datos = new DatosFicha("Albus Dumbledore", "albus-dumbledore", Casa.GRYFFINDOR, "Director",
                List.of("Dumbledore", "El director"), "Director de Hogwarts",
                "Sauco", "Pluma de fénix", 38.0, new UbicacionMuggle(51.75, -1.25, "The Eagle and Child"));

        JsonNode cuerpo = servicio.alta(datos);

        assertEquals("Albus Dumbledore", cuerpo.get("nombre").asText());
        assertEquals("albus-dumbledore", cuerpo.get("slug").asText());
        assertEquals("Gryffindor", cuerpo.get("casa").asText());
        assertEquals("Director", cuerpo.get("rol").asText());
        assertEquals(2, cuerpo.get("alias").size());
        assertEquals("Sauco", cuerpo.get("varita").get("madera").asText());
        assertEquals(38.0, cuerpo.get("varita").get("longitudCm").asDouble());
        assertEquals("The Eagle and Child", cuerpo.get("ubicacionMuggle").get("nombreLugar").asText());
        assertEquals("Director de Hogwarts", cuerpo.get("descripcion").asText());
    }

    /**
     * El parche de un solo cambio lleva solo ese campo.
     */
    @Test
    void elParcheLlevaSoloLoQueCambia() {
        DatosFicha original = datos();
        DatosFicha nuevos = new DatosFicha(original.nombre(), original.slug(), original.casa(), original.rol(),
                original.alias(), "Otra descripción.", original.madera(), original.nucleo(),
                original.longitudCm(), original.ubicacion());

        JsonNode parche = servicio.parche(original, nuevos);

        assertEquals(1, parche.size(), parche.toString());
        assertEquals("Otra descripción.", parche.get("descripcion").asText());
    }

    /**
     * Vaciar el rol se envía como nulo, no como cadena vacía.
     */
    @Test
    void vaciarElRolSeEnviaComoNulo() {
        DatosFicha original = datos();
        DatosFicha nuevos = new DatosFicha(original.nombre(), original.slug(), original.casa(), null,
                original.alias(), original.descripcion(), original.madera(), original.nucleo(),
                original.longitudCm(), original.ubicacion());

        JsonNode parche = servicio.parche(original, nuevos);

        assertEquals(1, parche.size(), parche.toString());
        assertTrue(parche.get("rol").isNull());
    }

    /**
     * Quitar la varita se envía como nulo.
     */
    @Test
    void quitarLaVaritaSeEnviaComoNulo() {
        DatosFicha original = datos();
        DatosFicha nuevos = new DatosFicha(original.nombre(), original.slug(), original.casa(), original.rol(),
                original.alias(), original.descripcion(), null, null, null, original.ubicacion());

        JsonNode parche = servicio.parche(original, nuevos);

        assertEquals(1, parche.size(), parche.toString());
        assertTrue(parche.get("varita").isNull());
    }

    /**
     * Sin diferencias no se llama al servidor.
     */
    @Test
    void sinCambiosNoSeLlamaAlServidor() {
        DatosFicha original = datos();
        JsonNode parche = servicio.parche(original, datos());

        assertEquals(0, parche.size(), parche.toString());
        ErrorApi error = assertThrows(ErrorApi.class,
                () -> servicio.actualizar(UUID.randomUUID(), original, datos()));
        assertEquals("No hay cambios que guardar.", error.getMessage());
    }

    /**
     * Los alias del formulario se limpian y se deduplican.
     */
    @Test
    void losAliasSeLimpianYSeDeduplican() {
        assertEquals(List.of("Dumbledore", "El director"),
                FichaServicio.aliasDesde(" Dumbledore , , El director, Dumbledore "));
        assertTrue(FichaServicio.aliasDesde("  ").isEmpty());
        assertEquals("Dumbledore, El director",
                FichaServicio.aliasComoTexto(List.of("Dumbledore", "El director")));
    }

    /**
     * El alta mínima no envía los campos que no se rellenaron.
     */
    @Test
    void elAltaMinimaOmiteLosCamposVacios() {
        DatosFicha datos = new DatosFicha("Dobby", null, Casa.SIN_CASA, null, List.of(),
                null, null, null, null, null);

        JsonNode cuerpo = servicio.alta(datos);

        assertEquals(2, cuerpo.size(), cuerpo.toString());
        assertEquals("SinCasa", cuerpo.get("casa").asText());
        assertFalse(cuerpo.has("slug"));
        assertFalse(cuerpo.has("varita"));
        assertFalse(cuerpo.has("ubicacionMuggle"));
    }

    /**
     * El parche cubre casa, alias, descripción, varita y ubicación vacías.
     */
    @Test
    void elParcheCubreTodosLosCampos() {
        DatosFicha original = datos();
        DatosFicha nuevos = new DatosFicha(original.nombre(), original.slug(), Casa.SLYTHERIN,
                original.rol(), List.of("Albus"), null, null, null, null, null);

        JsonNode parche = servicio.parche(original, nuevos);

        assertEquals(5, parche.size(), parche.toString());
        assertEquals("Slytherin", parche.get("casa").asText());
        assertEquals(1, parche.get("alias").size());
        assertTrue(parche.get("descripcion").isNull());
        assertTrue(parche.get("varita").isNull());
        assertTrue(parche.get("ubicacionMuggle").isNull());
    }

    /**
     * Una varita con otra medida viaja completa en el parche.
     */
    @Test
    void elParcheIncluyeLaVaritaCambiada() {
        DatosFicha original = datos();
        DatosFicha nuevos = new DatosFicha(original.nombre(), original.slug(), original.casa(), original.rol(),
                original.alias(), original.descripcion(), original.madera(), original.nucleo(), 39.0,
                original.ubicacion());

        JsonNode parche = servicio.parche(original, nuevos);

        assertEquals(1, parche.size(), parche.toString());
        assertEquals(39.0, parche.get("varita").get("longitudCm").asDouble());
        assertEquals("Sauco", parche.get("varita").get("madera").asText());
    }

    /**
     * El parche real viaja al servidor y devuelve la ficha guardada.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void actualizarEnviaElParche() throws Exception {
        DatosFicha original = datos();
        DatosFicha nuevos = new DatosFicha("Albus Percival Wulfric Brian Dumbledore", original.slug(),
                original.casa(), original.rol(), original.alias(), original.descripcion(),
                original.madera(), original.nucleo(), original.longitudCm(), original.ubicacion());
        UUID id = UUID.fromString("84d9e815-947c-45be-9670-0bd4aad9748e");
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/characters/" + id, """
                    {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
                     "nombre":"Albus Percival Wulfric Brian Dumbledore","casa":"Gryffindor"}""");
            FichaServicio conRed = new FichaServicio(new ApiCliente(servidor.ajustes()));

            Personaje guardado = conRed.actualizar(id, original, nuevos);

            assertEquals("Albus Percival Wulfric Brian Dumbledore", guardado.nombre());
            assertEquals("PATCH", servidor.ultimoMetodo());
            assertTrue(servidor.ultimoCuerpo().contains("Percival"), servidor.ultimoCuerpo());
        }
    }

    /**
     * La ficha de partida de las pruebas.
     *
     * @return datos equivalentes a la ficha sembrada de Dumbledore
     */
    private static DatosFicha datos() {
        return new DatosFicha("Albus Dumbledore", "albus-dumbledore", Casa.GRYFFINDOR, "Director",
                List.of("Dumbledore", "El director"), "Director de Hogwarts",
                "Sauco", "Pluma de fénix", 38.0, new UbicacionMuggle(51.75, -1.25, "The Eagle and Child"));
    }

    /**
     * Comprueba que los datos de una ficha se leen sin perder la varita.
     */
    @Test
    void losDatosSalenDeLaFichaDelServidor() throws Exception {
        String ficha = """
                {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
                 "nombre":"Albus Dumbledore","casa":"Gryffindor","rol":"Director","alias":["Dumbledore"],
                 "varita":{"madera":"sauco","nucleo":"pluma de fénix","longitudCm":38.0},
                 "ubicacionMuggle":{"latitud":51.75,"longitud":-1.25,"nombreLugar":"The Eagle and Child"},
                 "medios":{"retrato":null,"video":null,"autorretrato":null}}""";
        Personaje personaje = JSON.readValue(ficha, Personaje.class);

        DatosFicha datos = DatosFicha.desde(personaje);

        assertEquals("sauco", datos.madera());
        assertEquals("pluma de fénix", datos.nucleo());
        assertEquals(38.0, datos.longitudCm());
        assertEquals("The Eagle and Child", datos.ubicacion().nombreLugar());
        assertFalse(servicio.parche(datos, datos).size() > 0);
    }
}
