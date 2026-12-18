/**
 * @author Alain
 */
package com.codeforge.anuario;

import com.codeforge.anuario.controlador.AjustesControlador;
import com.codeforge.anuario.controlador.AnuarioControlador;
import com.codeforge.anuario.controlador.CacheControlador;
import com.codeforge.anuario.controlador.EditorFichaControlador;
import com.codeforge.anuario.controlador.EditorialControlador;
import com.codeforge.anuario.controlador.FichaControlador;
import com.codeforge.anuario.controlador.ImportarControlador;
import com.codeforge.anuario.controlador.MediosControlador;
import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.Idioma;
import com.codeforge.anuario.modelo.Medios;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.navegacion.Navegacion;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.CacheServicio;
import com.codeforge.anuario.servicio.EditorialServicio;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.servicio.MediosServicio;
import com.codeforge.anuario.servicio.SesionServicio;
import com.codeforge.anuario.servicio.SoporteHttp;
import com.codeforge.anuario.utiles.Fuentes;
import com.codeforge.anuario.utiles.I18n;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.msgpack.jackson.dataformat.MessagePackFactory;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dibuja el anuario con datos de prueba y lo guarda como PNG.
 *
 * <p>No se ejecuta en la integración continua: necesita un servidor gráfico y
 * solo sirve para revisar el resultado visual. Usa un servidor HTTP local con
 * respuestas del contrato, de modo que también recorre el camino real de
 * descarga, lectura de JSON y pintado.</p>
 */
class CapturaAnuarioTest {

    /** Listado de seis fichas del catálogo sembrado. */
    private static final String LISTADO = """
            {"total":6,"pagina":1,"tamano":20,"paginas":1,"elementos":[
             {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
              "nombre":"Albus Dumbledore","casa":"Gryffindor","rol":"Director",
              "alias":["Dumbledore","El director"],"retrato":"/media/retrato-demo",
              "actualizadoEn":"2026-11-26T11:03:36Z"},
             {"id":"11111111-1111-1111-1111-111111111111","slug":"minerva-mcgonagall",
              "nombre":"Minerva McGonagall","casa":"Gryffindor","rol":"Profesora de Transformaciones",
              "alias":["McGonagall"],"retrato":null,"actualizadoEn":"2026-11-24T10:00:00Z"},
             {"id":"22222222-2222-2222-2222-222222222222","slug":"severus-snape",
              "nombre":"Severus Snape","casa":"Slytherin","rol":"Profesor de Pociones",
              "alias":["Snape"],"retrato":null,"actualizadoEn":"2026-11-23T10:00:00Z"},
             {"id":"33333333-3333-3333-3333-333333333333","slug":"luna-lovegood",
              "nombre":"Luna Lovegood","casa":"Ravenclaw","rol":"Estudiante",
              "alias":["Luna"],"retrato":null,"actualizadoEn":"2026-11-22T10:00:00Z"},
             {"id":"44444444-4444-4444-4444-444444444444","slug":"newt-scamander",
              "nombre":"Newt Scamander","casa":"Hufflepuff","rol":"Magizoólogo",
              "alias":["Newt"],"retrato":null,"actualizadoEn":"2026-11-21T10:00:00Z"},
             {"id":"55555555-5555-5555-5555-555555555555","slug":"dobby",
              "nombre":"Dobby","casa":"SinCasa","rol":"Elfo doméstico",
              "alias":[],"retrato":null,"actualizadoEn":"2026-11-20T10:00:00Z"}]}""";

    /** Ficha completa del primer personaje. */
    private static final String FICHA = """
            {"id":"84d9e815-947c-45be-9670-0bd4aad9748e","slug":"albus-dumbledore",
             "nombre":"Albus Dumbledore","casa":"Gryffindor","rol":"Director",
             "alias":["Dumbledore","El director"],
             "varita":{"madera":"sauco","nucleo":"pluma de fénix","longitudCm":38.0},
             "ubicacionMuggle":{"latitud":51.752022,"longitud":-1.257677,"nombreLugar":"The Eagle and Child"},
             "descripcion":"Director de Hogwarts y uno de los magos más influyentes de su época.",
             "medios":{"retrato":"/media/retrato-demo","video":null,"autorretrato":null},
             "creadoEn":"2026-11-26T11:03:36Z","actualizadoEn":"2026-11-26T11:03:36Z",
             "editorial":{"biografia":["Nació en Mould-on-the-Wold en 1881 y estudió en Hogwarts.",
                 "Dirigió el colegio durante décadas y tuteló a varias generaciones de magos."],
               "citas":["La felicidad se puede hallar hasta en los más oscuros momentos."],
               "curiosidades":["Colecciona patrones de calcetines.","Hablaba pársel."],
               "etiquetas":["director","orden del fénix","sauco"],
               "revisionUsuario":"admin@anuario.local","revisionFecha":"2026-11-26T12:00:00Z"}}""";

    /**
     * Dibuja el anuario en {@code target/capturas/anuario.png}.
     *
     * @throws Exception si el motor gráfico no está disponible
     */
    @Test
    @EnabledIfSystemProperty(named = "anuario.captura", matches = "true")
    void dibujaElAnuario() throws Exception {
        Path destino = Path.of("target", "capturas", "anuario.png");
        Files.createDirectories(destino.getParent());
        List<Throwable> fallos = new CopyOnWriteArrayList<>();
        CountDownLatch fin = new CountDownLatch(1);

        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/auth/token", """
                    {"access_token":"jwt.captura","token_type":"bearer","expires_in":1800,
                     "rol":"ADMIN","correo":"admin@anuario.local"}""");
            servidor.json("/api/v1/characters", LISTADO);
            servidor.json("/api/v1/characters/84d9e815-947c-45be-9670-0bd4aad9748e", FICHA);
            servidor.json("/api/v1/casas", """
                    {"casas":[{"casa":"Gryffindor","total":2},{"casa":"Slytherin","total":1},
                     {"casa":"Ravenclaw","total":1},{"casa":"Hufflepuff","total":1},
                     {"casa":"SinCasa","total":1}]}""");
            servidor.binario("/api/v1/media/retrato-demo", "image/jpeg", retratoDePrueba());
            servidor.binario("/api/v1/media/retrato-demo/miniatura", "image/jpeg", retratoDePrueba());
            servidor.binario("/api/v1/media/retrato-demo/miniatura", "image/jpeg", retratoDePrueba());

            ApiCliente api = new ApiCliente(servidor.ajustes());
            SesionServicio sesion = new SesionServicio(api);
            sesion.entrar("admin@anuario.local", "secreta");
            MediosServicio medios = new MediosServicio(api);
            Navegacion navegacion = new Navegacion(api, sesion);
            FichaControlador ficha = new FichaControlador(medios);
            AnuarioControlador anuario = new AnuarioControlador(navegacion, sesion, api, medios, ficha);

            arrancarMotor();
            Platform.runLater(() -> {
                try {
                    Fuentes.cargar();
                    I18n.fijar(Idioma.deCodigo(System.getProperty("anuario.idioma", "ES"))
                            .orElse(Idioma.ES));
                    FXMLLoader cargador = new FXMLLoader(
                            Objects.requireNonNull(getClass().getResource("/com/codeforge/anuario/vista/anuario.fxml")));
                    cargador.setControllerFactory(tipo -> tipo == FichaControlador.class ? ficha : anuario);
                    cargador.setResources(I18n.bundle());
                    Parent raiz = cargador.load();
                    Scene escena = new Scene(raiz, 1280, 820);
                    escena.getStylesheets().add(Objects.requireNonNull(
                            getClass().getResource("/com/codeforge/anuario/estilos/anuario.css")).toExternalForm());
                    raiz.applyCss();
                    raiz.layout();
                    Thread espera = new Thread(() -> {
                        try {
                            // Las celdas nacen al maquetar y la foto llega después: se espera de verdad.
                            for (int intento = 0; intento < 120 && !fotoEnMedallon(raiz); intento++) {
                                Thread.sleep(100);
                            }
                        } catch (InterruptedException interrumpido) {
                            Thread.currentThread().interrupt();
                        } catch (Exception fallo) {
                            fallos.add(fallo);
                        }
                        Platform.runLater(() -> {
                            try {
                                raiz.applyCss();
                                raiz.layout();
                                if (raiz.lookup("#botonNueva") instanceof javafx.scene.control.Button boton
                                        && boton.getWidth() + 0.5 < boton.prefWidth(-1)) {
                                    fallos.add(new AssertionError("Nueva ficha se recorta: "
                                            + boton.getWidth() + " < " + boton.prefWidth(-1)));
                                }
                                WritableImage imagen = escena.snapshot(null);
                                ImageIO.write(aImagen(imagen), "png", destino.toFile());
                                if (raiz.lookup(".ficha-scroll") instanceof javafx.scene.control.ScrollPane scroll) {
                                    scroll.setVvalue(1);
                                    raiz.applyCss();
                                    raiz.layout();
                                    ImageIO.write(aImagen(escena.snapshot(null)), "png",
                                            destino.resolveSibling("anuario-editorial.png").toFile());
                                }
                                // Sin retrato: iniciales y sello, el respaldo de la ficha.
                                ficha.mostrar(sinRetrato());
                                raiz.applyCss();
                                raiz.layout();
                                if (raiz.lookup(".retrato__ampliar") instanceof javafx.scene.control.Button lupa
                                        && lupa.isVisible()) {
                                    fallos.add(new AssertionError("Sin foto no debe ofrecerse la ampliación."));
                                }
                                ImageIO.write(aImagen(escena.snapshot(null)), "png",
                                        destino.resolveSibling("anuario-sin-retrato.png").toFile());
                                // Con autorretrato y sin retrato de catálogo: se pinta la foto subida.
                                ficha.mostrar(conAutorretrato());
                                raiz.applyCss();
                                raiz.layout();
                                ImageIO.write(aImagen(escena.snapshot(null)), "png",
                                        destino.resolveSibling("anuario-autorretrato.png").toFile());
                                // Foto a pantalla completa: se pulsa en cualquier punto del medallón.
                                if (raiz.lookup(".retrato__ampliar") instanceof javafx.scene.control.Button lupa) {
                                    if (lupa.getWidth() + 0.5 < 108 || lupa.getHeight() + 0.5 < 108) {
                                        fallos.add(new AssertionError("El medallón no se puede pulsar entero: "
                                                + lupa.getWidth() + "×" + lupa.getHeight()));
                                    }
                                    lupa.fire();
                                }
                                if (raiz.lookup("#visor") instanceof javafx.scene.Node capa) {
                                    capa.setOpacity(1);
                                }
                                raiz.applyCss();
                                raiz.layout();
                                ImageIO.write(aImagen(escena.snapshot(null)), "png",
                                        destino.resolveSibling("ficha-foto.png").toFile());
                                if (raiz.lookup(".visor__cerrar") instanceof javafx.scene.control.Button cerrar) {
                                    cerrar.fire();
                                }
                                if (raiz.lookup("#visor") instanceof javafx.scene.Node capa) {
                                    capa.setVisible(false);
                                    capa.setManaged(false);
                                }
                                // Ficha cerrada: el panel se va y la tabla se queda a lo ancho.
                                if (raiz.lookup(".table-view") instanceof javafx.scene.control.TableView<?> tabla) {
                                    tabla.getSelectionModel().clearSelection();
                                }
                                raiz.applyCss();
                                raiz.layout();
                                ImageIO.write(aImagen(escena.snapshot(null)), "png",
                                        destino.resolveSibling("anuario-sin-ficha.png").toFile());
                            } catch (Throwable fallo) {
                                fallos.add(fallo);
                            } finally {
                                fin.countDown();
                            }
                        });
                    }, "captura-anuario");
                    espera.setDaemon(true);
                    espera.start();
                } catch (Throwable fallo) {
                    fallos.add(fallo);
                    fin.countDown();
                }
            });

            assertTrue(fin.await(40, TimeUnit.SECONDS), "La captura no terminó a tiempo.");
            anuario.close();
        }

        if (!fallos.isEmpty()) {
            throw new AssertionError("No se pudo dibujar el anuario", fallos.get(0));
        }
        assertTrue(Files.size(destino) > 20_000, "La imagen guardada está vacía.");
    }

    /**
     * Dibuja los formularios de escritura para revisar su composición.
     *
     * @throws Exception si el motor gráfico no está disponible
     */
    @Test
    @EnabledIfSystemProperty(named = "anuario.captura", matches = "true")
    void dibujaLosFormularios() throws Exception {
        Path carpeta = Path.of("target", "capturas");
        Files.createDirectories(carpeta);
        Path copia = carpeta.resolve("anuario-captura.anu");
        Files.write(copia, sobreDePrueba());
        List<Throwable> fallos = new CopyOnWriteArrayList<>();
        CountDownLatch fin = new CountDownLatch(1);

        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/xml/characters/albus-dumbledore", """
                    <personaje><slug>albus-dumbledore</slug><editorial>Dos párrafos.</editorial></personaje>""");
            servidor.cabecera("ETag", "\"77f0607f1c2a\"");
            servidor.json("/api/v1/cache/anu/estado", """
                    {"version":1,"generadoEn":"2026-11-26T12:00:00Z","total":6,
                     "sha256":"4338e7bc10aa4fba89bd1a9c2e02c9e34a8a5e2bf5b5d6dd9cbbd0e7f3a2b1c0"}""");

            servidor.binario("/api/v1/media/retrato-demo", "image/jpeg", retratoDePrueba());
            servidor.binario("/api/v1/media/retrato-demo/miniatura", "image/jpeg", retratoDePrueba());

            ApiCliente api = new ApiCliente(servidor.ajustes());
            FichaServicio escrituras = new FichaServicio(api);
            Personaje personaje = objectMapper().readValue(FICHA, Personaje.class);

            arrancarMotor();
            Platform.runLater(() -> {
                try {
                    Fuentes.cargar();
                    guardarFormulario(cargar("editor_ficha.fxml",
                            new EditorFichaControlador(escrituras, personaje)), 720, 700,
                            carpeta.resolve("editor-ficha.png"));
                    Parent mediosDialogo = cargar("medios.fxml",
                            new MediosControlador(escrituras, new MediosServicio(api), personaje));
                    guardarFormulario(cargar("importar.fxml", new ImportarControlador(escrituras)), 640, 560,
                            carpeta.resolve("importar.png"));
                    guardarFormulario(cargar("ajustes.fxml",
                            new AjustesControlador(api, new SesionServicio(api))), 560, 700,
                            carpeta.resolve("ajustes.png"));
                    Parent editorial = cargar("editorial.fxml",
                            new EditorialControlador(new EditorialServicio(api), personaje));
                    Parent cache = cargar("cache.fxml",
                            new CacheControlador(new CacheServicio(api), api.origen(), copia));
                    Thread espera = new Thread(() -> {
                        try {
                            Thread.sleep(900);
                        } catch (InterruptedException interrumpido) {
                            Thread.currentThread().interrupt();
                        }
                        Platform.runLater(() -> {
                            try {
                                guardarFormulario(mediosDialogo, 650, 440, carpeta.resolve("medios.png"));
                                guardarFormulario(editorial, 720, 640, carpeta.resolve("editorial.png"));
                                guardarFormulario(cache, 680, 600, carpeta.resolve("cache.png"));
                            } catch (Throwable fallo) {
                                fallos.add(fallo);
                            } finally {
                                fin.countDown();
                            }
                        });
                    }, "captura-dialogos");
                    espera.setDaemon(true);
                    espera.start();
                } catch (Throwable fallo) {
                    fallos.add(fallo);
                    fin.countDown();
                }
            });

            assertTrue(fin.await(40, TimeUnit.SECONDS), "La captura no terminó a tiempo.");
        }

        if (!fallos.isEmpty()) {
            throw new AssertionError("No se pudieron dibujar los formularios", fallos.get(0));
        }
        assertTrue(Files.size(carpeta.resolve("editorial.png")) > 10_000, "La imagen está vacía.");
        assertTrue(Files.size(carpeta.resolve("cache.png")) > 10_000, "La imagen está vacía.");
    }

    /**
     * Compone un sobre {@code .anu} con las fichas del listado.
     *
     * @return bytes del sobre con su huella
     * @throws IOException si falla la serialización
     */
    private static byte[] sobreDePrueba() throws IOException {
        ObjectMapper mensajes = new ObjectMapper(new MessagePackFactory())
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        List<Map<String, Object>> fichas = List.of(
                ficha("84d9e815-947c-45be-9670-0bd4aad9748e", "albus-dumbledore", "Albus Dumbledore", "Gryffindor"),
                ficha("11111111-1111-1111-1111-111111111111", "minerva-mcgonagall", "Minerva McGonagall", "Gryffindor"),
                ficha("22222222-2222-2222-2222-222222222222", "severus-snape", "Severus Snape", "Slytherin"),
                ficha("33333333-3333-3333-3333-333333333333", "luna-lovegood", "Luna Lovegood", "Ravenclaw"),
                ficha("44444444-4444-4444-4444-444444444444", "newt-scamander", "Newt Scamander", "Hufflepuff"),
                ficha("55555555-5555-5555-5555-555555555555", "dobby", "Dobby", "SinCasa"));
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("version", 1);
        cuerpo.put("generadoEn", "2026-11-26T12:00:00Z");
        cuerpo.put("total", fichas.size());
        cuerpo.put("personajes", fichas);
        Map<String, Object> completo = new LinkedHashMap<>(cuerpo);
        completo.put("sha256", CacheServicio.sha256(mensajes.writeValueAsBytes(cuerpo)));
        return mensajes.writeValueAsBytes(completo);
    }

    /**
     * Ficha mínima del sobre.
     *
     * @param id     identificador
     * @param slug   clave legible
     * @param nombre nombre completo
     * @param casa   casa del personaje
     * @return mapa de la ficha
     */
    private static Map<String, Object> ficha(String id, String slug, String nombre, String casa) {
        Map<String, Object> valores = new LinkedHashMap<>();
        valores.put("id", id);
        valores.put("slug", slug);
        valores.put("nombre", nombre);
        valores.put("casa", casa);
        valores.put("alias", List.of());
        return valores;
    }

    /**
     * Carga una vista con el controlador ya construido.
     *
     * @param archivo     nombre del FXML dentro de {@code vista}
     * @param controlador controlador del formulario
     * @return raíz montada
     * @throws IOException si el FXML no se puede leer
     */
    private Parent cargar(String archivo, Object controlador) throws IOException {
        FXMLLoader cargador = new FXMLLoader(Objects.requireNonNull(
                getClass().getResource("/com/codeforge/anuario/vista/" + archivo)));
        cargador.setControllerFactory(tipo -> controlador);
        cargador.setResources(I18n.bundle());
        return cargador.load();
    }

    /**
     * Pinta un formulario y lo guarda como PNG.
     *
     * @param raiz    raíz de la vista
     * @param ancho   ancho de la escena
     * @param alto    alto de la escena
     * @param destino archivo de salida
     * @throws IOException si la imagen no se puede escribir
     */
    private void guardarFormulario(Parent raiz, double ancho, double alto, Path destino) throws IOException {
        Scene escena = new Scene(raiz, ancho, alto);
        escena.getStylesheets().add(Objects.requireNonNull(
                getClass().getResource("/com/codeforge/anuario/estilos/anuario.css")).toExternalForm());
        raiz.applyCss();
        raiz.layout();
        ImageIO.write(aImagen(escena.snapshot(null)), "png", destino.toFile());
    }

    /**
     * Mapeador con la configuración del cliente.
     *
     * @return mapeador para leer la ficha de prueba
     */
    private static ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** Arranca el motor de JavaFX una sola vez por JVM. */
    private static void arrancarMotor() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException yaArrancado) {
            // El motor ya estaba listo: no hay nada que hacer.
        }
    }

    /**
     * Genera un retrato abstracto para la ficha.
     *
     * @return JPEG en memoria
     * @throws Exception si falla la codificación
     */
    private static byte[] retratoDePrueba() throws Exception {
        BufferedImage imagen = new BufferedImage(320, 320, BufferedImage.TYPE_INT_RGB);
        Graphics2D pincel = imagen.createGraphics();
        pincel.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        pincel.setPaint(new GradientPaint(0, 0, new Color(0x2E, 0x52, 0x47), 320, 320, new Color(0x16, 0x23, 0x3A)));
        pincel.fillRect(0, 0, 320, 320);
        pincel.setColor(new Color(0xD9, 0xB2, 0x5F));
        pincel.fillOval(110, 70, 100, 100);
        pincel.fillOval(70, 190, 180, 160);
        pincel.dispose();
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        ImageIO.write(imagen, "jpg", salida);
        return salida.toByteArray();
    }

    /**
     * Copia la imagen de JavaFX a una imagen de AWT para escribir el PNG.
     *
     * @param imagen imagen renderizada
     * @return imagen equivalente en AWT
     */
    /**
     * Ficha con la foto subida a mano y sin retrato de catálogo.
     *
     * @return personaje que solo tiene autorretrato
     */
    private static Personaje conAutorretrato() {
        return new Personaje(UUID.fromString("66666666-6666-6666-6666-666666666666"),
                "ivan", "Iván", Casa.SIN_CASA, "Practicante", List.of(),
                null, null, null, null, null, null, null, null, null, null,
                new Medios(null, null, "/media/retrato-demo"),
                Instant.parse("2026-11-27T10:00:00Z"), Instant.parse("2026-11-27T10:00:00Z"), null);
    }

    /**
     * Ficha mínima sin retrato, para dibujar el estado de respaldo.
     *
     * @return personaje con iniciales en lugar de foto
     */
    private static Personaje sinRetrato() {
        return new Personaje(UUID.fromString("11111111-1111-1111-1111-111111111111"),
                "minerva-mcgonagall", "Minerva McGonagall", Casa.GRYFFINDOR,
                "Profesora de Transformaciones", List.of("McGonagall"),
                null, null, null, null, null, null, null, null, null, null,
                new Medios(null, null, null),
                Instant.parse("2026-11-24T10:00:00Z"), Instant.parse("2026-11-24T10:00:00Z"), null);
    }

    /**
     * Comprueba si algún medallón del listado ya pinta una foto, maquetando antes
     * para que JavaFX cree las celdas de las filas.
     *
     * @param raiz raíz de la vista
     * @return {@code true} cuando al menos un medallón muestra imagen
     * @throws Exception si el motor gráfico no responde
     */
    private static boolean fotoEnMedallon(Parent raiz) throws Exception {
        CompletableFuture<Boolean> listo = new CompletableFuture<>();
        Platform.runLater(() -> {
            raiz.applyCss();
            raiz.layout();
            boolean hay = false;
            for (Node nodo : raiz.lookupAll(".medallon")) {
                if (nodo instanceof Parent medallon) {
                    for (Node hijo : medallon.getChildrenUnmodifiable()) {
                        if (hijo instanceof ImageView vista && vista.isVisible() && vista.getImage() != null) {
                            hay = true;
                        }
                    }
                }
            }
            listo.complete(hay);
        });
        return listo.get(10, TimeUnit.SECONDS);
    }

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
