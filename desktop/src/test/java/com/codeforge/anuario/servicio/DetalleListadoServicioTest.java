/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.Medios;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.PersonajeResumen;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DetalleListadoServicioTest {

    @Test
    void completaLaPaginaYReutilizaLaCache() {
        UUID uno = UUID.randomUUID();
        UUID dos = UUID.randomUUID();
        UUID roto = UUID.randomUUID();
        AtomicInteger llamadas = new AtomicInteger();
        DetalleListadoServicio servicio = new DetalleListadoServicio(id -> {
            llamadas.incrementAndGet();
            if (id.equals(roto)) {
                throw new CompletionException(new IllegalStateException("sin detalle"));
            }
            return ficha(id);
        });

        Map<UUID, Personaje> primera = servicio.cargar(List.of(resumen(uno), resumen(dos), resumen(roto)));
        assertEquals(2, primera.size());
        assertEquals(3, llamadas.get());
        assertTrue(servicio.cacheado(uno).isPresent());
        assertTrue(servicio.cacheado(roto).isEmpty());

        Map<UUID, Personaje> segunda = servicio.cargar(List.of(resumen(uno), resumen(dos), resumen(roto)));
        assertEquals(2, segunda.size());
        assertEquals(4, llamadas.get(), "los que ya estaban no se vuelven a pedir");
        servicio.close();
    }

    @Test
    void unaPaginaVaciaNoPideNada() {
        AtomicInteger llamadas = new AtomicInteger();
        DetalleListadoServicio servicio = new DetalleListadoServicio(id -> {
            llamadas.incrementAndGet();
            return ficha(id);
        });
        assertTrue(servicio.cargar(List.of()).isEmpty());
        assertEquals(0, llamadas.get());
        servicio.close();
    }

    private static PersonajeResumen resumen(UUID id) {
        return new PersonajeResumen(id, "slug", "Nombre", Casa.GRYFFINDOR, "Rol",
                List.of(), null, Instant.now());
    }

    private static Personaje ficha(UUID id) {
        return new Personaje(id, "slug", "Nombre", Casa.GRYFFINDOR, "Rol", List.of(),
                null, null, null, null, null, null, null, null, null, null, Medios.VACIOS, Instant.now(),
                Instant.now(), null);
    }
}
