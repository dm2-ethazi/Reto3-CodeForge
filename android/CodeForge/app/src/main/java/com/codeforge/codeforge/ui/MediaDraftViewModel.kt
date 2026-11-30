package com.codeforge.codeforge.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.LocalMedia
import com.codeforge.codeforge.data.MediaPolicy
import com.codeforge.codeforge.data.clientResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DraftOperation(
    val busy: Boolean = false,
    val progress: Int = 0,
    val complete: Boolean = false,
    val error: Throwable? = null,
    val cancelled: Boolean = false,
)

class MediaDraftViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    val selected = saved.getStateFlow<String?>("draft", null)
    val operation = MutableStateFlow(DraftOperation())
    private var operationJob: kotlinx.coroutines.Job? = null

    fun cancelOperation() {
        operationJob?.cancel()
        operation.value = DraftOperation(cancelled = true)
    }

    private val directory = File(app.cacheDir, "captures").apply { mkdirs() }

    fun newFile(extension: String): File = File.createTempFile("capture-", ".$extension", directory)

    fun select(file: File) {
        require(
            file.canonicalPath.startsWith(directory.canonicalPath + File.separator) && file.isFile
        )
        clear()
        saved["draft"] = file.absolutePath
    }

    fun clear() {
        selected.value?.let { path ->
            File(path)
                .takeIf { it.canonicalPath.startsWith(directory.canonicalPath + File.separator) }
                ?.delete()
        }
        saved["draft"] = null
    }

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

    fun uploadImage() {
        upload(false)
    }

    fun uploadVideo() {
        upload(true)
    }

    private fun upload(video: Boolean) {
        val file = selected.value?.let(::File) ?: return
        if (operation.value.busy) return
        operationJob =
            viewModelScope.launch {
                operation.value = DraftOperation(busy = true)

                clientResult {
                        val repository =
                            (getApplication<Application>() as AnuarioApplication).mediaRepository()
                        val progress: (Int) -> Unit = {
                            operation.value = DraftOperation(busy = true, progress = it)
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

    override fun onCleared() {
        operationJob?.cancel()
        clear()
        super.onCleared()
    }
}
