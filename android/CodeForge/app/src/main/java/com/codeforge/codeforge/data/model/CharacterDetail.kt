package com.codeforge.codeforge.data.model

import com.codeforge.codeforge.data.remote.CharacterSummary
import com.codeforge.codeforge.data.remote.mediaHash

/** Ficha completa de un personaje con datos editoriales, medios y ubicación muggle opcionales. */
data class CharacterDetail(
    val id: String,
    val slug: String?,
    val nombre: String,
    val casa: String?,
    val rol: String?,
    val alias: List<String>?,
    val varita: Wand?,
    val editorial: Editorial?,
    val medios: CharacterMedia?,
    val ubicacionMuggle: MuggleLocation?,
    val creadoEn: String?,
    val actualizadoEn: String?,
    val anioNacimiento: Int? = null,
    val fechaNacimiento: String? = null,
    val lugarNacimiento: String? = null,
    val paisNacimiento: String? = null,
    val especie: String? = null,
    val genero: String? = null,
    val linaje: String? = null,
    val patronus: String? = null,
    val animagus: String? = null,
    val origenId: String? = null,
) {
    /** Reduce la ficha al contrato de listado, conservando alias y fecha también sin conexión. */
    fun summary() = CharacterSummary(
        id, nombre, casa?.takeUnless { it == "SinCasa" } ?: "Sin casa", rol, medios?.retrato,
        slug = slug, alias = alias, actualizadoEn = actualizadoEn,
    )
}

/** Características opcionales de una varita; la longitud se expresa en centímetros. */
data class Wand(val madera: String?, val nucleo: String?, val longitudCm: Double?)

/** Contenido editorial opcional: párrafos biográficos, citas, curiosidades y etiquetas. */
data class Editorial(
    val biografia: List<String>?,
    val citas: List<String>?,
    val curiosidades: List<String>?,
    val etiquetas: List<String>?,
    val revisionUsuario: String? = null,
    val revisionFecha: String? = null,
)

/** Referencias de retrato, autorretrato y vídeo asociadas a la ficha. */
data class CharacterMedia(val retrato: String?, val autorretrato: String?, val video: String?)

/** Coordenadas geográficas en grados decimales y nombre del lugar asociado al personaje. */
data class MuggleLocation(val latitud: Double, val longitud: Double, val nombreLugar: String)

/**
 * Resuelve una referencia multimedia válida dentro de [baseUrl]; devuelve null si no contiene un hash
 * admitido.
 */
fun mediaUrl(baseUrl: String, reference: String?): String? =
    mediaHash(reference)?.let { "${baseUrl}media/$it" }

/**
 * Estado de una petición que conserva el último dato mientras informa de carga o error.
 *
 * @param T Tipo del contenido presentado por la pantalla.
 */
data class ScreenState<T>(
    val data: T? = null,
    val loading: Boolean = false,
    val error: Throwable? = null,
)
