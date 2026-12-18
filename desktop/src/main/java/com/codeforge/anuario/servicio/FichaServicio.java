/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.DatosFicha;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.ImportacionResultado;
import com.codeforge.anuario.modelo.ImportacionSolicitud;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.RevisionAplicada;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.codeforge.anuario.modelo.Varita;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Casos de uso de escritura del anuario.
 *
 * <p>Traduce el formulario a los cuerpos del contrato: en el alta manda todo lo
 * que se rellenó y en la edición compara con la ficha original para enviar solo
 * los campos que cambiaron, que es lo que espera un {@code PATCH}. Así dos
 * personas pueden editar fichas distintas sin pisarse.</p>
 *
 * <p>El servicio no decide permisos: el servidor comprueba el rol del token en
 * cada llamada y responde {@code SIN_PERMISO} si no alcanza.</p>
 */
public final class FichaServicio {

    /** Cliente con el token de la sesión. */
    private final ApiCliente api;

    /** Constructor de los cuerpos JSON. */
    private final ObjectMapper json = new ObjectMapper();

    /**
     * Crea el servicio.
     *
     * @param api cliente de la API
     */
    public FichaServicio(ApiCliente api) {
        this.api = api;
    }

    /**
     * Da de alta una ficha.
     *
     * @param datos formulario relleno
     * @return ficha creada por el servidor
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el alta no es válida o falta permiso
     */
    public Personaje crear(DatosFicha datos) throws ExcepcionConexion, ErrorApi {
        return api.crearPersonaje(alta(datos));
    }

    /**
     * Guarda los cambios de una ficha.
     *
     * @param id       identificador de la ficha
     * @param original datos tal y como estaban
     * @param nuevos   datos del formulario
     * @return ficha actualizada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el parche no es válido o falta permiso
     */
    public Personaje actualizar(UUID id, DatosFicha original, DatosFicha nuevos)
            throws ExcepcionConexion, ErrorApi {
        ObjectNode parche = parche(original, nuevos);
        if (parche.isEmpty()) {
            throw ErrorApi.respuestaInvalida("No hay cambios que guardar.", null);
        }
        return api.parchearPersonaje(id, parche);
    }

    /**
     * Guarda el lugar muggle de una ficha.
     *
     * @param id      identificador de la ficha
     * @param lugar   coordenadas y nombre del sitio
     * @return ficha actualizada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si la ubicación no es válida o falta permiso
     */
    public Personaje guardarUbicacion(UUID id, UbicacionMuggle lugar) throws ExcepcionConexion, ErrorApi {
        return api.guardarUbicacion(id, lugar);
    }

    /**
     * Borra una ficha.
     *
     * @param id identificador de la ficha
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso o la ficha ya no existe
     */
    public void eliminar(UUID id) throws ExcepcionConexion, ErrorApi {
        api.eliminarPersonaje(id);
    }

    /**
     * Sube el autorretrato de una ficha.
     *
     * @param id          identificador de la ficha
     * @param nombre      nombre del archivo elegido
     * @param tipoMime    tipo MIME real del archivo
     * @param contenido   bytes del archivo
     * @return ficha con la nueva referencia
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el medio no es válido o falta permiso
     */
    public Personaje subirAutorretrato(UUID id, String nombre, String tipoMime, byte[] contenido)
            throws ExcepcionConexion, ErrorApi {
        return api.subirMedio(id, "imagen", nombre, tipoMime, contenido);
    }

    /**
     * Sube el vídeo de presentación.
     *
     * @param id        identificador de la ficha
     * @param nombre    nombre del archivo elegido
     * @param contenido bytes del archivo
     * @return ficha con la nueva referencia
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el vídeo no es válido o falta permiso
     */
    public Personaje subirVideo(UUID id, String nombre, byte[] contenido) throws ExcepcionConexion, ErrorApi {
        return api.subirMedio(id, "video", nombre, "video/mp4", contenido);
    }

    /**
     * Importa desde PotterDB.
     *
     * @param solicitud búsqueda o ficha concreta
     * @return informe con los contadores y los candidatos
     * @throws ExcepcionConexion si el servidor o PotterDB no responden
     * @throws ErrorApi          si falta permiso o la solicitud no es válida
     */
    public ImportacionResultado importar(ImportacionSolicitud solicitud) throws ExcepcionConexion, ErrorApi {
        return api.importarPotterDb(solicitud);
    }

    /**
     * Resuelve un dato dudoso de una importación.
     *
     * @param revision identificador del pendiente
     * @param accion   {@code ACEPTAR} o {@code DESCARTAR}
     * @param valor    valor normalizado, o {@code null} al descartar
     * @return pendiente cerrado y ficha tocada
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso, el valor no vale o ya se revisó
     */
    public RevisionAplicada revisar(UUID revision, String accion, String valor)
            throws ExcepcionConexion, ErrorApi {
        return api.revisar(revision, accion, valor);
    }

    /**
     * Exporta el catálogo filtrado a CSV.
     *
     * @param filtro filtros activos del listado
     * @return contenido del archivo
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si falta permiso
     */
    public byte[] exportar(FiltroPersonajes filtro) throws ExcepcionConexion, ErrorApi {
        return api.exportarCsv(filtro);
    }

    /**
     * Cuerpo de un alta.
     *
     * @param datos formulario relleno
     * @return JSON del contrato
     */
    ObjectNode alta(DatosFicha datos) {
        ObjectNode nodo = json.createObjectNode();
        nodo.put("nombre", datos.nombre());
        if (datos.slug() != null) {
            nodo.put("slug", datos.slug());
        }
        nodo.put("casa", datos.casa().valor());
        if (datos.rol() != null) {
            nodo.put("rol", datos.rol());
        }
        if (!datos.alias().isEmpty()) {
            ArrayNode alias = nodo.putArray("alias");
            datos.alias().forEach(alias::add);
        }
        if (datos.tieneVarita()) {
            nodo.set("varita", varita(datos.varita()));
        }
        if (datos.ubicacion() != null) {
            nodo.set("ubicacionMuggle", ubicacion(datos.ubicacion()));
        }
        return nodo;
    }

    /**
     * Cuerpo de un parche con los campos que cambiaron.
     *
     * @param original datos anteriores
     * @param nuevos   datos del formulario
     * @return JSON con solo las diferencias
     */
    ObjectNode parche(DatosFicha original, DatosFicha nuevos) {
        ObjectNode nodo = json.createObjectNode();
        if (!Objects.equals(original.nombre(), nuevos.nombre())) {
            nodo.put("nombre", nuevos.nombre());
        }
        if (original.casa() != nuevos.casa()) {
            nodo.put("casa", nuevos.casa().valor());
        }
        if (!Objects.equals(original.rol(), nuevos.rol())) {
            if (nuevos.rol() == null) {
                nodo.putNull("rol");
            } else {
                nodo.put("rol", nuevos.rol());
            }
        }
        if (!original.alias().equals(nuevos.alias())) {
            ArrayNode alias = nodo.putArray("alias");
            nuevos.alias().forEach(alias::add);
        }
        if (!varitaIgual(original.varita(), nuevos.varita())) {
            if (nuevos.tieneVarita()) {
                nodo.set("varita", varita(nuevos.varita()));
            } else {
                nodo.putNull("varita");
            }
        }
        if (!Objects.equals(original.ubicacion(), nuevos.ubicacion())) {
            if (nuevos.ubicacion() == null) {
                nodo.putNull("ubicacionMuggle");
            } else {
                nodo.set("ubicacionMuggle", ubicacion(nuevos.ubicacion()));
            }
        }
        return nodo;
    }

    /**
     * Compara dos varitas campo a campo.
     *
     * @param anterior varita previa, puede ser nula
     * @param nueva    varita nueva, puede ser nula
     * @return {@code true} si son equivalentes
     */
    private static boolean varitaIgual(Varita anterior, Varita nueva) {
        if (anterior == null || nueva == null) {
            return anterior == nueva;
        }
        return Objects.equals(anterior.madera(), nueva.madera())
                && Objects.equals(anterior.nucleo(), nueva.nucleo())
                && Objects.equals(anterior.longitudCm(), nueva.longitudCm());
    }

    /**
     * Construye el objeto de una varita.
     *
     * @param datos varita con al menos un campo
     * @return JSON de la varita
     */
    private ObjectNode varita(Varita datos) {
        ObjectNode nodo = json.createObjectNode();
        if (datos.madera() != null) {
            nodo.put("madera", datos.madera());
        }
        if (datos.nucleo() != null) {
            nodo.put("nucleo", datos.nucleo());
        }
        if (datos.longitudCm() != null) {
            nodo.put("longitudCm", datos.longitudCm());
        }
        return nodo;
    }

    /**
     * Construye el objeto de una ubicación.
     *
     * @param lugar coordenadas y nombre
     * @return JSON de la ubicación
     */
    private ObjectNode ubicacion(UbicacionMuggle lugar) {
        ObjectNode nodo = json.createObjectNode();
        nodo.put("latitud", lugar.latitud());
        nodo.put("longitud", lugar.longitud());
        nodo.put("nombreLugar", lugar.nombreLugar());
        return nodo;
    }

    /**
     * Lista de alias escrita en el formulario.
     *
     * @param texto alias separados por comas
     * @return alias limpios, sin vacíos ni duplicados
     */
    public static List<String> aliasDesde(String texto) {
        if (texto == null || texto.isBlank()) {
            return List.of();
        }
        return List.of(texto.split(",")).stream()
                .map(String::trim)
                .filter(alias -> !alias.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * Texto del formulario a partir de una lista de alias.
     *
     * @param alias alias de la ficha
     * @return texto separado por comas
     */
    public static String aliasComoTexto(List<String> alias) {
        return String.join(", ", alias);
    }
}
