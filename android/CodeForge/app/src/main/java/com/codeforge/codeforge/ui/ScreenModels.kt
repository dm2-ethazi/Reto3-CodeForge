package com.codeforge.codeforge.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.CharacterPagingSource
import com.codeforge.codeforge.data.Credentials
import com.codeforge.codeforge.data.clientResult
import com.codeforge.codeforge.data.normalizeApiUrl
import com.codeforge.codeforge.data.validCredentials
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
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
        if (!com.codeforge.codeforge.data.validCredentials(email, password)) {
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

/** Mantiene búsqueda y casa en el estado guardado y expone un catálogo paginado con búsqueda diferida. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class YearbookViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {
    private val application = app as AnuarioApplication
    var observedCatalogueVersion = application.catalogueVersion.value
    val baseUrl = application.session.baseUrl
    private val api = application.api()
    val query = saved.getStateFlow("query", "")
    val house = saved.getStateFlow<String?>("house", null)
    val characters =
        combine(query.debounce(SEARCH_DEBOUNCE_MILLIS), house) { query, house ->
                query.trim() to house
            }
            .distinctUntilChanged()
            .flatMapLatest { (query, house) ->
                Pager(
                        PagingConfig(
                            pageSize = CharacterPagingSource.PAGE_SIZE,
                            initialLoadSize = CharacterPagingSource.PAGE_SIZE,
                            prefetchDistance = 4,
                            enablePlaceholders = false,
                        )
                    ) {
                        CharacterPagingSource(application.repository(), query, house)
                    }
                    .flow
            }
            .cachedIn(viewModelScope)

    /** Guarda el texto de búsqueda para actualizar el catálogo tras el intervalo de debounce. */
    fun search(value: String) {
        saved["query"] = value
    }

    /** Guarda la casa seleccionada; null elimina el filtro de casa. */
    fun filter(value: String?) {
        saved["house"] = value
    }
}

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

private const val SEARCH_DEBOUNCE_MILLIS = 300L
