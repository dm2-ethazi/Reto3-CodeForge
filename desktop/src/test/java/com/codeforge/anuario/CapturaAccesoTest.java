/**
 * @author Alain
 */
package com.codeforge.anuario;

import com.codeforge.anuario.config.AjustesCliente;
import com.codeforge.anuario.controlador.LoginControlador;
import com.codeforge.anuario.navegacion.Navegacion;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.SesionServicio;
import com.codeforge.anuario.utiles.Fuentes;
import com.codeforge.anuario.utiles.I18n;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dibuja la pantalla de acceso fuera de la ventana y la guarda como PNG.
 *
 * <p>No se ejecuta en la integración continua: necesita un servidor gráfico y
 * solo sirve para revisar el resultado visual. Se lanza a mano con
 * {@code ./mvnw test -Dtest=CapturaAccesoTest -Danuario.captura=true}.</p>
 */
class CapturaAccesoTest {

    /**
     * Genera {@code target/capturas/login.png} con la vista real.
     *
     * @throws Exception si el motor gráfico no está disponible
     */
    @Test
    @EnabledIfSystemProperty(named = "anuario.captura", matches = "true")
    void dibujaElAcceso() throws Exception {
        Path destino = Path.of("target", "capturas", "login.png");
        Files.createDirectories(destino.getParent());
        List<Throwable> fallos = new CopyOnWriteArrayList<>();
        CountDownLatch fin = new CountDownLatch(1);

        Platform.startup(() -> { });
        Platform.runLater(() -> {
            try {
                Fuentes.cargar();
                ApiCliente api = new ApiCliente(AjustesCliente.porDefecto());
                SesionServicio sesion = new SesionServicio(api);
                Navegacion navegacion = new Navegacion(api, sesion);
                LoginControlador controlador = new LoginControlador(navegacion, sesion, api);
                FXMLLoader cargador = new FXMLLoader(
                        Objects.requireNonNull(getClass().getResource("/com/codeforge/anuario/vista/login.fxml")));
                cargador.setControllerFactory(tipo -> controlador);
                cargador.setResources(I18n.bundle());
                Parent raiz = cargador.load();
                Scene escena = new Scene(raiz, 900, 560);
                escena.getStylesheets().add(Objects.requireNonNull(
                        getClass().getResource("/com/codeforge/anuario/estilos/anuario.css")).toExternalForm());
                raiz.applyCss();
                raiz.layout();
                WritableImage imagen = escena.snapshot(null);
                ImageIO.write(aImagen(imagen), "png", destino.toFile());
            } catch (Throwable fallo) {
                fallos.add(fallo);
            } finally {
                fin.countDown();
            }
        });

        assertTrue(fin.await(30, TimeUnit.SECONDS), "La captura no terminó a tiempo.");
        if (!fallos.isEmpty()) {
            throw new AssertionError("No se pudo dibujar la vista", fallos.get(0));
        }
        assertTrue(Files.size(destino) > 10_000, "La imagen guardada está vacía.");
    }

    /**
     * Copia la imagen de JavaFX a una imagen de AWT para poder escribir el PNG.
     *
     * @param imagen imagen renderizada
     * @return imagen equivalente en AWT
     */
    private static BufferedImage aImagen(WritableImage imagen) {
        int ancho = (int) imagen.getWidth();
        int alto = (int) imagen.getHeight();
        BufferedImage buffer = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_ARGB);
        PixelReader lector = imagen.getPixelReader();
        for (int y = 0; y < alto; y++) {
            for (int x = 0; x < ancho; x++) {
                buffer.setRGB(x, y, lector.getArgb(x, y));
            }
        }
        return buffer;
    }
}
