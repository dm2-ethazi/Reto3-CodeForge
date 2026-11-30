package com.codeforge.codeforge.data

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
    fun summary() = CharacterSummary(id, nombre, casa ?: "SinCasa", rol, medios?.retrato)
}

data class Wand(val madera: String?, val nucleo: String?, val longitudCm: Double?)

data class Editorial(
    val biografia: List<String>?,
    val citas: List<String>?,
    val curiosidades: List<String>?,
    val etiquetas: List<String>?,
)

data class CharacterMedia(val retrato: String?, val autorretrato: String?, val video: String?)

data class MuggleLocation(val latitud: Double, val longitud: Double, val nombreLugar: String)

fun mediaUrl(baseUrl: String, hash: String?): String? =
    hash?.takeIf { it.matches(Regex("[a-fA-F0-9]{64}")) }?.let { "${baseUrl}media/$it" }

data class ScreenState<T>(
    val data: T? = null,
    val loading: Boolean = false,
    val error: Throwable? = null,
)
