package com.codeforge.codeforge.data.media

import com.codeforge.codeforge.data.model.MuggleLocation

/** Motivo de rechazo de una operación de edición que puede traducirse a un mensaje de interfaz. */
enum class MediaIssue {
    /** Imagen cuyo formato, tamaño o dimensiones no cumplen los límites. */
    IMAGE,
    /** Vídeo cuyo formato, tamaño, duración o dimensiones no cumplen los límites. */
    VIDEO,
    /** Operación de escritura no permitida para la sesión o el estado de conexión. */
    PERMISSION,
    /** Coordenadas o nombre del lugar no válidos. */
    LOCATION,
}

/** Rechazo de validación con un motivo identificable y una causa técnica opcional. */
class MediaRejected(val issue: MediaIssue, cause: Throwable? = null) :
    IllegalArgumentException(issue.name, cause)

/** Límites y validaciones compartidos para imágenes, vídeos y ubicaciones antes de enviarlos. */
object MediaPolicy {
    const val IMAGE_MAX_BYTES = 5L * 1024 * 1024
    const val VIDEO_MAX_BYTES = 60L * 1024 * 1024
    const val VIDEO_MAX_MILLIS = 60_000L
    const val PLACE_MAX_LENGTH = 100
    private const val LATITUDE_LIMIT = 90.0
    private const val LONGITUDE_LIMIT = 180.0

    /** Exige JPEG, PNG o WebP de entre 1 byte y 5 MiB con dimensiones positivas; lanza MediaRejected si falla. */
    fun image(mime: String?, size: Long, width: Int, height: Int) {
        val supported = mime in setOf("image/jpeg", "image/png", "image/webp")
        checkMedia(supported && size in 1..IMAGE_MAX_BYTES, MediaIssue.IMAGE)
        checkMedia(validDimensions(width, height), MediaIssue.IMAGE)
    }

    /**
     * Exige MP4 de hasta 60 MiB y 60 segundos, con duración conocida y dimensiones positivas.
     *
     * @param durationMillis Duración real en milisegundos; null se rechaza.
     * @throws MediaRejected Si el formato, tamaño, duración o dimensiones no son válidos.
     */
    fun video(mime: String?, size: Long, durationMillis: Long?, width: Int, height: Int) {
        checkMedia(mime == "video/mp4" && size in 1..VIDEO_MAX_BYTES, MediaIssue.VIDEO)
        checkMedia(
            durationMillis != null && durationMillis in 1..VIDEO_MAX_MILLIS,
            MediaIssue.VIDEO,
        )
        checkMedia(validDimensions(width, height), MediaIssue.VIDEO)
    }

    /**
     * Valida coordenadas finitas y un nombre de entre 1 y 100 caracteres; devuelve el nombre sin espacios
     * exteriores.
     */
    fun location(latitude: Double?, longitude: Double?, place: String): MuggleLocation {
        checkMedia(validCoordinate(latitude, LATITUDE_LIMIT), MediaIssue.LOCATION)
        checkMedia(validCoordinate(longitude, LONGITUDE_LIMIT), MediaIssue.LOCATION)
        checkMedia(place.trim().length in 1..PLACE_MAX_LENGTH, MediaIssue.LOCATION)
        return MuggleLocation(requireNotNull(latitude), requireNotNull(longitude), place.trim())
    }

    /** Lanza un rechazo del tipo [issue] cuando la condición [valid] no se cumple. */
    private fun checkMedia(valid: Boolean, issue: MediaIssue) {
        if (!valid) throw MediaRejected(issue)
    }

    /** Comprueba que ambas dimensiones del medio sean estrictamente positivas. */
    private fun validDimensions(width: Int, height: Int): Boolean = width > 0 && height > 0

    /** Comprueba que una coordenada esté presente, sea finita y pertenezca al intervalo ±[limit]. */
    private fun validCoordinate(value: Double?, limit: Double): Boolean =
        value != null && value.isFinite() && value in -limit..limit
}

/** Metadatos comprobados de un vídeo: MIME, duración en milisegundos y dimensiones en píxeles. */
data class VideoMetadata(
    val mime: String,
    val durationMillis: Long,
    val width: Int,
    val height: Int,
)
