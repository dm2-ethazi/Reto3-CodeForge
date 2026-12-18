/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Error devuelto por la API, ya interpretado.
 *
 * <p>La API responde siempre con el mismo sobre:
 * {@code {codigo, mensaje, traza_id, detalles[]}}. Se conserva el identificador
 * de traza porque es lo que permite cruzar un fallo de la interfaz con el
 * registro del servidor.</p>
 */
public final class ErrorApi extends RuntimeException {

    /** Versión de la clase para la serialización de Java. */
    private static final long serialVersionUID = 1L;

    /** Código estable del contrato. */
    private final String codigo;

    /** Identificador de la petición en el servidor, si lo hubo. */
    private final String trazaId;

    /** Campos rechazados, vacío si el error es general. */
    private final transient List<DetalleError> detalles;

    /** Estado HTTP de la respuesta, o {@code 0} si no hubo respuesta válida. */
    private final int estado;

    /**
     * Construye el error.
     *
     * @param estado   código HTTP
     * @param codigo   código del contrato
     * @param mensaje  mensaje legible
     * @param trazaId  identificador de traza, puede ser nulo
     * @param detalles campos rechazados
     */
    public ErrorApi(int estado, String codigo, String mensaje, String trazaId, List<DetalleError> detalles) {
        super(mensaje);
        this.estado = estado;
        this.codigo = codigo;
        this.trazaId = trazaId;
        this.detalles = List.copyOf(detalles);
    }

    /**
     * Interpreta el cuerpo de una respuesta de error.
     *
     * @param estado código HTTP recibido
     * @param cuerpo cuerpo de la respuesta, posiblemente vacío o no JSON
     * @param json   mapeador con el que leerlo
     * @return error listo para mostrar
     */
    public static ErrorApi desde(int estado, String cuerpo, ObjectMapper json) {
        String codigo = "ERROR_CLIENTE";
        String mensaje = "El servidor respondió " + estado + " sin un mensaje legible.";
        String traza = null;
        List<DetalleError> detalles = List.of();
        if (cuerpo != null && !cuerpo.isBlank()) {
            try {
                JsonNode raiz = json.readTree(cuerpo);
                if (raiz.isObject()) {
                    codigo = texto(raiz, "codigo", codigo);
                    mensaje = texto(raiz, "mensaje", mensaje);
                    traza = texto(raiz, "traza_id", null);
                    JsonNode lista = raiz.get("detalles");
                    if (lista != null && lista.isArray()) {
                        List<DetalleError> leidos = new ArrayList<>();
                        for (JsonNode nodo : lista) {
                            leidos.add(new DetalleError(texto(nodo, "campo", ""), texto(nodo, "motivo", "")));
                        }
                        detalles = List.copyOf(leidos);
                    }
                }
            } catch (JsonProcessingException ignorada) {
                // El cuerpo no era JSON: se mantiene el mensaje genérico.
            }
        }
        return new ErrorApi(estado, codigo, mensaje, traza, detalles);
    }

    /**
     * Error de una respuesta que sí llegó pero no tiene la forma esperada.
     *
     * @param mensaje explicación para el usuario
     * @param causa   fallo original, puede ser nulo
     * @return error con estado {@code 0} y código {@code RESPUESTA_INVALIDA}
     */
    public static ErrorApi respuestaInvalida(String mensaje, Throwable causa) {
        ErrorApi error = new ErrorApi(0, "RESPUESTA_INVALIDA", mensaje, null, List.of());
        if (causa != null) {
            error.initCause(causa);
        }
        return error;
    }

    /**
     * Lee un campo de texto de un nodo.
     *
     * @param nodo     nodo del que leer
     * @param campo    nombre del campo
     * @param porDefecto valor si falta o no es textual
     * @return texto encontrado o el valor por defecto
     */
    private static String texto(JsonNode nodo, String campo, String porDefecto) {
        JsonNode valor = nodo.get(campo);
        return valor != null && valor.isTextual() ? valor.asText() : porDefecto;
    }

    /** @return código del contrato, por ejemplo {@code NO_AUTENTICADO} */
    public String codigo() {
        return codigo;
    }

    /** @return identificador de traza, o {@code null} */
    public String trazaId() {
        return trazaId;
    }

    /** @return campos rechazados, vacío si no los hay */
    public List<DetalleError> detalles() {
        return detalles;
    }

    /** @return estado HTTP, o {@code 0} si el error es de interpretación */
    public int estado() {
        return estado;
    }

    /**
     * Resume los campos rechazados en una línea.
     *
     * @return texto tipo {@code campo: motivo; campo: motivo}, o cadena vacía
     */
    public String pista() {
        return detalles.stream()
                .map(detalle -> detalle.campo() + ": " + detalle.motivo())
                .reduce((izquierda, derecha) -> izquierda + "; " + derecha)
                .orElse("");
    }
}
