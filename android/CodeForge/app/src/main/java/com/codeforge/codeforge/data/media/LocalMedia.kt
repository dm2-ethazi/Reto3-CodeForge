package com.codeforge.codeforge.data.media

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.codeforge.codeforge.data.common.clientResult
import java.io.File
import java.io.IOException

/** Inspección de medios locales e importación acotada de contenido seleccionado por el usuario. */
object LocalMedia {
    /**
     * Extrae duración en milisegundos, MIME y dimensiones, valida los límites y libera el lector
     * multimedia.
     *
     * @throws MediaRejected Si el archivo no es un vídeo MP4 válido dentro de los límites permitidos.
     */
    fun videoMetadata(file: File): VideoMetadata {
        if (!file.isFile || file.length() !in 1..MediaPolicy.VIDEO_MAX_BYTES)
            throw MediaRejected(MediaIssue.VIDEO)
        val retriever = android.media.MediaMetadataRetriever()
        try {
            clientResult {
                    retriever.setDataSource(file.absolutePath)
                    val duration =
                        retriever
                            .extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
                            )
                            ?.toLongOrNull()
                    val width =
                        retriever
                            .extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                            )
                            ?.toIntOrNull() ?: 0
                    val height =
                        retriever
                            .extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                            )
                            ?.toIntOrNull() ?: 0
                    val mime =
                        retriever.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE
                        )
                    MediaPolicy.video(mime, file.length(), duration, width, height)
                    return VideoMetadata(
                        requireNotNull(mime),
                        requireNotNull(duration),
                        width,
                        height,
                    )
                }
                .getOrElse { error -> throw MediaRejected(MediaIssue.VIDEO, error) }
        } finally {
            retriever.release()
        }
    }

    /** Lee solo los metadatos de imagen y devuelve su MIME tras validar formato, tamaño y dimensiones. */
    fun imageMime(file: File): String {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        MediaPolicy.image(options.outMimeType, file.length(), options.outWidth, options.outHeight)
        return requireNotNull(options.outMimeType)
    }

    /**
     * Copia una URI content a un archivo temporal privado y elimina copias incompletas si falla.
     *
     * @param context Contexto cuyo ContentResolver abre la URI.
     * @param uri Contenido seleccionado por el usuario; solo se admite el esquema content.
     * @param maxBytes Límite de bytes que puede tener la copia.
     * @return Archivo de borrador creado dentro del directorio captures de la caché.
     */
    fun copyFromUri(
        context: Context,
        uri: Uri,
        maxBytes: Long,
        extension: String = "bin",
    ): File {
        require(uri.scheme == "content") { "Only content URIs are accepted" }
        require(extension.matches(Regex("[a-zA-Z0-9]{1,8}"))) { "Invalid media extension" }
        val directory = File(context.cacheDir, "captures").apply { mkdirs() }
        val output = File.createTempFile("picked-", ".$extension", directory)
        return clientResult {
                val input =
                    context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unreadable content")
                input.use { source ->
                    output.outputStream().use { target -> copyBounded(source, target, maxBytes) }
                }
                output
            }
            .getOrElse { error ->
                output.delete()
                throw error
            }
    }
}

/** Copia por bloques sin cerrar los flujos y rechaza contenido vacío o superior a [maxBytes]. */
private fun copyBounded(source: java.io.InputStream, target: java.io.OutputStream, maxBytes: Long) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    var count = source.read(buffer)
    while (count >= 0) {
        total += count
        if (total > maxBytes)
            throw MediaRejected(
                if (maxBytes == MediaPolicy.IMAGE_MAX_BYTES) MediaIssue.IMAGE else MediaIssue.VIDEO
            )
        target.write(buffer, 0, count)
        count = source.read(buffer)
    }
    if (total == 0L) throw IOException("Empty content")
}
