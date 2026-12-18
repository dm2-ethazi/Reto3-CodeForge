/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import javafx.geometry.Rectangle2D;

/**
 * Recortes de imagen para los retratos.
 *
 * <p>Las fotos llegan en cualquier proporción. Recortar el cuadrado central en
 * lugar de estirarlas evita caras aplastadas y franjas a los lados.</p>
 */
public final class Recortes {

    private Recortes() {
    }

    /**
     * Ventana cuadrada centrada en la imagen.
     *
     * @param ancho ancho de la imagen en píxeles
     * @param alto  alto de la imagen en píxeles
     * @return ventana del lado menor, centrada; vacía si la imagen no tiene tamaño
     */
    public static Rectangle2D centrado(double ancho, double alto) {
        if (ancho <= 0 || alto <= 0) {
            return new Rectangle2D(0, 0, 0, 0);
        }
        double lado = Math.min(ancho, alto);
        return new Rectangle2D((ancho - lado) / 2, (alto - lado) / 2, lado, lado);
    }
}
