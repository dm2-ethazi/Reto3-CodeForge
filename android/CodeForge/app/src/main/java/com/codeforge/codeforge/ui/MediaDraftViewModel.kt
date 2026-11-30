package com.codeforge.codeforge.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import java.io.File

class MediaDraftViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    val selected = saved.getStateFlow<String?>("draft", null)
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
}
