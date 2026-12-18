/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Pruebas de las rutas y la caché de medios.
 *
 * <p>La descarga real necesita el motor de JavaFX para decodificar la imagen;
 * aquí se comprueban las partes que no lo necesitan: la dirección que se pide y
 * que una referencia vacía no lanza ninguna descarga.</p>
 */
class MediosServicioTest {

    /**
     * Compone la dirección completa, con miniatura si se pide.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void componeLasDireccionesDeLosMedios() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            MediosServicio medios = new MediosServicio(new ApiCliente(servidor.ajustes()));

            assertEquals(servidor.base() + "/media/abc", medios.url("/media/abc", false));
            assertEquals(servidor.base() + "/media/abc/miniatura", medios.url("/media/abc", true));
            assertNull(medios.cacheada("/media/abc", false));
        }
    }

    /**
     * Una referencia vacía no crea ningún hilo ni entrega nada.
     *
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void ignoraLasReferenciasVacias() throws Exception {
        try (SoporteHttp servidor = new SoporteHttp()) {
            MediosServicio medios = new MediosServicio(new ApiCliente(servidor.ajustes()));

            medios.pedir(null, true, imagen -> { }, null);
            medios.pedir("   ", false, imagen -> { }, null);
            assertNull(medios.cacheada("   ", true));
        }
    }
}
