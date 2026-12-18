/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Datos agregados que alimentan el informe del anuario.
 *
 * <p>El servidor no manda el catálogo entero: manda los recuentos por casa y
 * por rol y cuántas fichas tienen cada tipo de material. Con eso el informe se
 * compone sin depender de la paginación del listado.</p>
 *
 * @param generadoEn        momento en que el servidor calculó los datos
 * @param total             fichas del catálogo
 * @param porCasa           recuento por casa
 * @param porRol            recuento por rol
 * @param conRetrato        fichas con retrato
 * @param conAutorretrato   fichas con autorretrato
 * @param conVideo          fichas con vídeo
 * @param conUbicacionMuggle fichas con lugar muggle
 * @param conVarita         fichas con varita descrita
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InformeAnuario(
        Instant generadoEn,
        int total,
        List<TotalCasa> porCasa,
        List<TotalRol> porRol,
        int conRetrato,
        int conAutorretrato,
        int conVideo,
        int conUbicacionMuggle,
        int conVarita) {

    /**
     * Normaliza las listas.
     */
    public InformeAnuario {
        porCasa = porCasa == null ? List.of() : List.copyOf(porCasa);
        porRol = porRol == null ? List.of() : List.copyOf(porRol);
    }

    /**
     * Recuento de una casa.
     *
     * @param casa  casa del dominio
     * @param total fichas de esa casa
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TotalCasa(Casa casa, int total) {

        /**
         * Nombre para el informe.
         *
         * @return etiqueta en castellano
         */
        public String etiqueta() {
            return casa == null ? "Sin casa" : casa.etiqueta();
        }
    }

    /**
     * Recuento de un rol.
     *
     * @param rol   cargo o papel
     * @param total fichas con ese rol
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TotalRol(String rol, int total) {

        /**
         * Nombre para el informe.
         *
         * @return rol, o un guion si el servidor no lo indicó
         */
        public String etiqueta() {
            return rol == null || rol.isBlank() ? "Sin rol" : rol;
        }
    }

    /**
     * Fila del informe, ya plana para la plantilla.
     *
     * @param apartado sección a la que pertenece
     * @param detalle  casa o rol
     * @param total    fichas
     */
    public record Fila(String apartado, String detalle, int total) {
    }

    /**
     * Filas de la tabla: primero casas y después roles.
     *
     * @return lista lista para el origen de datos del informe
     */
    public List<Fila> filas() {
        List<Fila> filas = new ArrayList<>();
        porCasa.forEach(total -> filas.add(new Fila("Casa", total.etiqueta(), total.total())));
        porRol.forEach(total -> filas.add(new Fila("Rol", total.etiqueta(), total.total())));
        return filas;
    }

    /**
     * Fichas con algún material audiovisual.
     *
     * <p>Los recuentos del servidor son independientes entre sí: una ficha con
     * retrato y vídeo cuenta en los dos. Por eso se suman como «material
     * disponible», no como fichas distintas.</p>
     *
     * @return suma de retratos, autorretratos y vídeos
     */
    public int materiales() {
        return conRetrato + conAutorretrato + conVideo;
    }
}
