package com.codeforge.codeforge

import com.codeforge.codeforge.data.MediaPolicy
import com.codeforge.codeforge.data.MediaRejected
import org.junit.Assert.assertThrows
import org.junit.Test

class MediaPolicyTest {
    @Test
    fun imageLimitsAndActualDimensionsAreRequired() {
        listOf("image/jpeg", "image/png", "image/webp").forEach {
            MediaPolicy.image(it, MediaPolicy.IMAGE_MAX_BYTES, 1, 1)
        }
        assertThrows(MediaRejected::class.java) { MediaPolicy.image("image/gif", 100, 1, 1) }
        assertThrows(MediaRejected::class.java) {
            MediaPolicy.image("image/png", MediaPolicy.IMAGE_MAX_BYTES + 1, 1, 1)
        }
        assertThrows(MediaRejected::class.java) { MediaPolicy.image("image/jpeg", 100, 0, 1) }
        assertThrows(MediaRejected::class.java) { MediaPolicy.image("image/jpeg", 0, 1, 1) }
    }

    @Test
    fun videosOf59And60SecondsAreAcceptedBut61IsRejected() {
        MediaPolicy.video("video/mp4", 100, 59_000, 640, 480)
        MediaPolicy.video("video/mp4", MediaPolicy.VIDEO_MAX_BYTES, 60_000, 640, 480)
        assertThrows(MediaRejected::class.java) {
            MediaPolicy.video("video/mp4", 100, 61_000, 640, 480)
        }
        assertThrows(MediaRejected::class.java) {
            MediaPolicy.video("video/mp4", 100, 60_001, 640, 480)
        }
    }

    @Test
    fun oversizedUnsupportedAndUnmeasurableVideosAreRejected() {
        assertThrows(MediaRejected::class.java) {
            MediaPolicy.video("video/mp4", MediaPolicy.VIDEO_MAX_BYTES + 1, 1, 1, 1)
        }
        assertThrows(MediaRejected::class.java) { MediaPolicy.video("video/webm", 100, 1, 1, 1) }
        assertThrows(MediaRejected::class.java) { MediaPolicy.video("video/mp4", 100, null, 1, 1) }
        assertThrows(MediaRejected::class.java) { MediaPolicy.video("video/mp4", 100, 0, 1, 1) }
        assertThrows(MediaRejected::class.java) { MediaPolicy.video("video/mp4", 100, 1, 0, 0) }
    }

    @Test
    fun coordinatesRejectOutOfRangeNonFiniteAndMissingValues() {
        MediaPolicy.location(-90.0, -180.0, " South ")
        MediaPolicy.location(90.0, 180.0, "North")
        listOf(-90.01, 90.01, Double.NaN, Double.POSITIVE_INFINITY).forEach { latitude ->
            assertThrows(MediaRejected::class.java) { MediaPolicy.location(latitude, 0.0, "Place") }
        }
        listOf(-180.01, 180.01, Double.NaN, Double.NEGATIVE_INFINITY).forEach { longitude ->
            assertThrows(MediaRejected::class.java) {
                MediaPolicy.location(0.0, longitude, "Place")
            }
        }
        assertThrows(MediaRejected::class.java) { MediaPolicy.location(null, 0.0, "Place") }
        assertThrows(MediaRejected::class.java) { MediaPolicy.location(0.0, 0.0, " ") }
        assertThrows(MediaRejected::class.java) { MediaPolicy.location(0.0, 0.0, "a".repeat(101)) }
    }
}
