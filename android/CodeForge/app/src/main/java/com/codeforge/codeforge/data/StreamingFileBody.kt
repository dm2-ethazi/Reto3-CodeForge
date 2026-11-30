package com.codeforge.codeforge.data

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.File

class StreamingFileBody(
    private val file: File,
    private val mime: MediaType,
    private val progress: (Int) -> Unit = {},
) : RequestBody() {
    override fun contentType() = mime
    override fun contentLength() = file.length()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) {
        val length = file.length().coerceAtLeast(1)
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var total = 0L
            var count = input.read(buffer)
            while (count >= 0) {
                sink.write(buffer, 0, count)
                total += count
                progress((total * 100 / length).toInt().coerceIn(0, 100))
                count = input.read(buffer)
            }
        }
    }
}
