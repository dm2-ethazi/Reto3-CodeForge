/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de las invariantes de los modelos del anuario.
 *
 * <p>Los formularios y los servicios dan por hecho que las listas nunca son
 * nulas, que una casa ausente es {@code SinCasa} y que los filtros rechazan
 * páginas imposibles antes de llegar al servidor. Estas pruebas fijan esas
 * reglas.</p>
 */
class ModeloTest {

    /**
     * El resumen de importación cuenta solo lo que no es cero.
     */
    @Test
    void resumeLaImportacion() {
        ImportacionResultado vacio = new ImportacionResultado(0, 0, 0, 0, 0, "PotterDB", 0, null,
                null, null);
        assertEquals("Sin cambios.", vacio.resumen());
        assertFalse(vacio.hayCandidatos());
        assertFalse(vacio.hayPendientes());
        assertEquals(List.of(), vacio.candidatos());
        assertEquals(List.of(), vacio.pendientes());

        ImportacionResultado lleno = new ImportacionResultado(1, 2, 0, 3, 4, "PotterDB", 1,
                List.of(new ImportacionResultado.Candidato("albus-dumbledore", "Albus Dumbledore")),
                List.of(new PendienteRevision(UUID.randomUUID(), "alias", "Neville Longbottom",
                        null, "SOBRE_LIMITE", List.of(), "PENDIENTE")), null);
        assertEquals("1 importado · 2 actualizados · 3 medios reutilizados · 4 descartados",
                lleno.resumen());
        assertTrue(lleno.hayCandidatos());
        assertTrue(lleno.hayPendientes());
        assertEquals("SOBRE_LIMITE", lleno.pendientes().get(0).motivo());
        assertEquals("Albus Dumbledore  ·  albus-dumbledore", lleno.candidatos().get(0).toString());
    }

    /**
     * El filtro limpia textos y rechaza páginas fuera de rango.
     */
    @Test
    void normalizaElFiltro() {
        FiltroPersonajes inicial = FiltroPersonajes.inicial();
        assertEquals(1, inicial.pagina());
        assertEquals(FiltroPersonajes.TAMANO_POR_DEFECTO, inicial.tamano());
        assertEquals(Orden.NOMBRE, inicial.orden());
        assertNull(inicial.q());

        FiltroPersonajes limpio = new FiltroPersonajes("  Dumbledore  ", null, "  Director ", null, 2, 10);
        assertEquals("Dumbledore", limpio.q());
        assertEquals("Director", limpio.rol());
        assertEquals(Orden.NOMBRE, limpio.orden());
        assertEquals(3, limpio.enPagina(3).pagina());
        assertNull(new FiltroPersonajes("   ", null, "  ", null, 1, 20).q());

        assertThrows(IllegalArgumentException.class,
                () -> new FiltroPersonajes(null, null, null, null, 0, 20));
        assertThrows(IllegalArgumentException.class,
                () -> new FiltroPersonajes(null, null, null, null, 1, 101));
    }

    /**
     * La solicitud de importación valida el máximo y limpia sus textos.
     */
    @Test
    void validaLaSolicitudDeImportacion() {
        ImportacionSolicitud buscando = ImportacionSolicitud.buscando("  Dumbledore ", Casa.GRYFFINDOR, 10);
        assertEquals("Dumbledore", buscando.busqueda());
        assertNull(buscando.slug());
        assertFalse(buscando.forzarOrigen());

        ImportacionSolicitud ficha = ImportacionSolicitud.ficha(" albus-dumbledore ");
        assertEquals("albus-dumbledore", ficha.slug());
        assertNull(ficha.busqueda());

        assertThrows(IllegalArgumentException.class,
                () -> new ImportacionSolicitud(null, null, null, 0, false));
        assertThrows(IllegalArgumentException.class,
                () -> new ImportacionSolicitud(null, null, null, 21, false));
    }

    /**
     * La fila del listado exige identidad y normaliza lo opcional.
     */
    @Test
    void validaLaFilaDelListado() {
        UUID id = UUID.randomUUID();
        PersonajeResumen fila = new PersonajeResumen(id, "dobby", "Dobby", null, null, null, null, null);

        assertEquals(Casa.SIN_CASA, fila.casa());
        assertEquals(List.of(), fila.alias());
        assertEquals("", fila.aliasComoTexto());

        assertThrows(IllegalArgumentException.class,
                () -> new PersonajeResumen(null, "x", "X", Casa.SIN_CASA, null, null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new PersonajeResumen(id, "x", " ", Casa.SIN_CASA, null, null, null, null));
    }

    /**
     * El editorial normaliza sus listas y sabe si tiene contenido.
     */
    @Test
    void normalizaElEditorial() {
        Editorial vacio = new Editorial(null, null, null, null, null, null);
        assertFalse(vacio.hayContenido());
        assertEquals(List.of(), vacio.biografia());

        Editorial lleno = new Editorial(List.of("Biografía"), null, null, List.of("etiqueta"), null, null);
        assertTrue(lleno.hayContenido());
    }

    /**
     * La ficha exige nombre y completa los medios ausentes.
     */
    @Test
    void validaLaFichaCompleta() {
        assertThrows(IllegalArgumentException.class,
                () -> new Personaje(null, "x", " ", Casa.SIN_CASA, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null, null, null));

        Personaje ficha = new Personaje(null, "dobby", "Dobby", null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null);
        assertEquals(Casa.SIN_CASA, ficha.casa());
        assertEquals(List.of(), ficha.alias());
        assertEquals(Medios.oVacios(null), ficha.medios());
        assertFalse(ficha.tieneEditorial());
    }

    /**
     * La foto que se enseña es la subida a mano y, si no hay, el retrato que
     * trajo la importación.
     */
    @Test
    void prefiereLaFotoSubida() {
        assertEquals("/media/propia", new Medios("/media/catalogo", null, "/media/propia").foto());
        assertEquals("/media/catalogo", new Medios("/media/catalogo", null, "  ").foto());
        assertEquals("/media/propia", new Medios(null, null, "/media/propia").foto());
        assertNull(Medios.VACIOS.foto());
    }
}
