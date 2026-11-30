package com.codeforge.codeforge.data

enum class MediaIssue {
    IMAGE,
    VIDEO,
    PERMISSION,
    LOCATION,
}

class MediaRejected(val issue: MediaIssue, cause: Throwable? = null) :
    IllegalArgumentException(issue.name, cause)

object MediaPolicy {
    const val IMAGE_MAX_BYTES = 5L * 1024 * 1024
    const val VIDEO_MAX_BYTES = 60L * 1024 * 1024
    const val VIDEO_MAX_MILLIS = 60_000L
    const val PLACE_MAX_LENGTH = 100
    private const val LATITUDE_LIMIT = 90.0
    private const val LONGITUDE_LIMIT = 180.0

    fun image(mime: String?, size: Long, width: Int, height: Int) {
        val supported = mime in setOf("image/jpeg", "image/png", "image/webp")
        checkMedia(supported && size in 1..IMAGE_MAX_BYTES, MediaIssue.IMAGE)
        checkMedia(validDimensions(width, height), MediaIssue.IMAGE)
    }

    fun video(mime: String?, size: Long, durationMillis: Long?, width: Int, height: Int) {
        checkMedia(mime == "video/mp4" && size in 1..VIDEO_MAX_BYTES, MediaIssue.VIDEO)
        checkMedia(
            durationMillis != null && durationMillis in 1..VIDEO_MAX_MILLIS,
            MediaIssue.VIDEO,
        )
        checkMedia(validDimensions(width, height), MediaIssue.VIDEO)
    }

    fun location(latitude: Double?, longitude: Double?, place: String): MuggleLocation {
        checkMedia(validCoordinate(latitude, LATITUDE_LIMIT), MediaIssue.LOCATION)
        checkMedia(validCoordinate(longitude, LONGITUDE_LIMIT), MediaIssue.LOCATION)
        checkMedia(place.trim().length in 1..PLACE_MAX_LENGTH, MediaIssue.LOCATION)
        return MuggleLocation(requireNotNull(latitude), requireNotNull(longitude), place.trim())
    }

    private fun checkMedia(valid: Boolean, issue: MediaIssue) {
        if (!valid) throw MediaRejected(issue)
    }

    private fun validDimensions(width: Int, height: Int): Boolean = width > 0 && height > 0

    private fun validCoordinate(value: Double?, limit: Double): Boolean =
        value != null && value.isFinite() && value in -limit..limit
}

data class VideoMetadata(
    val mime: String,
    val durationMillis: Long,
    val width: Int,
    val height: Int,
)
