package com.codeforge.anuario.servicio;

import com.codeforge.anuario.config.AjustesCliente;
import com.codeforge.anuario.modelo.CasasRespuesta;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.PaginaPersonajes;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.TokenRespuesta;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Cliente HTTP de la API del anuario.
 *
 * <p>Centraliza lo que comparten todas las llamadas: la dirección base, las
 * cabeceras JSON, los tiempos de espera y la traducción de errores. Las
 * respuestas que no son 2xx se convierten en {@link ErrorApi} con el sobre del
 * contrato; los fallos de red, en {@link ExcepcionConexion}.</p>
 *
 * <p>Los métodos bloquean: la interfaz los invoca desde un
 * {@link javafx.concurrent.Task}, nunca desde el hilo de JavaFX. Las lecturas
 * del catálogo son públicas; las escrituras llegarán con el token en el hito
 * siguiente.</p>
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

    // --- Acceso -------------------------------------------------------------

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
        return leer(respuesta, TokenRespuesta.class,
                "El servidor aceptó la petición pero la respuesta de acceso no tiene el formato esperado.");
    }

    // --- Catálogo -----------------------------------------------------------

    /**
     * Pide una página del listado con los filtros activos.
     *
     * @param filtro búsqueda, casa, rol, orden y paginación
     * @return página devuelta por el servidor
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si la petición o la respuesta no son válidas
     */
    public PaginaPersonajes listar(FiltroPersonajes filtro) throws ExcepcionConexion, ErrorApi {
        List<String> parametros = new ArrayList<>();
        if (filtro.q() != null) {
            parametros.add("q=" + codificar(filtro.q()));
        }
        if (filtro.casa() != null) {
            parametros.add("casa=" + codificar(filtro.casa().valor()));
        }
        if (filtro.rol() != null) {
            parametros.add("rol=" + codificar(filtro.rol()));
        }
        parametros.add("orden=" + codificar(filtro.orden().parametro()));
        parametros.add("page=" + filtro.pagina());
        parametros.add("tamano=" + filtro.tamano());
        String ruta = "characters?" + String.join("&", parametros);
        return leer(obtenerTexto(ruta), PaginaPersonajes.class,
                "El listado del anuario no tiene el formato del contrato.");
    }

    /**
     * Pide la ficha completa de un personaje.
     *
     * @param id identificador del personaje
     * @return ficha con varita, ubicación, medios y editorial
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si la ficha no existe o la respuesta no encaja
     */
    public Personaje personaje(UUID id) throws ExcepcionConexion, ErrorApi {
        return leer(obtenerTexto("characters/" + id), Personaje.class,
                "La ficha recibida no tiene el formato del contrato.");
    }

    /**
     * Pide el recuento de fichas por casa.
     *
     * @return recuentos para los filtros
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si la respuesta no encaja con el contrato
     */
    public CasasRespuesta casas() throws ExcepcionConexion, ErrorApi {
        return leer(obtenerTexto("casas"), CasasRespuesta.class,
                "El recuento de casas no tiene el formato del contrato.");
    }

    // --- Medios -------------------------------------------------------------

    /**
     * Compone la dirección de un medio a partir de su referencia.
     *
     * <p>El servidor guarda {@code /media/{sha256}}; la dirección pública
     * añade el prefijo de la API y, si se pide, el sufijo de la miniatura.</p>
     *
     * @param referencia referencia del contrato
     * @param miniatura  si se quiere la versión reducida
     * @return dirección absoluta del binario
     */
    public URI media(String referencia, boolean miniatura) {
        if (referencia == null || referencia.isBlank()) {
            throw new IllegalArgumentException("La referencia del medio está vacía.");
        }
        String ruta = referencia.startsWith("/") ? referencia.substring(1) : referencia;
        if (miniatura) {
            ruta = ruta + "/miniatura";
        }
        return ajustes.resolver(ruta);
    }

    /**
     * Descarga un binario del servidor.
     *
     * @param referencia referencia {@code /media/{sha256}}
     * @param miniatura  si se quiere la miniatura
     * @return bytes del medio
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el medio no existe
     */
    public byte[] descargar(String referencia, boolean miniatura) throws ExcepcionConexion, ErrorApi {
        URI destino = media(referencia, miniatura);
        HttpRequest peticion = HttpRequest.newBuilder(destino)
                .timeout(ajustes.tiempoPeticion())
                .header("Accept", "*/*")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        if (respuesta.statusCode() / 100 != 2) {
            throw ErrorApi.desde(respuesta.statusCode(),
                    new String(respuesta.body(), StandardCharsets.UTF_8), json);
        }
        return respuesta.body();
    }

    // --- Transporte ---------------------------------------------------------

    /**
     * Envía un POST JSON y devuelve el cuerpo de la respuesta.
     *
     * @param ruta   ruta relativa a la base
     * @param cuerpo objeto JSON que se envía
     * @return cuerpo de la respuesta como texto
     * @throws ExcepcionConexion si no se pudo completar la petición
     * @throws ErrorApi          si el estado no es 2xx
     */
    private String enviar(String ruta, ObjectNode cuerpo) throws ExcepcionConexion, ErrorApi {
        HttpRequest peticion = HttpRequest.newBuilder(ajustes.resolver(ruta))
                .timeout(ajustes.tiempoPeticion())
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        String texto = new String(respuesta.body(), StandardCharsets.UTF_8);
        if (respuesta.statusCode() / 100 != 2) {
            throw ErrorApi.desde(respuesta.statusCode(), texto, json);
        }
        return texto;
    }

    /**
     * Lanza una petición ya construida.
     *
     * @param peticion petición HTTP
     * @return respuesta con su cuerpo
     * @throws ExcepcionConexion si no hubo respuesta
     */
    private HttpResponse<byte[]> enviar(HttpRequest peticion) throws ExcepcionConexion {
        try {
            return http.send(peticion, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException fallo) {
            throw new ExcepcionConexion(peticion.uri(), fallo);
        } catch (InterruptedException fallo) {
            Thread.currentThread().interrupt();
            throw new ExcepcionConexion(peticion.uri(), fallo);
        }
    }

    /**
     * GET de texto con el sobre de error del contrato.
     *
     * @param ruta ruta relativa con su consulta
     * @return cuerpo de la respuesta
     * @throws ExcepcionConexion si no hubo respuesta
     * @throws ErrorApi          si el estado no es 2xx
     */
    private String obtenerTexto(String ruta) throws ExcepcionConexion, ErrorApi {
        HttpRequest peticion = HttpRequest.newBuilder(ajustes.resolver(ruta))
                .timeout(ajustes.tiempoPeticion())
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        String cuerpo = new String(respuesta.body(), StandardCharsets.UTF_8);
        if (respuesta.statusCode() / 100 != 2) {
            throw ErrorApi.desde(respuesta.statusCode(), cuerpo, json);
        }
        return cuerpo;
    }

    /**
     * Convierte texto JSON en el tipo pedido.
     *
     * @param cuerpo   cuerpo de la respuesta
     * @param tipo     clase destino
     * @param mensaje  mensaje si el formato no encaja
     * @param <T>      tipo destino
     * @return objeto leído
     * @throws ErrorApi si el JSON no encaja con el contrato
     */
    private <T> T leer(String cuerpo, Class<T> tipo, String mensaje) throws ErrorApi {
        try {
            return json.readValue(cuerpo, tipo);
        } catch (JsonProcessingException fallo) {
            throw ErrorApi.respuestaInvalida(mensaje, fallo);
        }
    }

    /**
     * Codifica un valor para la cadena de consulta.
     *
     * @param valor texto original
     * @return texto codificado en UTF-8
     */
    private static String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }
}
