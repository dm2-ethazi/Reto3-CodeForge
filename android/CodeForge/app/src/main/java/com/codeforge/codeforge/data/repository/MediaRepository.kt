package com.codeforge.codeforge.data.repository

import com.codeforge.codeforge.data.media.LocalMedia
import com.codeforge.codeforge.data.media.MediaIssue
import com.codeforge.codeforge.data.media.MediaPolicy
import com.codeforge.codeforge.data.media.MediaRejected
import com.codeforge.codeforge.data.media.StreamingFileBody
import com.codeforge.codeforge.data.media.VideoMetadata
import com.codeforge.codeforge.data.model.CharacterDetail
import com.codeforge.codeforge.data.model.MuggleLocation
import com.codeforge.codeforge.data.remote.AnuarioApi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody

/**
 * Valida y envía ediciones multimedia y geográficas al servidor disponible.
 *
 * @param api Servicio configurado para la operación.
 * @param canWrite Comprobación vigente del permiso de edición y del modo conectado.
 * @param inspectImage Inspector que devuelve el MIME real de una imagen válida.
 * @param inspectVideo Inspector que devuelve los metadatos reales de un vídeo válido.
 */
class MediaRepository(
    private val api: AnuarioApi,
    private val canWrite: () -> Boolean,
    private val inspectImage: (File) -> String = LocalMedia::imageMime,
    private val inspectVideo: (File) -> VideoMetadata = LocalMedia::videoMetadata,
) {
    /** Valida y guarda la ubicación de [id], comprobando disponibilidad y permiso antes de escribir. */
    suspend fun saveLocation(id: String, location: MuggleLocation): CharacterDetail {
        val checked =
            MediaPolicy.location(location.latitud, location.longitud, location.nombreLugar)
        if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
        require(api.health().estado == "ok")
        if (!canWrite()) throw MediaRejected(MediaIssue.PERMISSION)
        return api.saveLocation(id, checked)
    }

    /**
     * Envía el autorretrato validado en el campo multipart archivo usando streaming en IO.
     *
     * @param id Personaje que recibirá la imagen.
     * @param file Borrador local que debe seguir disponible durante la subida.
     * @param progress Callback de porcentaje de bytes escritos, ejecutado desde el hilo de subida.
     * @return Ficha devuelta por el servidor tras guardar la imagen.
     */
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

    /**
     * Envía un vídeo MP4 validado en el campo multipart archivo usando streaming en IO.
     *
     * @param id Personaje que recibirá el vídeo.
     * @param file Borrador local que debe seguir disponible durante la subida.
     * @param progress Callback de porcentaje de bytes escritos, ejecutado desde el hilo de subida.
     * @return Ficha devuelta por el servidor tras guardar el vídeo.
     */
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
