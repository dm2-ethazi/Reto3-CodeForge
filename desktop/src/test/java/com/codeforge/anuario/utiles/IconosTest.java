/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import javafx.scene.shape.SVGPath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconosTest {

    @Test
    void losIconosDeLaMaquetaTienenTrazo() {
        for (String nombre : new String[]{"buscar", "recargar", "ajustes", "ayuda", "usuario",
                "mas", "imagen", "play", "mapa", "papelera", "pdf", "csv", "cerrar", "check"}) {
            SVGPath camino = Iconos.glifo(nombre);
            assertFalse(camino.getContent().isBlank(), nombre);
            assertTrue(camino.getStyleClass().contains("ico"), nombre);
        }
    }

    @Test
    void unIconoDesconocidoFalla() {
        assertThrows(IllegalArgumentException.class, () -> Iconos.glifo("no-existe"));
    }
}
