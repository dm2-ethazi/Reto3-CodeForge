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
    val descripcion: String?,
    val editorial: Editorial?,
    val medios: CharacterMedia?,
    val ubicacionMuggle: MuggleLocation?,
    val creadoEn: String?,
    val actualizadoEn: String?,
) {
    /** Reduce la ficha a una tarjeta del catálogo y usa SinCasa cuando no hay casa asignada. */
    fun summary() = CharacterSummary(id, nombre, casa ?: "SinCasa", rol, medios?.retrato)
}

/** Características opcionales de una varita; la longitud se expresa en centímetros. */
data class Wand(val madera: String?, val nucleo: String?, val longitudCm: Double?)

/** Contenido editorial opcional: párrafos biográficos, citas, curiosidades y etiquetas. */
data class Editorial(
    val biografia: List<String>?,
    val citas: List<String>?,
    val curiosidades: List<String>?,
    val etiquetas: List<String>?,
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
