package com.codeforge.codeforge.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.remote.normalizeApiUrl
import com.codeforge.codeforge.ui.common.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Expone la configuración del servidor y el resultado observable de su comprobación de salud. */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val session = (app as AnuarioApplication).session
    val baseUrl
        get() = session.baseUrl

    val health = MutableStateFlow<String?>(null)

    /** Consulta la disponibilidad del servidor configurado y publica su estado o un mensaje de error legible. */
    fun checkHealth() {
        viewModelScope.launch {
            health.value = "…"

            clientResult {
                    val result =
                        (getApplication<Application>() as AnuarioApplication).api().health()
                    health.value = "${result.estado} · ${result.version.orEmpty()}"
                }
                .getOrElse { error -> health.value = error.userMessage(getApplication()) }
        }
    }

    /**
     * Normaliza y guarda la URL. Devuelve null si es inválida, true si cambia y false si ya estaba
     * configurada.
     */
    fun save(value: String): Boolean? = normalizeApiUrl(value)?.let { session.changeServer(it) }
}
