package com.codeforge.codeforge.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.remote.Credentials
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Estado observable del inicio de sesión: carga, finalización o error. */
data class LoginState(
    val loading: Boolean = false,
    val complete: Boolean = false,
    val error: Throwable? = null,
)

/** Gestiona la autenticación y evita guardar respuestas de un servidor que dejó de estar configurado. */
class LoginViewModel(app: Application) : AndroidViewModel(app) {
    private val application = app as AnuarioApplication
    private val mutableState = MutableStateFlow(LoginState())
    val state = mutableState.asStateFlow()

    /**
     * Valida las credenciales e inicia la autenticación sin duplicar solicitudes; guarda la sesión solo si
     * el servidor sigue vigente.
     */
    fun login(email: String, password: String) {
        if (state.value.loading) return
        if (!com.codeforge.codeforge.data.session.validCredentials(email, password)) {
            mutableState.value = LoginState(error = IllegalArgumentException("Invalid credentials"))
            return
        }
        mutableState.value = LoginState(loading = true)
        val endpoint = application.session.baseUrl
        val api = application.api()
        viewModelScope.launch {
            clientResult {
                    val response = api.login(Credentials(email.trim(), password))
                    if (endpoint != application.session.baseUrl) return@launch
                    application.session.saveSession(response)
                    mutableState.value = LoginState(complete = true)
                }
                .getOrElse { error -> mutableState.value = LoginState(error = error) }
        }
    }
}
