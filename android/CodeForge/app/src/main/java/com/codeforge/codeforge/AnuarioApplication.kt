package com.codeforge.codeforge

import android.app.Application
import com.codeforge.codeforge.data.cache.AnuCache
import com.codeforge.codeforge.data.cache.sha256
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.logging.AppFileLogger
import com.codeforge.codeforge.data.remote.AnuarioApi
import com.codeforge.codeforge.data.remote.createApi
import com.codeforge.codeforge.data.repository.CharacterRepository
import com.codeforge.codeforge.data.repository.MediaRepository
import com.codeforge.codeforge.data.session.SessionStorage
import kotlinx.coroutines.launch

/** Contenedor de dependencias del anuario, preferencias de apariencia y señales de actualización del catálogo. */
class AnuarioApplication : Application() {
    private val applicationScope =
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
    val catalogueVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** Incrementa la versión observable del catálogo e intenta renovar la caché tras una edición remota. */
    fun onServerMutation() {
        catalogueVersion.value += 1
        val snapshot = cache()
        val service = api()
        applicationScope.launch {
            clientResult { snapshot.refresh(service, true) }
                .getOrElse { error ->
                    AppFileLogger.warn("Cache", "Refresh after server mutation failed", error)
                    snapshot.use.value = snapshot.use.value.copy(warning = error.message)
                }
        }
    }

    val networkRecovered = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Inicializa la bitácora, restaura la apariencia elegida y registra la disponibilidad de red. */
    override fun onCreate() {
        super.onCreate()
        AppFileLogger.initialize(filesDir)
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
            getSharedPreferences("appearance", MODE_PRIVATE)
                .getInt("night_mode", androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES)
        )
        val connectivity = getSystemService(android.net.ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(
            object : android.net.ConnectivityManager.NetworkCallback() {
                /** Emite una señal de disponibilidad de red para que las pantallas puedan reintentar consultas. */
                override fun onAvailable(network: android.net.Network) {
                    AppFileLogger.info("Network", "Network became available")
                    networkRecovered.tryEmit(Unit)
                }
            }
        )
    }

    val session by lazy { SessionStorage(this) }
    private var cachedSnapshot: Pair<String, AnuCache>? = null

    /** Obtiene la caché vinculada a la URL vigente, recreándola cuando cambia el servidor. */
    @Synchronized
    fun cache(): AnuCache {
        val endpoint = session.baseUrl
        return cachedSnapshot?.takeIf { it.first == endpoint }?.second
            ?: AnuCache(
                    java.io.File(filesDir, "cache"),
                    sha256(endpoint.toByteArray(Charsets.UTF_8)),
                )
                .also { cachedSnapshot = endpoint to it }
    }

    /** Crea el repositorio de consulta con la API y la caché del servidor actual. */
    fun repository() = CharacterRepository(api(), cache())

    /** Crea el repositorio de escritura condicionado a la sesión editable y al modo conectado. */
    fun mediaRepository() =
        com.codeforge.codeforge.data.repository.MediaRepository(
            api(),
            { session.canEdit && !cache().use.value.offline },
        )

    private var cachedApi: Pair<String, com.codeforge.codeforge.data.remote.AnuarioApi>? = null

    /** Reutiliza el cliente de la URL vigente y limita el uso del token y su invalidación a ese servidor. */
    @Synchronized
    fun api(): com.codeforge.codeforge.data.remote.AnuarioApi {
        val endpoint = session.baseUrl
        return cachedApi?.takeIf { it.first == endpoint }?.second
            ?: createApi(
                    endpoint,
                    onUnauthorized = { if (session.baseUrl == endpoint) session.clearSession() },
                ) {
                    if (session.baseUrl == endpoint) session.token else null
                }
                .also { cachedApi = endpoint to it }
    }
}
