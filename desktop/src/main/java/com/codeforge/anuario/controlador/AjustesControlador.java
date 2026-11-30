package com.codeforge.anuario.controlador;

import com.codeforge.anuario.config.Preferencias;
import com.codeforge.anuario.modelo.Sesion;
import com.codeforge.anuario.navegacion.Dialogos;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.CacheServicio;
import com.codeforge.anuario.servicio.SesionServicio;
import com.codeforge.anuario.utiles.Formato;
import com.codeforge.anuario.utiles.I18n;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

/**
 * Ajustes del cliente.
 *
 * <p>Solo se guarda la dirección del servidor, en las preferencias del usuario.
 * La comprobación de conexión consulta {@code /health} en el origen escrito, sin
 * enviar credenciales. El cambio de dirección no se aplica a la sesión abierta:
 * el token pertenece al servidor anterior, así que se anuncia que hace falta
 * reiniciar.</p>
 */
public final class AjustesControlador {

    private static final System.Logger REGISTRO = System.getLogger(AjustesControlador.class.getName());

    private final ApiCliente api;
    private final SesionServicio sesion;

    @FXML private TextField direccion;
    @FXML private Button probar;
    @FXML private ProgressIndicator progreso;
    @FXML private Label resultado;
    @FXML private Label usuario;
    @FXML private Label token;
    @FXML private Label cache;

    /** Dirección con la que se abrió el diálogo. */
    private String original;

    /** Indica si se guardó una dirección distinta. */
    private boolean cambiada;

    /**
     * Crea el diálogo.
     *
     * @param api    cliente actual, para la dirección y la caché
     * @param sesion sesión abierta, puede estar vacía
     */
    public AjustesControlador(ApiCliente api, SesionServicio sesion) {
        this.api = api;
        this.sesion = sesion;
    }

    /** Rellena los datos de la sesión y del equipo. */
    @FXML
    private void initialize() {
        original = Preferencias.servidor().orElse(api.origen());
        direccion.setText(original);
        Optional<Sesion> abierta = sesion.sesion();
        usuario.setText(abierta
                .map(datos -> datos.correo() + " · " + datos.rol().etiqueta())
                .orElse("Sin sesión abierta"));
        token.setText(abierta
                .map(datos -> "caduca en " + minutos(datos) + " · solo en memoria")
                .orElse("—"));
        cache.setText(rutaCache().toString());
        resultado.setText("");
    }

    /** Comprueba la conexión con la dirección escrita. */
    @FXML
    private void probarConexion() {
        String base = normalizar(direccion.getText());
        if (base == null) {
            resultado.setText(I18n.t("aviso.direccion"));
            return;
        }
        probar.setDisable(true);
        progreso.setVisible(true);
        resultado.setText(I18n.t("aviso.probando"));
        Task<Long> tarea = new Task<>() {
            @Override
            protected Long call() throws Exception {
                long inicio = System.nanoTime();
                URI salud = URI.create(origen(base) + "/health");
                HttpClient cliente = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .build();
                HttpRequest peticion = HttpRequest.newBuilder(salud)
                        .timeout(Duration.ofSeconds(6))
                        .GET()
                        .build();
                HttpResponse<Void> respuesta = cliente.send(peticion, HttpResponse.BodyHandlers.discarding());
                if (respuesta.statusCode() < 200 || respuesta.statusCode() >= 300) {
                    throw new IllegalStateException("El servidor respondió " + respuesta.statusCode() + ".");
                }
                return Duration.ofNanos(System.nanoTime() - inicio).toMillis();
            }
        };
        tarea.setOnSucceeded(evento -> {
            terminarPrueba();
            resultado.setText(I18n.t("ajustes.conectado", tarea.getValue()));
        });
        tarea.setOnFailed(evento -> {
            terminarPrueba();
            Throwable causa = tarea.getException();
            REGISTRO.log(System.Logger.Level.DEBUG, "Fallo al probar la conexión", causa);
            resultado.setText(I18n.t("ajustes.sinRespuesta", causa == null ? "error" : causa.getMessage()));
        });
        Thread hilo = new Thread(tarea, "ajustes-conexion");
        hilo.setDaemon(true);
        hilo.start();
    }

    /** Guarda la dirección para el próximo arranque. */
    @FXML
    private void guardar() {
        String base = normalizar(direccion.getText());
        if (base == null) {
            resultado.setText(I18n.t("aviso.direccionHttp"));
            direccion.requestFocus();
            return;
        }
        Preferencias.guardarServidor(base);
        direccion.setText(base);
        cambiada = !base.equals(original);
        resultado.setText(cambiada
                ? I18n.t("ajustes.guardadaReinicia")
                : I18n.t("ajustes.guardadaYaUsada"));
    }

    /** Abre el sobre de caché con el cliente actual. */
    @FXML
    private void abrirCache() {
        CacheControlador dialogo = new CacheControlador(new CacheServicio(api), api.origen());
        Dialogos.abrir("cache.fxml", dialogo, I18n.t("cache.dialogo"), 680, 600, ventana());
    }

    /** Cierra el diálogo. */
    @FXML
    private void cerrar() {
        if (direccion.getScene() != null && direccion.getScene().getWindow() instanceof Stage stage) {
            stage.close();
        }
    }

    /**
     * Indica si se guardó una dirección distinta.
     *
     * @return {@code true} si la dirección cambió
     */
    public boolean huboCambio() {
        return cambiada;
    }

    /**
     * Normaliza la dirección escrita: acepta el origen, {@code /docs} o la base.
     *
     * @param texto dirección escrita por la persona
     * @return base terminada en {@code /api/v1}, o {@code null} si no vale
     */
    static String normalizar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String limpia = texto.trim().replaceAll("/+$", "");
        if (limpia.endsWith("/docs")) {
            limpia = limpia.substring(0, limpia.length() - "/docs".length());
        }
        if (!Preferencias.valida(limpia)) {
            return null;
        }
        if (!limpia.endsWith("/api/v1")) {
            limpia = limpia + "/api/v1";
        }
        return Preferencias.valida(limpia) ? limpia : null;
    }

    /**
     * Origen de una base {@code /api/v1}.
     *
     * @param base dirección base
     * @return esquema y autoridad, sin ruta
     */
    static String origen(String base) {
        URI uri = URI.create(base);
        int puerto = uri.getPort();
        return uri.getScheme() + "://" + uri.getHost() + (puerto > 0 ? ":" + puerto : "");
    }

    /**
     * Ruta del sobre de caché.
     *
     * @return archivo {@code ~/.anuario/anuario.anu}
     */
    static Path rutaCache() {
        return Path.of(System.getProperty("user.home"), ".anuario", "anuario.anu");
    }

    /**
     * Minutos que le quedan al token.
     *
     * @param datos sesión abierta
     * @return minutos restantes
     */
    private static long minutos(Sesion datos) {
        return Math.max(0, datos.vigenciaRestante().toMinutes());
    }

    /**
     * Ventana del diálogo.
     *
     * @return ventana que contiene el formulario
     */
    private javafx.stage.Window ventana() {
        return direccion.getScene() == null ? null : direccion.getScene().getWindow();
    }

    /** Restaura el botón tras la prueba. */
    private void terminarPrueba() {
        probar.setDisable(false);
        progreso.setVisible(false);
    }
}
