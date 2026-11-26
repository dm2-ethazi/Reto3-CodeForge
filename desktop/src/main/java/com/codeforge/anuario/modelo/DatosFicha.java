package com.codeforge.anuario.modelo;

import java.util.List;

/**
 * Datos editables de una ficha.
 *
 * <p>Es la forma común del alta y de la edición: el alta manda todos los
 * campos y la edición compara con la ficha original para enviar solo lo que
 * cambió, que es lo que espera un {@code PATCH}. El {@code slug} solo se envía
 * al crear: la API no permite cambiarlo después.</p>
 *
 * @param nombre      nombre completo, obligatorio
 * @param slug        clave legible, solo en el alta
 * @param casa        casa del personaje
 * @param rol         cargo o papel, puede ser nulo
 * @param alias       otras formas de nombrarlo
 * @param descripcion resumen libre, puede ser nulo
 * @param madera      madera de la varita, puede ser nula
 * @param nucleo      núcleo de la varita, puede ser nulo
 * @param longitudCm  longitud de la varita, puede ser nula
 * @param ubicacion   lugar muggle, puede ser nulo
 */
public record DatosFicha(
        String nombre,
        String slug,
        Casa casa,
        String rol,
        List<String> alias,
        String descripcion,
        String madera,
        String nucleo,
        Double longitudCm,
        UbicacionMuggle ubicacion) {

    /**
     * Normaliza los textos y la lista de alias.
     */
    public DatosFicha {
        nombre = nombre == null ? "" : nombre.trim();
        slug = slug == null || slug.isBlank() ? null : slug.trim();
        casa = casa == null ? Casa.SIN_CASA : casa;
        rol = rol == null || rol.isBlank() ? null : rol.trim();
        alias = alias == null ? List.of() : List.copyOf(alias);
        descripcion = descripcion == null || descripcion.isBlank() ? null : descripcion.trim();
        madera = madera == null || madera.isBlank() ? null : madera.trim();
        nucleo = nucleo == null || nucleo.isBlank() ? null : nucleo.trim();
    }

    /**
     * Datos vacíos para un alta.
     *
     * @return formulario inicial
     */
    public static DatosFicha nueva() {
        return new DatosFicha(null, null, Casa.SIN_CASA, null, List.of(), null, null, null, null, null);
    }

    /**
     * Datos de una ficha existente, para editarla.
     *
     * @param personaje ficha recibida del servidor
     * @return datos equivalentes en el formulario
     */
    public static DatosFicha desde(Personaje personaje) {
        Varita varita = personaje.varita();
        return new DatosFicha(
                personaje.nombre(),
                personaje.slug(),
                personaje.casa(),
                personaje.rol(),
                personaje.alias(),
                personaje.descripcion(),
                varita == null ? null : varita.madera(),
                varita == null ? null : varita.nucleo(),
                varita == null ? null : varita.longitudCm(),
                personaje.ubicacionMuggle());
    }

    /**
     * Indica si hay algún dato de varita.
     *
     * @return {@code true} si la madera, el núcleo o la medida existen
     */
    public boolean tieneVarita() {
        return madera != null || nucleo != null || longitudCm != null;
    }

    /**
     * Varita a enviar, o {@code null} si no hay datos.
     *
     * @return varita construida con los campos presentes
     */
    public Varita varita() {
        return tieneVarita() ? new Varita(madera, nucleo, longitudCm) : null;
    }
}
