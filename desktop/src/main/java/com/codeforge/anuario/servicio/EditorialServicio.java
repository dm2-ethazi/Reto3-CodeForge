/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.DocumentoXml;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.Personaje;

import java.util.Arrays;
import java.util.List;

/**
 * Edición del bloque editorial que vive en BaseX.
 *
 * <p>El texto no está en PostgreSQL: el servidor guarda un documento XML por
 * ficha con la identidad en modo espejo y el editorial completo. Al guardar se
 * manda la etiqueta de versión del documento en {@code If-Match}; si otra
 * persona escribió antes, el servidor contesta {@code 409 CONFLICTO_EDICION} y
 * el cliente pide reabrir la ficha en vez de pisar el trabajo ajeno.</p>
 *
 * <p>Los formularios trabajan con un texto por línea, porque es como se revisa
 * un editorial de verdad; aquí se convierte a listas y se limpian los huecos.</p>
 */
public final class EditorialServicio {

    /** Cliente de la API. */
    private final ApiCliente api;

    /**
     * Crea el servicio.
     *
     * @param api cliente con el token de la sesión
     */
    public EditorialServicio(ApiCliente api) {
        this.api = api;
    }

    /**
     * Lee el documento XML de una ficha.
     *
     * @param slug clave de la ficha
     * @return documento con su etiqueta de versión
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el documento no existe o falta permiso
     */
    public DocumentoXml documento(String slug) throws ExcepcionConexion, ErrorApi {
        return api.documentoXml(slug);
    }

    /**
     * Guarda el editorial y devuelve la ficha ya recargada.
     *
     * @param personaje ficha editada
     * @param editorial texto nuevo
     * @return ficha con el editorial guardado
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o hay conflicto de edición
     */
    public Personaje guardar(Personaje personaje, Editorial editorial) throws ExcepcionConexion, ErrorApi {
        DocumentoXml documento = api.documentoXml(personaje.slug());
        return guardar(personaje, editorial, documento.etag());
    }

    /**
     * Guarda el editorial con una etiqueta ya leída.
     *
     * <p>Es lo que usa el diálogo: la etiqueta se leyó al abrirlo, así que si
     * alguien escribió mientras tanto el servidor contesta conflicto y no se
     * pisa su texto.</p>
     *
     * @param personaje ficha editada
     * @param editorial texto nuevo
     * @param etag      etiqueta de la versión leída
     * @return ficha con el editorial guardado
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o hay conflicto de edición
     */
    public Personaje guardar(Personaje personaje, Editorial editorial, String etag)
            throws ExcepcionConexion, ErrorApi {
        api.guardarEditorial(personaje.slug(), editorial, etag);
        return api.personaje(personaje.id());
    }

    /**
     * Convierte el texto del formulario en párrafos.
     *
     * @param texto texto con una entrada por línea
     * @return líneas limpias, sin vacías
     */
    public static List<String> lineas(String texto) {
        if (texto == null || texto.isBlank()) {
            return List.of();
        }
        return Arrays.stream(texto.split("\\R"))
                .map(String::trim)
                .filter(linea -> !linea.isEmpty())
                .toList();
    }

    /**
     * Convierte párrafos en el texto del formulario.
     *
     * @param lineas párrafos del editorial
     * @return texto con una entrada por línea
     */
    public static String texto(List<String> lineas) {
        return String.join("\n", lineas);
    }

    /**
     * Convierte etiquetas separadas por comas.
     *
     * @param texto texto del campo
     * @return etiquetas limpias y sin repetir
     */
    public static List<String> etiquetas(String texto) {
        if (texto == null || texto.isBlank()) {
            return List.of();
        }
        return Arrays.stream(texto.split(","))
                .map(String::trim)
                .filter(etiqueta -> !etiqueta.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * Une etiquetas para el campo del formulario.
     *
     * @param etiquetas etiquetas de la ficha
     * @return texto separado por comas
     */
    public static String etiquetasComoTexto(List<String> etiquetas) {
        return String.join(", ", etiquetas);
    }
}
