package com.codeforge.anuario.servicio;

import com.codeforge.anuario.config.AjustesCliente;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.TokenRespuesta;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/**
 * Cliente HTTP de la API del anuario.
 *
 * <p>Centraliza lo que comparten todas las llamadas: la dirección base, las
 * cabeceras JSON, los tiempos de espera y la traducción de errores. Las
 * respuestas que no son 2xx se convierten en {@link ErrorApi} con el sobre del
 * contrato; los fallos de red, en {@link ExcepcionConexion}.</p>
 *
 * <p>Los métodos bloquean: la interfaz los invoca desde un
 * {@link javafx.concurrent.Task}, nunca desde el hilo de JavaFX.</p>
 */
public final class ApiCliente {

    /** Ajustes de dirección y tiempos. */
    private final AjustesCliente ajustes;

    /** Cliente HTTP reutilizable, con su propio grupo de conexiones. */
    private final HttpClient http;

    /** Mapeador JSON compartido; solo lee, no escribe en disco. */
    private final ObjectMapper json;

    /**
     * Crea el cliente.
     *
     * @param ajustes dirección y tiempos de la API
     */
    public ApiCliente(AjustesCliente ajustes) {
        this.ajustes = ajustes;
        this.http = HttpClient.newBuilder()
                .connectTimeout(ajustes.tiempoConexion())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.json = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    /**
     * Dirección base, para mostrarla en los mensajes de conexión.
     *
     * @return origen de la API sin barra final
     */
    public String origen() {
        return ajustes.origen();
    }

    /**
     * Abre sesión con correo y contraseña.
     *
     * @param correo cuenta del anuario
     * @param clave  contraseña en claro, solo en memoria
     * @return token, rol y caducidad que concede el servidor
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el servidor rechaza las credenciales o
     *                           devuelve algo que no encaja con el contrato
     */
    public TokenRespuesta iniciarSesion(String correo, String clave) throws ExcepcionConexion, ErrorApi {
        ObjectNode cuerpo = json.createObjectNode()
                .put("correo", correo)
                .put("clave", clave);
        String respuesta = enviar("auth/token", cuerpo);
        try {
            return json.readValue(respuesta, TokenRespuesta.class);
        } catch (JsonProcessingException fallo) {
            throw ErrorApi.respuestaInvalida(
                    "El servidor aceptó la petición pero la respuesta de acceso no tiene el formato esperado.",
                    fallo);
        }
    }

    /**
     * Envía un POST JSON y devuelve el cuerpo de la respuesta.
     *
     * @param ruta  ruta relativa a la base
     * @param cuerpo objeto JSON que se envía
     * @return cuerpo de la respuesta como texto
     * @throws ExcepcionConexion si no se pudo completar la petición
     * @throws ErrorApi          si el estado no es 2xx
     */
    private String enviar(String ruta, ObjectNode cuerpo) throws ExcepcionConexion, ErrorApi {
        URI destino = ajustes.resolver(ruta);
        HttpRequest peticion;
        try {
            peticion = HttpRequest.newBuilder(destino)
                    .timeout(ajustes.tiempoPeticion())
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException fallo) {
            throw new ExcepcionConexion(destino, fallo);
        }

        HttpResponse<String> respuesta;
        try {
            respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException fallo) {
            throw new ExcepcionConexion(destino, fallo);
        } catch (InterruptedException fallo) {
            Thread.currentThread().interrupt();
            throw new ExcepcionConexion(destino, fallo);
        }

        if (respuesta.statusCode() / 100 != 2) {
            throw ErrorApi.desde(respuesta.statusCode(), respuesta.body(), json);
        }
        return respuesta.body();
    }
}
