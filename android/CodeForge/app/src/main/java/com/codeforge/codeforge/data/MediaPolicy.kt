package com.codeforge.codeforge.data

enum class MediaIssue { IMAGE, VIDEO, PERMISSION, LOCATION }
class MediaRejected(val issue: MediaIssue) : IllegalArgumentException(issue.name)

object MediaPolicy {
    const val IMAGE_MAX_BYTES = 5L * 1024 * 1024
    const val VIDEO_MAX_BYTES = 60L * 1024 * 1024
    const val VIDEO_MAX_MILLIS = 60_000L
    fun image(mime: String?, size: Long, width: Int, height: Int) {
        if (mime !in setOf("image/jpeg", "image/png", "image/webp") || size !in 1..IMAGE_MAX_BYTES || width <= 0 || height <= 0)
            throw MediaRejected(MediaIssue.IMAGE)
    }
    fun video(mime: String?, size: Long, durationMillis: Long?, width: Int, height: Int) {
        if (mime != "video/mp4" || size !in 1..VIDEO_MAX_BYTES || durationMillis == null ||
            durationMillis !in 1..VIDEO_MAX_MILLIS || width <= 0 || height <= 0) throw MediaRejected(MediaIssue.VIDEO)
    }
    fun location(latitude: Double?, longitude: Double?, place: String): MuggleLocation {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite() ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0 || place.trim().length !in 1..100)
            throw MediaRejected(MediaIssue.LOCATION)
        return MuggleLocation(latitude, longitude, place.trim())
    }
}

data class VideoMetadata(val mime: String, val durationMillis: Long, val width: Int, val height: Int)
