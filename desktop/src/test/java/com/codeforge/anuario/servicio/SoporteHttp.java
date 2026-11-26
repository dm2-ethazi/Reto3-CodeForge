package com.codeforge.anuario.servicio;

import com.codeforge.anuario.config.AjustesCliente;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Servidor local mínimo que imita el extremo de acceso de la API.
 *
 * <p>Permite probar el cliente sin depender de la API real ni de Docker: se le
 * indica qué estado y qué cuerpo devolver, y guarda el último cuerpo recibido
 * para comprobar que el contrato de la petición es el correcto.</p>
 */
final class SoporteHttp implements AutoCloseable {

    /** Lector de JSON para inspeccionar la petición recibida. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Servidor efímero en el puerto que asigne el sistema. */
    private final HttpServer servidor;

    /** Estado HTTP que se devolverá en la próxima petición. */
    private volatile int estado = 200;

    /** Cuerpo que se devolverá en la próxima petición. */
    private volatile String cuerpo = "{}";

    /** Último cuerpo recibido, en texto. */
    private volatile String ultimoCuerpo;

    /**
     * Arranca el servidor en un puerto libre del bucle local.
     *
     * @throws IOException si el puerto no se puede abrir
     */
    SoporteHttp() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/api/v1/auth/token", this::atender);
        servidor.start();
    }

    /**
     * Fija la respuesta de la próxima petición.
     *
     * @param estado código HTTP
     * @param cuerpo cuerpo literal, normalmente JSON
     */
    void responder(int estado, String cuerpo) {
        this.estado = estado;
        this.cuerpo = cuerpo;
    }

    /**
     * Dirección base equivalente a la de la API.
     *
     * @return origen con el prefijo {@code /api/v1}
     */
    String base() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/api/v1";
    }

    /**
     * Ajustes que apuntan a este servidor, con tiempos cortos.
     *
     * @return configuración para el cliente
     */
    AjustesCliente ajustes() {
        return new AjustesCliente(URI.create(base()), Duration.ofSeconds(2), Duration.ofSeconds(5));
    }

    /**
     * Cuerpo JSON de la última petición recibida.
     *
     * @return árbol JSON, o {@code null} si aún no hubo petición
     * @throws IOException si el cuerpo no era JSON
     */
    JsonNode ultimaPeticion() throws IOException {
        return ultimoCuerpo == null ? null : JSON.readTree(ultimoCuerpo);
    }

    /**
     * Atiende la petición con la respuesta fijada.
     *
     * @param intercambio petición HTTP
     * @throws IOException si falla la escritura
     */
    private void atender(HttpExchange intercambio) throws IOException {
        ultimoCuerpo = new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
        intercambio.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        intercambio.sendResponseHeaders(estado, datos.length);
        try (OutputStream salida = intercambio.getResponseBody()) {
            salida.write(datos);
        }
    }

    /** Detiene el servidor y libera el puerto. */
    @Override
    public void close() {
        servidor.stop(0);
    }
}
