/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

import java.util.Map;

/**
 * Iconos de trazo de la maqueta.
 *
 * <p>Los dibujos son los mismos {@code <symbol>} del HTML de referencia,
 * guardados como trazados de 24 × 24. Se pintan con relleno transparente y
 * trazo del color que indique la hoja de estilo, de modo que heredan el tono
 * del sitio donde se colocan.</p>
 */
public final class Iconos {

    /** Trazados de 24 × 24 tomados de la maqueta. */
    private static final Map<String, String> TRAZOS = Map.ofEntries(
            Map.entry("buscar", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14M16.4 16.4 21 21"),
            Map.entry("recargar", "M20 12a8 8 0 1 1-2.6-5.9M20 4v4.5h-4.5"),
            Map.entry("ajustes", "M3 8h11M18 8h3M3 16h4M11 16h10M16 5.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4M9 13.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4"),
            Map.entry("ayuda", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M9.6 9.6a2.5 2.5 0 1 1 3.3 2.4c-.7.3-1.1.9-1.1 1.6v.5M11.8 17h.01"),
            Map.entry("usuario", "M12 4.4a3.6 3.6 0 1 0 0 7.2 3.6 3.6 0 0 0 0-7.2M4.5 20a7.5 7.5 0 0 1 15 0"),
            Map.entry("mas", "M12 5v14M5 12h14"),
            Map.entry("imagen", "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2M8.5 7.9a1.6 1.6 0 1 0 0 3.2 1.6 1.6 0 0 0 0-3.2M21 15l-4.5-4.5L8 19"),
            Map.entry("play", "M8 5v14l11-7Z"),
            Map.entry("mapa", "M12 21s7-6.2 7-11a7 7 0 1 0-14 0c0 4.8 7 11 7 11M12 7.4a2.6 2.6 0 1 0 0 5.2 2.6 2.6 0 0 0 0-5.2"),
            Map.entry("papelera", "M4 7h16M9 7V4.8h6V7M6.5 7l1 12.2h9l1-12.2"),
            Map.entry("pdf", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8ZM14 3v5h5M9 13h6M9 17h4"),
            Map.entry("csv", "M12 3v11M8 10.5 12 14.5l4-4M4 17v3h16v-3"),
            Map.entry("izquierda", "m14 6-6 6 6 6"),
            Map.entry("derecha", "m10 6 6 6-6 6"),
            Map.entry("cerrar", "M6 6 18 18M18 6 6 18"),
            Map.entry("check", "m5 13 4.5 4.5L19 7"),
            Map.entry("aviso", "M12 3.5 21.5 20h-19ZM12 9.5v4.6M12 17.2h.01"),
            Map.entry("ojo", "M1.8 12S5.8 5 12 5s10.2 7 10.2 7-4 7-10.2 7S1.8 12 1.8 12ZM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6"),
            Map.entry("ojo-tachado", "M4 4 20 20M9.9 5.4A9.9 9.9 0 0 1 12 5c6.2 0 10.2 7 10.2 7a20 20 0 0 1-3.4 4.3M6.3 7.5A20 20 0 0 0 1.8 12S5.8 19 12 19a9.6 9.6 0 0 0 4-.9M9.9 9.9a3 3 0 0 0 4.2 4.2"),
            Map.entry("xml", "M8 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-3M14 3h7v7M21 3 10 14"),
            Map.entry("carpeta", "M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z")
    );

    private Iconos() {
    }

    /**
     * Crea un icono de 24 × 24 con el trazo indicado.
     *
     * @param nombre clave del dibujo
     * @return trazado listo para usar como gráfico
     * @throws IllegalArgumentException si el icono no existe
     */
    public static SVGPath glifo(String nombre) {
        String trazo = TRAZOS.get(nombre);
        if (trazo == null) {
            throw new IllegalArgumentException("Icono desconocido: " + nombre);
        }
        SVGPath camino = new SVGPath();
        camino.setContent(trazo);
        camino.getStyleClass().add("ico");
        camino.setFill(Color.TRANSPARENT);
        camino.setStroke(Color.web("#3B4046"));
        camino.setStrokeWidth(1.75);
        camino.setMouseTransparent(true);
        return camino;
    }

    /**
     * Crea un icono cuadrado del tamaño pedido.
     *
     * <p>El trazado mide siempre 24 px; se escala dentro de una caja fija para
     * que la composición no cambie de tamaño al ajustar la escala tipográfica.</p>
     *
     * @param nombre clave del dibujo
     * @param tamano lado en píxeles
     * @param claro  {@code true} para trazo de pergamino, {@code false} para noche
     * @return caja con el icono centrado
     */
    public static StackPane icono(String nombre, double tamano, boolean claro) {
        SVGPath camino = glifo(nombre);
        camino.getStyleClass().add(claro ? "ico--claro" : "ico--oscuro");
        camino.setStroke(Color.web(claro ? "#F2E8D5" : "#3B4046"));
        double escala = tamano / 24d;
        camino.setScaleX(escala);
        camino.setScaleY(escala);
        StackPane caja = new StackPane(camino);
        caja.setMinSize(tamano, tamano);
        caja.setPrefSize(tamano, tamano);
        caja.setMaxSize(tamano, tamano);
        caja.setMouseTransparent(true);
        return caja;
    }
}
