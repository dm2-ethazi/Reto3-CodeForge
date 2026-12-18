/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Comprueba el recorte cuadrado central de los retratos. */
class RecortesTest {

    @Test
    void recortaAlCentroUnaFotoApaisada() {
        Rectangle2D ventana = Recortes.centrado(120, 80);

        assertEquals(80, ventana.getWidth(), 0.001);
        assertEquals(80, ventana.getHeight(), 0.001);
        assertEquals(20, ventana.getMinX(), 0.001);
        assertEquals(0, ventana.getMinY(), 0.001);
    }

    @Test
    void recortaAlCentroUnaFotoVertical() {
        Rectangle2D ventana = Recortes.centrado(80, 200);

        assertEquals(80, ventana.getWidth(), 0.001);
        assertEquals(80, ventana.getHeight(), 0.001);
        assertEquals(0, ventana.getMinX(), 0.001);
        assertEquals(60, ventana.getMinY(), 0.001);
    }

    @Test
    void dejaIntactaUnaFotoCuadrada() {
        Rectangle2D ventana = Recortes.centrado(96, 96);

        assertEquals(new Rectangle2D(0, 0, 96, 96), ventana);
    }

    @Test
    void noSeSaleDelLienzo() {
        for (double lado : new double[] {1, 34, 108, 512}) {
            Rectangle2D ventana = Recortes.centrado(lado * 2, lado);

            assertEquals(0, ventana.getMinY(), 0.001);
            assertEquals(lado / 2, ventana.getMinX(), 0.001);
            assertEquals(lado, ventana.getMaxY() - ventana.getMinY(), 0.001);
            assertEquals(lado * 1.5, ventana.getMaxX(), 0.001);
        }
    }

    @Test
    void unaImagenSinTamanoDevuelveVentanaVacia() {
        assertEquals(new Rectangle2D(0, 0, 0, 0), Recortes.centrado(0, 80));
        assertEquals(new Rectangle2D(0, 0, 0, 0), Recortes.centrado(-5, -5));
    }
}
