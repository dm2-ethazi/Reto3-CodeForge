package com.codeforge.codeforge.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import java.io.File

class MediaRepository(
    private val api: AnuarioApi,
    private val canWrite: () -> Boolean,
    private val inspectImage: (File) -> String = LocalMedia::imageMime,
) {
    suspend fun uploadImage(id: String, file: File, progress: (Int) -> Unit): CharacterDetail = withContext(Dispatchers.IO) {
        if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
        val mime = inspectImage(file)
        require(api.health().estado == "ok")
        if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
        val extension = when (mime) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        api.uploadImage(id, MultipartBody.Part.createFormData("archivo", "autorretrato.$extension",
            StreamingFileBody(file, mime.toMediaType(), progress)))
    }
}
