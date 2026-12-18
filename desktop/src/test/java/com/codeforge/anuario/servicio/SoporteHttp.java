/**
 * @author Alain
 */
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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servidor local que imita los extremos de la API.
 *
 * <p>Permite probar el cliente sin depender de la API real ni de Docker: se le
 * dice qué devolver en cada ruta y guarda la cadena de consulta recibida para
 * comprobar que la petición respeta el contrato.</p>
 */
public final class SoporteHttp implements AutoCloseable {

    /** Lector de JSON para inspeccionar la petición recibida. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Cuerpo de una respuesta preparada. */
    private record Respuesta(int estado, byte[] cuerpo, String tipo) {
    }

    /** Servidor efímero en el puerto que asigne el sistema. */
    private final HttpServer servidor;

    /** Respuestas preparadas por ruta. */
    private final Map<String, Respuesta> respuestas = new ConcurrentHashMap<>();

    /** Última cadena de consulta recibida por ruta. */
    private final Map<String, String> consultas = new ConcurrentHashMap<>();

    /** Último cuerpo recibido, en texto. */
    private volatile String ultimoCuerpo;

    /** Verbo de la última petición. */
    private volatile String ultimoMetodo;

    /** Cabecera de autorización de la última petición. */
    private volatile String ultimaAutorizacion;

    /** Tipo de contenido de la última petición. */
    private volatile String ultimoTipo;

    /** Cabeceras que se añaden a todas las respuestas. */
    private final Map<String, String> cabecerasRespuesta = new ConcurrentHashMap<>();

    /** Cabeceras de la última petición, en minúscula. */
    private final Map<String, String> cabecerasPeticion = new ConcurrentHashMap<>();

    /**
     * Arranca el servidor en un puerto libre del bucle local.
     *
     * @throws IOException si el puerto no se puede abrir
     */
    public SoporteHttp() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/", this::atender);
        servidor.start();
    }

    /**
     * Fija la respuesta del acceso, que es lo que usan las pruebas antiguas.
     *
     * @param estado código HTTP
     * @param cuerpo cuerpo literal, normalmente JSON
     */
    public void responder(int estado, String cuerpo) {
        json("/api/v1/auth/token", estado, cuerpo);
    }

    /**
     * Fija una respuesta JSON correcta.
     *
     * @param ruta   ruta exacta, con el prefijo {@code /api/v1}
     * @param cuerpo cuerpo JSON
     */
    public void json(String ruta, String cuerpo) {
        json(ruta, 200, cuerpo);
    }

    /**
     * Fija una respuesta JSON con su estado.
     *
     * @param ruta   ruta exacta
     * @param estado código HTTP
     * @param cuerpo cuerpo JSON
     */
    public void json(String ruta, int estado, String cuerpo) {
        respuestas.put(ruta, new Respuesta(estado, cuerpo.getBytes(StandardCharsets.UTF_8),
                "application/json; charset=utf-8"));
    }

    /**
     * Fija una respuesta binaria.
     *
     * @param ruta  ruta exacta
     * @param tipo  tipo MIME
     * @param datos bytes del cuerpo
     */
    public void binario(String ruta, String tipo, byte[] datos) {
        respuestas.put(ruta, new Respuesta(200, datos, tipo));
    }

    /**
     * Añade una cabecera a las respuestas preparadas.
     *
     * <p>Se usa para el {@code ETag}, que el cliente compara con la huella.</p>
     *
     * @param nombre nombre de la cabecera
     * @param valor  valor que se envía
     */
    public void cabecera(String nombre, String valor) {
        cabecerasRespuesta.put(nombre, valor);
    }

    /**
     * Cabecera recibida en la última petición.
     *
     * @param nombre nombre de la cabecera, sin distinguir mayúsculas
     * @return valor recibido, o {@code null} si no venía
     */
    public String ultimaCabecera(String nombre) {
        return cabecerasPeticion.get(nombre.toLowerCase(Locale.ROOT));
    }

    /**
     * Dirección base equivalente a la de la API.
     *
     * @return origen con el prefijo {@code /api/v1}
     */
    public String base() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/api/v1";
    }

    /**
     * Ajustes que apuntan a este servidor, con tiempos cortos.
     *
     * @return configuración para el cliente
     */
    public AjustesCliente ajustes() {
        return new AjustesCliente(URI.create(base()), Duration.ofSeconds(2), Duration.ofSeconds(5));
    }

    /**
     * Cadena de consulta de la última petición a una ruta.
     *
     * @param ruta ruta exacta
     * @return consulta sin el signo de interrogación, o {@code null}
     */
    public String consulta(String ruta) {
        return consultas.get(ruta);
    }

    /**
     * Cuerpo JSON de la última petición recibida.
     *
     * @return árbol JSON, o {@code null} si aún no hubo petición
     * @throws IOException si el cuerpo no era JSON
     */
    public JsonNode ultimaPeticion() throws IOException {
        return ultimoCuerpo == null ? null : JSON.readTree(ultimoCuerpo);
    }

    /**
     * Verbo HTTP de la última petición.
     *
     * @return método como {@code POST}, {@code PATCH} o {@code DELETE}
     */
    public String ultimoMetodo() {
        return ultimoMetodo;
    }

    /**
     * Cabecera {@code Authorization} de la última petición.
     *
     * @return valor recibido, o {@code null} si no la llevaba
     */
    public String ultimaAutorizacion() {
        return ultimaAutorizacion;
    }

    /**
     * Cabecera {@code Content-Type} de la última petición.
     *
     * @return tipo de contenido, o {@code null} si no la llevaba
     */
    public String ultimoTipo() {
        return ultimoTipo;
    }

    /**
     * Cuerpo literal de la última petición.
     *
     * @return texto recibido, o {@code null}
     */
    public String ultimoCuerpo() {
        return ultimoCuerpo;
    }

    /**
     * Atiende la petición con la respuesta preparada para su ruta.
     *
     * @param intercambio petición HTTP
     * @throws IOException si falla la escritura
     */
    private void atender(HttpExchange intercambio) throws IOException {
        String ruta = intercambio.getRequestURI().getPath();
        cabecerasPeticion.clear();
        intercambio.getRequestHeaders().forEach((nombre, valores) ->
                cabecerasPeticion.put(nombre.toLowerCase(Locale.ROOT), valores.get(0)));
        ultimoMetodo = intercambio.getRequestMethod();
        ultimaAutorizacion = intercambio.getRequestHeaders().getFirst("Authorization");
        ultimoTipo = intercambio.getRequestHeaders().getFirst("Content-Type");
        ultimoCuerpo = new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String consulta = intercambio.getRequestURI().getQuery();
        if (consulta != null) {
            consultas.put(ruta, consulta);
        }
        Respuesta respuesta = respuestas.get(ruta);
        if (respuesta == null) {
            byte[] aviso = ("{\"codigo\":\"NO_ENCONTRADO\",\"mensaje\":\"Sin respuesta preparada para "
                    + ruta + ".\"}").getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            intercambio.sendResponseHeaders(404, aviso.length);
            try (OutputStream salida = intercambio.getResponseBody()) {
                salida.write(aviso);
            }
            return;
        }
        intercambio.getResponseHeaders().add("Content-Type", respuesta.tipo());
        cabecerasRespuesta.forEach((nombre, valor) ->
                intercambio.getResponseHeaders().add(nombre, valor));
        intercambio.sendResponseHeaders(respuesta.estado(), respuesta.cuerpo().length);
        try (OutputStream salida = intercambio.getResponseBody()) {
            salida.write(respuesta.cuerpo());
        }
    }

    /** Detiene el servidor y libera el puerto. */
    @Override
    public void close() {
        servidor.stop(0);
    }
}
