/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.CacheDescargada;
import com.codeforge.anuario.modelo.EstadoCache;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.SobreAnuario;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.msgpack.jackson.dataformat.MessagePackFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Caché {@code .anu} del catálogo.
 *
 * <p>El sobre lo genera el servidor en MessagePack y el cliente lo guarda byte a
 * byte, sin recomponerlo: la huella del archivo se comprueba contra el
 * {@code ETag} de la respuesta, y la huella declarada dentro del sobre se
 * recalcula serializando el mapa sin la clave {@code sha256}, que es como la
 * calcula el servidor.</p>
 *
 * <p>La lectura no necesita la API: es lo que permite consultar el catálogo
 * cuando el servidor no está disponible. Si el archivo no cuadra con su
 * huella, se descarta: mejor quedarse sin caché que enseñar un catálogo que no
 * es el del anuario.</p>
 */
public final class CacheServicio {

    /** Lector del sobre, independiente del cliente HTTP. */
    private static final ObjectMapper MENSAJES = new ObjectMapper(new MessagePackFactory())
            .registerModule(new JavaTimeModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /** Cliente de la API. */
    private final ApiCliente api;

    /**
     * Crea el servicio.
     *
     * @param api cliente con el token de la sesión
     */
    public CacheServicio(ApiCliente api) {
        this.api = api;
    }

    /**
     * Consulta el estado publicado del sobre.
     *
     * @return versión, fecha, total y huella
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o la respuesta no encaja
     */
    public EstadoCache estado() throws ExcepcionConexion, ErrorApi {
        return api.estadoCache();
    }

    /**
     * Descarga el sobre y lo guarda, comprobando su huella.
     *
     * @param destino archivo donde se escribe
     * @return sobre descargado
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso, el sobre no cuadra o no se puede escribir
     */
    public SobreAnuario descargar(Path destino) throws ExcepcionConexion, ErrorApi {
        CacheDescargada descarga = api.descargarCache();
        String etiqueta = descarga.etiquetaLimpia();
        if (etiqueta != null && !etiqueta.equalsIgnoreCase(sha256(descarga.datos()))) {
            throw ErrorApi.respuestaInvalida(
                    "El sobre .anu no coincide con la etiqueta del servidor; no se guarda.", null);
        }
        SobreAnuario sobre = interpretar(descarga.datos());
        try {
            Files.write(destino, descarga.datos());
        } catch (IOException fallo) {
            throw ErrorApi.respuestaInvalida("No se pudo escribir " + destino.getFileName() + ".", fallo);
        }
        return sobre;
    }

    /**
     * Lee un sobre guardado en disco.
     *
     * @param archivo archivo {@code .anu}
     * @return catálogo leído
     * @throws ErrorApi si el archivo no es un sobre válido o su huella no cuadra
     */
    public SobreAnuario leer(Path archivo) throws ErrorApi {
        byte[] datos;
        try {
            datos = Files.readAllBytes(archivo);
        } catch (IOException fallo) {
            throw ErrorApi.respuestaInvalida("No se pudo leer " + archivo.getFileName() + ".", fallo);
        }
        return interpretar(datos);
    }

    /**
     * Lee los bytes de un sobre y comprueba su huella declarada.
     *
     * @param datos cuerpo MessagePack
     * @return sobre verificado
     * @throws ErrorApi si no se puede leer o la huella no coincide
     */
    public SobreAnuario interpretar(byte[] datos) throws ErrorApi {
        SobreAnuario sobre;
        try {
            sobre = MENSAJES.readValue(datos, SobreAnuario.class);
        } catch (IOException fallo) {
            throw ErrorApi.respuestaInvalida("El archivo no es un sobre .anu legible.", fallo);
        }
        if (sobre.sha256() == null || sobre.sha256().isBlank()) {
            throw ErrorApi.respuestaInvalida("El sobre .anu no declara su huella.", null);
        }
        try {
            Map<String, Object> mapa = MENSAJES.readValue(datos,
                    new TypeReference<LinkedHashMap<String, Object>>() { });
            mapa.remove("sha256");
            String calculada = sha256(MENSAJES.writeValueAsBytes(mapa));
            if (!sobre.huellaCoincide(calculada)) {
                throw ErrorApi.respuestaInvalida(
                        "La caché no coincide con su huella: puede estar incompleta.", null);
            }
        } catch (IOException fallo) {
            throw ErrorApi.respuestaInvalida("El sobre .anu no se pudo verificar.", fallo);
        }
        return sobre;
    }

    /**
     * Huella SHA-256 de unos bytes.
     *
     * @param datos contenido
     * @return huella en hexadecimal minúscula
     */
    public static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (NoSuchAlgorithmException fallo) {
            throw new IllegalStateException("El equipo no tiene SHA-256.", fallo);
        }
    }
}
