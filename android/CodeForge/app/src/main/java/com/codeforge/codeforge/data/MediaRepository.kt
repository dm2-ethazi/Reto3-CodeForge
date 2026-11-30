package com.codeforge.codeforge.data

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody

class MediaRepository(
    private val api: AnuarioApi,
    private val canWrite: () -> Boolean,
    private val inspectImage: (File) -> String = LocalMedia::imageMime,
    private val inspectVideo: (File) -> VideoMetadata = LocalMedia::videoMetadata,
) {
    suspend fun saveLocation(id: String, location: MuggleLocation): CharacterDetail {
        val checked =
            MediaPolicy.location(location.latitud, location.longitud, location.nombreLugar)
        if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
        require(api.health().estado == "ok")
        if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
        return api.saveLocation(id, checked)
    }

    suspend fun uploadImage(id: String, file: File, progress: (Int) -> Unit): CharacterDetail =
        withContext(Dispatchers.IO) {
            if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
            val mime = inspectImage(file)
            MediaPolicy.image(mime, file.length(), 1, 1)
            require(api.health().estado == "ok")
            if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
            val extension =
                when (mime) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    else -> "jpg"
                }
            api.uploadImage(
                id,
                MultipartBody.Part.createFormData(
                    "archivo",
                    "autorretrato.$extension",
                    StreamingFileBody(file, mime.toMediaType(), progress),
                ),
            )
        }

    suspend fun uploadVideo(id: String, file: File, progress: (Int) -> Unit): CharacterDetail =
        withContext(Dispatchers.IO) {
            if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
            val metadata = inspectVideo(file)
            MediaPolicy.video(
                metadata.mime,
                file.length(),
                metadata.durationMillis,
                metadata.width,
                metadata.height,
            )
            require(api.health().estado == "ok")
            if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
            api.uploadVideo(
                id,
                MultipartBody.Part.createFormData(
                    "archivo",
                    "presentacion.mp4",
                    StreamingFileBody(file, metadata.mime.toMediaType(), progress),
                ),
            )
        }
}
