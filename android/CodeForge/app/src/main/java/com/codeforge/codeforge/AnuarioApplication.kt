package com.codeforge.codeforge

import android.app.Application
import com.codeforge.codeforge.data.AnuCache
import com.codeforge.codeforge.data.AnuarioApi
import com.codeforge.codeforge.data.CharacterRepository
import com.codeforge.codeforge.data.MediaRepository
import com.codeforge.codeforge.data.SessionStorage
import com.codeforge.codeforge.data.clientResult
import com.codeforge.codeforge.data.createApi
import com.codeforge.codeforge.data.sha256
import kotlinx.coroutines.launch

class AnuarioApplication : Application() {
    private val applicationScope =
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
    val catalogueVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)

    fun onServerMutation() {
        catalogueVersion.value += 1
        val snapshot = cache()
        val service = api()
        applicationScope.launch {
            clientResult { snapshot.refresh(service, true) }
                .getOrElse { error ->
                    snapshot.use.value = snapshot.use.value.copy(warning = error.message)
                }
        }
    }

    val networkRecovered = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun onCreate() {
        super.onCreate()
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
            getSharedPreferences("appearance", MODE_PRIVATE)
                .getInt("night_mode", androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES)
        )
        val connectivity = getSystemService(android.net.ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(
            object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    networkRecovered.tryEmit(Unit)
                }
            }
        )
    }

    val session by lazy { SessionStorage(this) }
    private var cachedSnapshot: Pair<String, AnuCache>? = null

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

    fun repository() = CharacterRepository(api(), cache())

    fun mediaRepository() =
        com.codeforge.codeforge.data.MediaRepository(
            api(),
            { session.canEdit && !cache().use.value.offline },
        )

    private var cachedApi: Pair<String, com.codeforge.codeforge.data.AnuarioApi>? = null

    @Synchronized
    fun api(): com.codeforge.codeforge.data.AnuarioApi {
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
