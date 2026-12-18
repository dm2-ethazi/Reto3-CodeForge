package com.codeforge.codeforge.ui.media

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.media.LocalMedia
import com.codeforge.codeforge.data.media.MediaPolicy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Estado de importación o subida, con porcentaje de progreso, finalización, error y cancelación.
 *
 * @param progress Porcentaje de bytes transmitidos; el valor 100 todavía puede estar esperando respuesta.
 * @param uploading Distingue una subida con progreso real de una importación de duración desconocida.
 */
data class DraftOperation(
    val busy: Boolean = false,
    val progress: Int = 0,
    val complete: Boolean = false,
    val error: Throwable? = null,
    val cancelled: Boolean = false,
    val uploading: Boolean = false,
)

/** Conserva el borrador multimedia del personaje entre recreaciones y coordina importación, subida y limpieza. */
class MediaDraftViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    val selected = saved.getStateFlow<String?>("draft", null)
    val operation = MutableStateFlow(DraftOperation())
    private var operationJob: kotlinx.coroutines.Job? = null

    /**
     * Cancela la tarea de importación o subida y publica el estado cancelado sin borrar el borrador
     * seleccionado.
     */
    fun cancelOperation() {
        operationJob?.cancel()
        operation.value = DraftOperation(cancelled = true)
    }

    private val directory = File(app.cacheDir, "captures").apply { mkdirs() }

    /** Crea un archivo temporal de captura con la extensión solicitada dentro de la caché privada. */
    fun newFile(extension: String): File = File.createTempFile("capture-", ".$extension", directory)

    /**
     * Selecciona un archivo existente del directorio de capturas y elimina el borrador previamente
     * seleccionado.
     */
    fun select(file: File) {
        require(
            file.canonicalPath.startsWith(directory.canonicalPath + File.separator) && file.isFile
        )
        clear()
        saved["draft"] = file.absolutePath
    }

    /**
     * Elimina el borrador seleccionado solo si pertenece al directorio privado de capturas y limpia su ruta
     * guardada.
     */
    fun clear() {
        selected.value?.let { path ->
            File(path)
                .takeIf { it.canonicalPath.startsWith(directory.canonicalPath + File.separator) }
                ?.delete()
        }
        saved["draft"] = null
    }

    /**
     * Copia y valida una URI de la galería en IO antes de seleccionarla; elimina la copia si la validación
     * falla.
     */
    fun importMedia(uri: Uri, video: Boolean) {
        if (operation.value.busy) return
        operationJob =
            viewModelScope.launch {
                operation.value = DraftOperation(busy = true)

                clientResult {
                        val file =
                            withContext(Dispatchers.IO) {
                                val copied =
                                    LocalMedia.copyFromUri(
                                        getApplication(),
                                        uri,
                                        if (video) MediaPolicy.VIDEO_MAX_BYTES
                                        else MediaPolicy.IMAGE_MAX_BYTES,
                                        extension = if (video) "mp4" else "bin",
                                    )
                                clientResult {
                                        if (video) LocalMedia.videoMetadata(copied)
                                        else LocalMedia.imageMime(copied)
                                        copied
                                    }
                                    .getOrElse { error ->
                                        copied.delete()
                                        throw error
                                    }
                            }
                        select(file)
                        operation.value = DraftOperation()
                    }
                    .getOrElse { error -> operation.value = DraftOperation(error = error) }
            }
    }

    /** Inicia la subida del borrador seleccionado como autorretrato. */
    fun uploadImage() {
        upload(false)
    }

    /** Inicia la subida del borrador seleccionado como vídeo de presentación. */
    fun uploadVideo() {
        upload(true)
    }

    /**
     * Sube el borrador si no hay otra operación activa y publica el progreso; al completarse actualiza el
     * catálogo y lo elimina.
     */
    private fun upload(video: Boolean) {
        val file = selected.value?.let(::File) ?: return
        if (operation.value.busy) return
        operationJob =
            viewModelScope.launch {
                operation.value = DraftOperation(busy = true, uploading = true)

                clientResult {
                        val repository =
                            (getApplication<Application>() as AnuarioApplication).mediaRepository()
                        val progress: (Int) -> Unit = {
                            operation.value = DraftOperation(busy = true, progress = it, uploading = true)
                        }
                        if (video) repository.uploadVideo(characterId, file, progress)
                        else repository.uploadImage(characterId, file, progress)
                        (getApplication<Application>() as AnuarioApplication).onServerMutation()
                        clear()
                        operation.value = DraftOperation(complete = true)
                    }
                    .getOrElse { error -> operation.value = DraftOperation(error = error) }
            }
    }

    /** Cancela cualquier operación y elimina el borrador al liberarse definitivamente el modelo. */
    override fun onCleared() {
        operationJob?.cancel()
        clear()
        super.onCleared()
    }
}
