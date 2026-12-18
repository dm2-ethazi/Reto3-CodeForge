/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.DocumentoXml;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.Medios;
import com.codeforge.anuario.modelo.Personaje;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del servicio del editorial XML.
 *
 * <p>Comprueban la conversión entre el formulario —una entrada por línea y
 * etiquetas por comas— y las listas del contrato, y que la lectura del
 * documento conserva el {@code ETag} con el que después se condiciona la
 * escritura.</p>
 */
class EditorialServicioTest {

    /** Ficha mínima para guardar su editorial. */
    private static final String FICHA = """
            {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
             "nombre":"Albus Dumbledore","casa":"Gryffindor","rol":"Director","alias":[],
             "medios":{"retrato":null,"video":null,"autorretrato":null}}""";

    /** Editorial de prueba. */
    private static final Editorial EDITORIAL = new Editorial(
            List.of("Nació en 1881.", "Dirigió Hogwarts."),
            List.of("La felicidad se halla en los momentos oscuros."),
            List.of("Colecciona calcetines."),
            List.of("director", "fénix"),
            "admin@anuario.local", null);

    /**
     * Las líneas del formulario se limpian sin perder párrafos.
     */
    @Test
    void convierteLineasYEtiquetas() {
        assertEquals(List.of("Uno", "Dos"), EditorialServicio.lineas("  Uno \n\n Dos \r\n"));
        assertEquals(List.of(), EditorialServicio.lineas(null));
        assertEquals(List.of(), EditorialServicio.lineas("  \n "));

        assertEquals("Uno\nDos", EditorialServicio.texto(List.of("Uno", "Dos")));
        assertEquals(List.of("director", "fénix"), EditorialServicio.etiquetas(" director , fénix, director "));
        assertEquals(List.of(), EditorialServicio.etiquetas(null));
        assertEquals("director, fénix", EditorialServicio.etiquetasComoTexto(List.of("director", "fénix")));
    }

    /**
     * El documento llega con su etiqueta y el guardado devuelve la ficha.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void leeLaEtiquetaYGuardaConElla() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/xml/characters/albus-dumbledore",
                    "<personaje><slug>albus-dumbledore</slug></personaje>");
            servidor.cabecera("ETag", "\"77f0607f1c2a\"");
            servidor.json("/api/v1/characters/84d9e815-947c-45be-9670-0bd4aad9748e", FICHA);
            EditorialServicio servicio = new EditorialServicio(new ApiCliente(servidor.ajustes()));

            DocumentoXml documento = servicio.documento("albus-dumbledore");
            assertTrue(documento.conEtiqueta());
            assertEquals("\"77f0607f1c2a\"", documento.etag());

            Personaje guardado = servicio.guardar(personaje(), EDITORIAL);
            assertEquals("Albus Dumbledore", guardado.nombre());
            assertEquals("GET", servidor.ultimoMetodo());
        }
    }

    /**
     * El guardado con etiqueta explícita no vuelve a leer el documento.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void guardaConUnaEtiquetaYaLeida() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/xml/characters/albus-dumbledore", "<personaje/>");
            servidor.json("/api/v1/characters/84d9e815-947c-45be-9670-0bd4aad9748e", FICHA);
            EditorialServicio servicio = new EditorialServicio(new ApiCliente(servidor.ajustes()));

            Personaje guardado = servicio.guardar(personaje(), EDITORIAL, "\"etag-leida\"");

            assertEquals("Albus Dumbledore", guardado.nombre());
            assertEquals("GET", servidor.ultimoMetodo());
        }
    }

    /**
     * Ficha mínima de las pruebas.
     *
     * @return ficha sin editorial ni medios
     */
    private static Personaje personaje() {
        return new Personaje(UUID.fromString("84d9e815-947c-45be-9670-0bd4aad9748e"),
                "albus-dumbledore", "Albus Dumbledore", Casa.GRYFFINDOR, "Director", List.of(),
                null, null, null, null, null, null, null, null, null, null, Medios.oVacios(null), null, null,
                null);
    }
}
