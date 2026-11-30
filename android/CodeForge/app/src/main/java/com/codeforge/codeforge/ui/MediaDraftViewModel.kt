package com.codeforge.codeforge.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import java.io.File
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import android.net.Uri
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.LocalMedia
import com.codeforge.codeforge.data.MediaPolicy

data class DraftOperation(val busy: Boolean = false, val progress: Int = 0, val complete: Boolean = false, val error: Throwable? = null)

class MediaDraftViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    val selected = saved.getStateFlow<String?>("draft", null)
    val operation = MutableStateFlow(DraftOperation())
    private val directory = File(app.cacheDir, "captures").apply { mkdirs() }
    fun newFile(extension: String): File = File.createTempFile("capture-", ".$extension", directory)
    fun select(file: File) {
        require(file.canonicalPath.startsWith(directory.canonicalPath + File.separator) && file.isFile)
        clear()
        saved["draft"] = file.absolutePath
    }
    fun clear() {
        selected.value?.let { path ->
            File(path).takeIf { it.canonicalPath.startsWith(directory.canonicalPath + File.separator) }?.delete()
        }
        saved["draft"] = null
    }
    fun importImage(uri: Uri) {
        if (operation.value.busy) return
        viewModelScope.launch {
            operation.value = DraftOperation(busy = true)
            try {
                val file = withContext(Dispatchers.IO) {
                    val copied = LocalMedia.copyFromUri(getApplication(), uri, MediaPolicy.IMAGE_MAX_BYTES)
                    try { LocalMedia.imageMime(copied); copied } catch (error: Exception) { copied.delete(); throw error }
                }
                select(file)
                operation.value = DraftOperation()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { operation.value = DraftOperation(error = error) }
        }
    }
    fun uploadImage() {
        val file = selected.value?.let(::File) ?: return
        if (operation.value.busy) return
        viewModelScope.launch {
            operation.value = DraftOperation(busy = true)
            try {
                (getApplication<Application>() as AnuarioApplication).mediaRepository().uploadImage(characterId, file) {
                    operation.value = DraftOperation(busy = true, progress = it)
                }
                clear()
                operation.value = DraftOperation(complete = true)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { operation.value = DraftOperation(error = error) }
        }
    }
}
