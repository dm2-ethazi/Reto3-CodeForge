package com.codeforge.codeforge.data.media

import java.io.File
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink

/** Cuerpo HTTP de un solo uso que transmite un archivo por bloques e informa del avance en porcentaje. */
class StreamingFileBody(
    private val file: File,
    private val mime: MediaType,
    private val progress: (Int) -> Unit = {},
) : RequestBody() {
    /** Devuelve el tipo MIME declarado para el archivo. */
    override fun contentType() = mime

    /** Devuelve el tamaño actual del archivo en bytes para la petición HTTP. */
    override fun contentLength() = file.length()

    /** Marca el cuerpo como no reproducible para evitar reenvíos automáticos de una subida. */
    override fun isOneShot() = true

    /** Transmite el archivo a [sink] sin cargarlo completo en memoria y notifica el porcentaje escrito. */
    override fun writeTo(sink: BufferedSink) {
        val length = file.length().coerceAtLeast(1)
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            var count = input.read(buffer)
            while (count >= 0) {
                sink.write(buffer, 0, count)
                total += count
                progress((total * PERCENT_MAX / length).toInt().coerceIn(0, PERCENT_MAX))
                count = input.read(buffer)
            }
        }
    }
}

private const val PERCENT_MAX = 100
