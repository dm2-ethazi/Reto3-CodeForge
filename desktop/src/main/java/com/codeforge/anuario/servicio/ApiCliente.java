/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.config.AjustesCliente;
import com.codeforge.anuario.modelo.CacheDescargada;
import com.codeforge.anuario.modelo.CasasRespuesta;
import com.codeforge.anuario.modelo.DocumentoXml;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.EstadoCache;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.ImportacionResultado;
import com.codeforge.anuario.modelo.ImportacionSolicitud;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.modelo.PaginaPersonajes;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.RevisionAplicada;
import com.codeforge.anuario.modelo.TokenRespuesta;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.ByteArrayOutputStream;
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
 * cabeceras JSON, el token de la sesión, los tiempos de espera y la traducción
 * de errores. Las respuestas que no son 2xx se convierten en {@link ErrorApi}
 * con el sobre del contrato; los fallos de red, en {@link ExcepcionConexion}.</p>
 *
 * <p>Los métodos bloquean: la interfaz los invoca desde un
 * {@link javafx.concurrent.Task}, nunca desde el hilo de JavaFX. Las lecturas
 * del catálogo son públicas; las escrituras llevan el token que dejó
 * {@link #usarToken(String)} y el servidor decide con él si alcanza el rol.</p>
 *
 * <p>Se habla HTTP/1.1 a propósito: el cliente de Java negocia h2c mediante
 * {@code Upgrade} y el servidor de la demo lo rechaza con un 400 antes de leer
 * el cuerpo.</p>
 */
public final class ApiCliente {

    /** Ajustes de dirección y tiempos. */
    private final AjustesCliente ajustes;

    /** Cliente HTTP reutilizable, con su propio grupo de conexiones. */
    private final HttpClient http;

    /** Mapeador JSON compartido; solo lee, no escribe en disco. */
    private final ObjectMapper json;

    /** Token de la sesión abierta, o {@code null} si no hay ninguna. */
    private volatile String token;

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
                .version(HttpClient.Version.HTTP_1_1)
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
     * Guarda el token que acompañará a las siguientes peticiones.
     *
     * <p>Solo se guarda en memoria: no se escribe en disco ni se registra.</p>
     *
     * @param token token de acceso concedido por el servidor
     */
    public void usarToken(String token) {
        this.token = token;
    }

    /**
     * Olvida el token al cerrar sesión.
     */
    public void olvidarToken() {
        this.token = null;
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
        String respuesta = enviarTexto("POST", "auth/token", cuerpo);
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
        List<String> parametros = consulta(filtro);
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

    // --- Informe y caché ----------------------------------------------------

    /**
     * Pide los recuentos agregados del informe.
     *
     * @return total, casas, roles y material disponible
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o la respuesta no encaja
     */
    public InformeAnuario informe() throws ExcepcionConexion, ErrorApi {
        return leer(obtenerTexto("informes/anuario"), InformeAnuario.class,
                "El informe del anuario no tiene el formato del contrato.");
    }

    /**
     * Pide el estado del sobre {@code .anu}.
     *
     * @return versión, fecha, total y huella del sobre publicado
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si la respuesta no encaja con el contrato
     */
    public EstadoCache estadoCache() throws ExcepcionConexion, ErrorApi {
        return leer(obtenerTexto("cache/anu/estado"), EstadoCache.class,
                "El estado de la caché no tiene el formato del contrato.");
    }

    /**
     * Descarga el sobre {@code .anu} tal y como lo publica el servidor.
     *
     * <p>El cuerpo es un mapa MessagePack. Se devuelven los bytes sin tocar,
     * junto al {@code ETag}, para que el cliente compruebe la integridad y los
     * guarde exactamente igual que los recibió.</p>
     *
     * @return bytes del sobre y su etiqueta
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o la descarga falla
     */
    public CacheDescargada descargarCache() throws ExcepcionConexion, ErrorApi {
        HttpRequest peticion = peticion("cache/anu")
                .header("Accept", "application/octet-stream")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        if (respuesta.statusCode() / 100 != 2) {
            throw ErrorApi.desde(respuesta.statusCode(),
                    new String(respuesta.body(), StandardCharsets.UTF_8), json);
        }
        return new CacheDescargada(respuesta.body(),
                respuesta.headers().firstValue("ETag").orElse(null));
    }

    /**
     * Pide el documento XML de una ficha con su etiqueta de versión.
     *
     * @param slug clave de la ficha
     * @return documento y {@code ETag}, que condiciona la escritura
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el documento no existe o falta permiso
     */
    public DocumentoXml documentoXml(String slug) throws ExcepcionConexion, ErrorApi {
        HttpRequest peticion = peticion("xml/characters/" + codificar(slug))
                .header("Accept", "application/xml")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        String cuerpo = comprobar(respuesta);
        String etag = respuesta.headers().firstValue("ETag").orElse(null);
        return new DocumentoXml(cuerpo, etag);
    }

    /**
     * Guarda el bloque editorial de una ficha.
     *
     * <p>Si se conoce la etiqueta del documento, se manda en {@code If-Match}:
     * el servidor responde {@code 409 CONFLICTO_EDICION} cuando alguien lo ha
     * cambiado por el camino.</p>
     *
     * @param slug      clave de la ficha
     * @param editorial listas del editorial
     * @param etag      etiqueta leída del documento, puede ser nula
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso, hay conflicto o el texto no es válido
     */
    public void guardarEditorial(String slug, Editorial editorial, String etag)
            throws ExcepcionConexion, ErrorApi {
        ObjectNode cuerpo = json.createObjectNode();
        ArrayNode biografia = cuerpo.putArray("biografia");
        editorial.biografia().forEach(biografia::add);
        ArrayNode citas = cuerpo.putArray("citas");
        editorial.citas().forEach(citas::add);
        ArrayNode curiosidades = cuerpo.putArray("curiosidades");
        editorial.curiosidades().forEach(curiosidades::add);
        ArrayNode etiquetas = cuerpo.putArray("etiquetas");
        editorial.etiquetas().forEach(etiquetas::add);
        HttpRequest.Builder constructor = peticion("xml/characters/" + codificar(slug))
                .header("Accept", "application/xml")
                .header("Content-Type", "application/json; charset=utf-8");
        if (etag != null && !etag.isBlank()) {
            constructor.header("If-Match", etag);
        }
        HttpRequest peticion = constructor
                .PUT(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8))
                .build();
        comprobar(enviar(peticion));
    }

    // --- Escrituras ---------------------------------------------------------

    /**
     * Da de alta una ficha.
     *
     * @param cuerpo campos del alta
     * @return ficha creada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el alta no es válida o falta permiso
     */
    public Personaje crearPersonaje(ObjectNode cuerpo) throws ExcepcionConexion, ErrorApi {
        return leer(enviarTexto("POST", "characters", cuerpo), Personaje.class,
                "La ficha creada no tiene el formato del contrato.");
    }

    /**
     * Aplica un parche a una ficha.
     *
     * @param id     identificador de la ficha
     * @param cuerpo solo los campos que cambian
     * @return ficha guardada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el parche no es válido o falta permiso
     */
    public Personaje parchearPersonaje(UUID id, ObjectNode cuerpo) throws ExcepcionConexion, ErrorApi {
        return leer(enviarTexto("PATCH", "characters/" + id, cuerpo), Personaje.class,
                "La ficha guardada no tiene el formato del contrato.");
    }

    /**
     * Guarda el lugar muggle de una ficha.
     *
     * @param id    identificador de la ficha
     * @param lugar coordenadas y nombre del sitio
     * @return ficha guardada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si la ubicación no es válida o falta permiso
     */
    public Personaje guardarUbicacion(UUID id, UbicacionMuggle lugar) throws ExcepcionConexion, ErrorApi {
        ObjectNode cuerpo = json.createObjectNode()
                .put("latitud", lugar.latitud())
                .put("longitud", lugar.longitud())
                .put("nombreLugar", lugar.nombreLugar());
        return leer(enviarTexto("PUT", "characters/" + id + "/ubicacion", cuerpo), Personaje.class,
                "La ficha con la nueva ubicación no tiene el formato del contrato.");
    }

    /**
     * Borra una ficha.
     *
     * @param id identificador de la ficha
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o la ficha ya no existe
     */
    public void eliminarPersonaje(UUID id) throws ExcepcionConexion, ErrorApi {
        HttpRequest peticion = peticion("characters/" + id)
                .header("Accept", "application/json")
                .DELETE()
                .build();
        comprobar(enviar(peticion));
    }

    /**
     * Sube el autorretrato o el vídeo de una ficha.
     *
     * <p>El contrato usa {@code multipart/form-data} con un único campo llamado
     * {@code archivo}. El tipo MIME se declara para que el servidor rechace
     * formatos que no admite antes de leer el contenido.</p>
     *
     * @param id            identificador de la ficha
     * @param recurso       {@code imagen} o {@code video}
     * @param nombreArchivo nombre original del archivo
     * @param tipoMime      tipo MIME del contenido
     * @param contenido     bytes del archivo
     * @return ficha con la referencia del medio
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el medio supera los límites o falta permiso
     */
    public Personaje subirMedio(UUID id, String recurso, String nombreArchivo, String tipoMime, byte[] contenido)
            throws ExcepcionConexion, ErrorApi {
        String frontera = "----Anuario" + UUID.randomUUID().toString().replace("-", "");
        byte[] cuerpo = multipart(frontera, "archivo", nombreArchivo, tipoMime, contenido);
        HttpRequest peticion = peticion("characters/" + id + "/" + recurso)
                .header("Accept", "application/json")
                .header("Content-Type", "multipart/form-data; boundary=" + frontera)
                .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo))
                .build();
        return leer(comprobar(enviar(peticion)), Personaje.class,
                "La ficha con el medio nuevo no tiene el formato del contrato.");
    }

    /**
     * Importa desde PotterDB.
     *
     * @param solicitud búsqueda o ficha concreta
     * @return informe de la importación
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o la solicitud no es válida
     */
    public ImportacionResultado importarPotterDb(ImportacionSolicitud solicitud)
            throws ExcepcionConexion, ErrorApi {
        ObjectNode cuerpo = json.createObjectNode();
        if (solicitud.slug() != null) {
            cuerpo.put("slug", solicitud.slug());
        }
        if (solicitud.busqueda() != null) {
            cuerpo.put("busqueda", solicitud.busqueda());
        }
        if (solicitud.casa() != null) {
            cuerpo.put("casa", solicitud.casa().valor());
        }
        cuerpo.put("maximo", solicitud.maximo());
        cuerpo.put("forzarOrigen", solicitud.forzarOrigen());
        return leer(enviarTexto("POST", "import/potterdb", cuerpo), ImportacionResultado.class,
                "El informe de importación no tiene el formato del contrato.");
    }

    /**
     * Resuelve un dato pendiente de revisión.
     *
     * <p>Solo el administrador puede decidir: son datos que ya están en fichas
     * que otros clientes ven. El valor vacío descarta el dato y deja el campo
     * como estaba sin él.</p>
     *
     * @param revisionId identificador del pendiente
     * @param accion     {@code ACEPTAR} o {@code DESCARTAR}
     * @param valor      valor normalizado, o {@code null} al descartar
     * @return pendiente cerrado y ficha tocada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso, el valor no vale o ya se revisó
     */
    public RevisionAplicada revisar(UUID revisionId, String accion, String valor)
            throws ExcepcionConexion, ErrorApi {
        ObjectNode cuerpo = json.createObjectNode().put("accion", accion);
        if (valor != null) {
            cuerpo.put("valor", valor);
        }
        return leer(enviarTexto("PATCH", "reviews/" + revisionId, cuerpo), RevisionAplicada.class,
                "La revisión guardada no tiene el formato del contrato.");
    }

    /**
     * Descarga el catálogo filtrado en CSV.
     *
     * @param filtro búsqueda, casa, rol y orden activos
     * @return contenido del archivo
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso
     */
    public byte[] exportarCsv(FiltroPersonajes filtro) throws ExcepcionConexion, ErrorApi {
        String ruta = "export/csv?" + String.join("&", consulta(filtro));
        HttpRequest peticion = peticion(ruta)
                .header("Accept", "text/csv")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        comprobar(respuesta);
        return respuesta.body();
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
        HttpRequest peticion = peticion(media(referencia, miniatura).toString())
                .header("Accept", "*/*")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = enviar(peticion);
        comprobar(respuesta);
        return respuesta.body();
    }

    // --- Transporte ---------------------------------------------------------

    /**
     * Prepara una petición con el tiempo de espera y el token de la sesión.
     *
     * @param ruta ruta relativa a la base, o dirección absoluta de un medio
     * @return constructor de la petición
     */
    private HttpRequest.Builder peticion(String ruta) {
        HttpRequest.Builder constructor = HttpRequest.newBuilder(
                        ruta.startsWith("http") ? URI.create(ruta) : ajustes.resolver(ruta))
                .timeout(ajustes.tiempoPeticion());
        String actual = token;
        if (actual != null && !actual.isBlank()) {
            constructor.header("Authorization", "Bearer " + actual);
        }
        return constructor;
    }

    /**
     * Envía un cuerpo JSON con el método indicado.
     *
     * @param metodo verbo HTTP
     * @param ruta   ruta relativa a la base
     * @param cuerpo objeto JSON que se envía
     * @return cuerpo de la respuesta como texto
     * @throws ExcepcionConexion si no se pudo completar la petición
     * @throws ErrorApi          si el estado no es 2xx
     */
    private String enviarTexto(String metodo, String ruta, ObjectNode cuerpo) throws ExcepcionConexion, ErrorApi {
        HttpRequest peticion = peticion(ruta)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=utf-8")
                .method(metodo, HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8))
                .build();
        return comprobar(enviar(peticion));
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
     * Comprueba el estado y devuelve el cuerpo como texto.
     *
     * @param respuesta respuesta del servidor
     * @return cuerpo de la respuesta
     * @throws ErrorApi si el estado no es 2xx
     */
    private String comprobar(HttpResponse<byte[]> respuesta) throws ErrorApi {
        String cuerpo = new String(respuesta.body(), StandardCharsets.UTF_8);
        if (respuesta.statusCode() / 100 != 2) {
            throw ErrorApi.desde(respuesta.statusCode(), cuerpo, json);
        }
        return cuerpo;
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
        HttpRequest peticion = peticion(ruta)
                .header("Accept", "application/json")
                .GET()
                .build();
        return comprobar(enviar(peticion));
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
     * Parámetros de consulta comunes al listado y a la exportación.
     *
     * @param filtro filtros activos
     * @return parámetros sin la paginación
     */
    private static List<String> consulta(FiltroPersonajes filtro) {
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
        return parametros;
    }

    /**
     * Compone el cuerpo de un formulario con un solo archivo.
     *
     * @param frontera      separador entre partes
     * @param campo         nombre del campo, {@code archivo}
     * @param nombreArchivo nombre original del archivo
     * @param tipoMime      tipo MIME del contenido
     * @param contenido     bytes del archivo
     * @return cuerpo completo del formulario
     */
    private static byte[] multipart(String frontera, String campo, String nombreArchivo, String tipoMime,
                                    byte[] contenido) {
        String nombre = nombreArchivo == null ? "archivo"
                : nombreArchivo.replaceAll("[^A-Za-z0-9._-]", "_");
        ByteArrayOutputStream salida = new ByteArrayOutputStream(contenido.length + 256);
        salida.writeBytes(("--" + frontera + "\r\n"
                + "Content-Disposition: form-data; name=\"" + campo + "\"; filename=\"" + nombre + "\"\r\n"
                + "Content-Type: " + tipoMime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        salida.writeBytes(contenido);
        salida.writeBytes(("\r\n--" + frontera + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return salida.toByteArray();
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
