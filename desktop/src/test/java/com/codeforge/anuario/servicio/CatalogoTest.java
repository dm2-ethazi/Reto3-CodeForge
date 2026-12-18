/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.CasasRespuesta;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.Orden;
import com.codeforge.anuario.modelo.PaginaPersonajes;
import com.codeforge.anuario.modelo.Personaje;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de las lecturas del catálogo.
 *
 * <p>Comprueban dos cosas: que la consulta que se envía respeta el contrato
 * —nombres de parámetro incluidos— y que la respuesta se interpreta con los
 * tipos del dominio.</p>
 */
class CatalogoTest {

    /** Página con dos fichas. */
    private static final String PAGINA = """
            {"total":7,"pagina":2,"tamano":20,"paginas":1,"elementos":[
              {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
               "nombre":"Albus Dumbledore","casa":"Gryffindor","rol":"Director",
               "alias":["Dumbledore","El director"],"retrato":"/media/aaaa","actualizadoEn":"2026-11-26T11:03:36.592577Z"},
              {"id":"0f0c8a1e-1111-2222-3333-444455556666","slug":"dobby",
               "nombre":"Dobby","casa":"SinCasa","rol":"Elfo doméstico","alias":[],
               "retrato":null,"actualizadoEn":"2026-11-25T09:00:00Z"}]}""";

    /** Ficha completa con editorial. */
    private static final String FICHA = """
            {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
             "nombre":"Albus Dumbledore","casa":"Gryffindor","rol":"Director",
             "alias":["Dumbledore"],"varita":{"madera":"sauco","nucleo":"pluma de fénix","longitudCm":38.0},
             "ubicacionMuggle":{"latitud":40.416775,"longitud":-3.70379,"nombreLugar":"Café de la esquina"},
             "descripcion":"Director de Hogwarts.","medios":{"retrato":"/media/aaaa","video":null,"autorretrato":null},
             "creadoEn":"2026-11-26T11:03:36Z","actualizadoEn":"2026-11-26T11:03:36Z",
             "editorial":{"biografia":["Nació en 1881."],"citas":["Las palabras son magia."],
               "curiosidades":["Colecciona calcetines."],"etiquetas":["director","fénix"],
               "revisionUsuario":"admin@anuario.local","revisionFecha":"2026-11-26T12:00:00Z"}}""";

    /**
     * Comprueba que el listado envía los parámetros del contrato y los lee.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void enviaLosFiltrosYLeeLaPagina() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/characters", PAGINA);
            ApiCliente api = new ApiCliente(servidor.ajustes());

            FiltroPersonajes filtro = new FiltroPersonajes("albus dumbledore", Casa.GRYFFINDOR,
                    "Director", Orden.NOMBRE_DESCENDENTE, 2, 20);
            PaginaPersonajes pagina = api.listar(filtro);

            assertEquals(7, pagina.total());
            assertEquals(2, pagina.pagina());
            assertEquals(1, pagina.paginas());
            assertTrue(pagina.hayAnterior());
            assertFalse(pagina.haySiguiente());
            assertEquals(2, pagina.elementos().size());
            assertEquals("Albus Dumbledore", pagina.elementos().get(0).nombre());
            assertEquals(Casa.GRYFFINDOR, pagina.elementos().get(0).casa());
            assertEquals("Dumbledore, El director", pagina.elementos().get(0).aliasComoTexto());
            assertEquals(Casa.SIN_CASA, pagina.elementos().get(1).casa());

            String consulta = servidor.consulta("/api/v1/characters");
            assertNotNull(consulta);
            assertTrue(consulta.contains("q=albus+dumbledore"), consulta);
            assertTrue(consulta.contains("casa=Gryffindor"), consulta);
            assertTrue(consulta.contains("rol=Director"), consulta);
            assertTrue(consulta.contains("orden=-nombre"), consulta);
            assertTrue(consulta.contains("page=2"), consulta);
            assertTrue(consulta.contains("tamano=20"), consulta);
        }
    }

    /**
     * Comprueba que la ficha se lee completa.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void leeLaFichaCompleta() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/characters/84d9e815-947c-45be-9670-0bd4aad9748e", FICHA);
            ApiCliente api = new ApiCliente(servidor.ajustes());

            Personaje personaje = api.personaje(UUID.fromString("84d9e815-947c-45be-9670-0bd4aad9748e"));

            assertEquals("Albus Dumbledore", personaje.nombre());
            assertEquals(38.0, personaje.varita().longitudCm());
            assertEquals("Café de la esquina", personaje.ubicacionMuggle().nombreLugar());
            assertEquals("/media/aaaa", personaje.medios().retrato());
            assertTrue(personaje.tieneEditorial());
            assertEquals(1, personaje.editorial().citas().size());
            assertEquals("Sauco · núcleo de pluma de fénix · 38 cm", personaje.varita().descripcion());
        }
    }

    /**
     * Comprueba el recuento por casa.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void leeElRecuentoDeCasas() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/casas", """
                    {"casas":[{"casa":"Gryffindor","total":2},{"casa":"SinCasa","total":1}]}""");
            ApiCliente api = new ApiCliente(servidor.ajustes());

            CasasRespuesta casas = api.casas();

            assertEquals(2, casas.totalDe(Casa.GRYFFINDOR));
            assertEquals(1, casas.totalDe(Casa.SIN_CASA));
            assertEquals(0, casas.totalDe(Casa.SLYTHERIN));
        }
    }

    /**
     * Comprueba que las referencias de medios se resuelven contra la API.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void resuelveLasRutasDeLosMedios() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            ApiCliente api = new ApiCliente(servidor.ajustes());

            assertEquals(servidor.base() + "/media/aaaa", api.media("/media/aaaa", false).toString());
            assertEquals(servidor.base() + "/media/aaaa/miniatura", api.media("/media/aaaa", true).toString());
        }
    }

    /**
     * Comprueba la descarga de un binario.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void descargaUnMedio() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            byte[] datos = "png-falso".getBytes(StandardCharsets.UTF_8);
            servidor.binario("/api/v1/media/aaaa", "image/png", datos);
            ApiCliente api = new ApiCliente(servidor.ajustes());

            assertArrayEquals(datos, api.descargar("/media/aaaa", false));
        }
    }
}
