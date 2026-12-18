/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Respuesta de {@code POST /auth/token}.
 *
 * <p>Los nombres llegan en snake_case, tal y como los publica la API; el resto
 * del contrato usa camelCase. La anotación por campo evita configurar el
 * mapeador entero para una sola excepción.</p>
 *
 * @param token    JWT que se envía como {@code Authorization: Bearer}
 * @param tipo     esquema del token, siempre {@code bearer}
 * @param segundos vida del token en segundos
 * @param rol      rol concedido
 * @param correo   cuenta autenticada
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TokenRespuesta(
        @JsonProperty("access_token") String token,
        @JsonProperty("token_type") String tipo,
        @JsonProperty("expires_in") long segundos,
        Rol rol,
        String correo) {
}
