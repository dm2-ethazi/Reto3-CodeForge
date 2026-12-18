package com.codeforge.codeforge.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.model.CharacterDetail

/**
 * Carga la ficha cuyo identificador está en el estado guardado y conserva los datos durante los
 * refrescos.
 */
class DetailViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    private val application = app as AnuarioApplication
    private val request =
        com.codeforge.codeforge.data.common.RequestController<CharacterDetail>(viewModelScope)
    val state = request.state

    init {
        refresh()
    }

    /** Solicita la ficha actualizada mediante el controlador que evita cargas simultáneas. */
    fun refresh() {
        request.load { application.repository().detail(characterId) }
    }
}
