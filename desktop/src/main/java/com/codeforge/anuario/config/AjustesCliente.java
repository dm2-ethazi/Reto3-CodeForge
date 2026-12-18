/**
 * @author Alain
 */
package com.codeforge.anuario.config;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/**
 * Parámetros de conexión con la API.
 *
 * <p>La dirección base termina siempre en barra para que
 * {@link #resolver(String)} componga rutas relativas sin perder el prefijo
 * {@code /api/v1}. El valor se lee, por este orden, de la propiedad de sistema
 * {@code anuario.api}, de la variable de entorno {@code ANUARIO_API} o del valor
 * por defecto de desarrollo.</p>
 *
 * @param base             origen de la API, con barra final
 * @param tiempoConexion   espera máxima para abrir la conexión
 * @param tiempoPeticion   espera máxima para recibir la respuesta completa
 */
public record AjustesCliente(URI base, Duration tiempoConexion, Duration tiempoPeticion) {

    /** Propiedad de sistema que permite apuntar a otro servidor. */
    public static final String CLAVE_SISTEMA = "anuario.api";

    /** Variable de entorno equivalente a {@link #CLAVE_SISTEMA}. */
    public static final String CLAVE_ENTORNO = "ANUARIO_API";

    /** API desplegada del reto (la documentación vive en {@code /docs}). */
    public static final String BASE_POR_DEFECTO = "https://anuario-api.tailcfa8c2.ts.net/api/v1";

    /**
     * Normaliza la dirección y comprueba los tiempos.
     *
     * @throws IllegalArgumentException si la dirección no es absoluta o algún
     *                                  tiempo no es positivo
     */
    public AjustesCliente {
        Objects.requireNonNull(base, "La dirección de la API es obligatoria.");
        Objects.requireNonNull(tiempoConexion, "El tiempo de conexión es obligatorio.");
        Objects.requireNonNull(tiempoPeticion, "El tiempo de petición es obligatorio.");
        if (!base.isAbsolute()) {
            throw new IllegalArgumentException("La dirección de la API debe ser absoluta: " + base);
        }
        if (tiempoConexion.isNegative() || tiempoConexion.isZero()
                || tiempoPeticion.isNegative() || tiempoPeticion.isZero()) {
            throw new IllegalArgumentException("Los tiempos de espera deben ser positivos.");
        }
        String texto = base.toString().replaceAll("/+$", "");
        base = URI.create(texto + "/");
    }

    /**
     * Construye los ajustes de desarrollo.
     *
     * @return ajustes leídos del entorno o los de por defecto
     */
    public static AjustesCliente porDefecto() {
        String valor = System.getProperty(CLAVE_SISTEMA);
        if (valor == null || valor.isBlank()) {
            valor = System.getenv(CLAVE_ENTORNO);
        }
        if (valor == null || valor.isBlank()) {
            valor = BASE_POR_DEFECTO;
        }
        return new AjustesCliente(URI.create(valor.trim()), Duration.ofSeconds(6), Duration.ofSeconds(20));
    }

    /**
     * Construye los ajustes con una dirección concreta y los tiempos de red
     * habituales.
     *
     * @param valor dirección base de la API
     * @return ajustes listos para el cliente
     * @throws IllegalArgumentException si la dirección no es válida
     */
    public static AjustesCliente conBase(String valor) {
        return new AjustesCliente(URI.create(valor.trim()), Duration.ofSeconds(6), Duration.ofSeconds(20));
    }

    /**
     * Compone una ruta relativa sobre la base.
     *
     * @param ruta ruta sin barra inicial, por ejemplo {@code auth/token}
     * @return dirección absoluta del recurso
     */
    public URI resolver(String ruta) {
        String limpia = ruta.startsWith("/") ? ruta.substring(1) : ruta;
        return base.resolve(limpia);
    }

    /**
     * Devuelve el origen sin la barra final, para mostrarlo en la interfaz.
     *
     * @return dirección legible de la API
     */
    public String origen() {
        return base.toString().replaceAll("/+$", "");
    }
}
