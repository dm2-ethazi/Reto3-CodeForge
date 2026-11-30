package com.codeforge.codeforge

import android.app.Application
import com.codeforge.codeforge.data.SessionStorage
import com.codeforge.codeforge.data.createApi
import com.codeforge.codeforge.data.AnuCache
import com.codeforge.codeforge.data.CharacterRepository
import com.codeforge.codeforge.data.sha256

class AnuarioApplication : Application() {
    val networkRecovered = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override fun onCreate() {
        super.onCreate()
        val connectivity = getSystemService(android.net.ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { networkRecovered.tryEmit(Unit) }
        })
    }
    val session by lazy { SessionStorage(this) }
    private var cachedSnapshot: Pair<String, AnuCache>? = null
    @Synchronized fun cache(): AnuCache {
        val endpoint = session.baseUrl
        return cachedSnapshot?.takeIf { it.first == endpoint }?.second ?: AnuCache(
            java.io.File(filesDir, "cache"), sha256(endpoint.toByteArray(Charsets.UTF_8))
        ).also { cachedSnapshot = endpoint to it }
    }
    fun repository() = CharacterRepository(api(), cache())
    fun mediaRepository() = com.codeforge.codeforge.data.MediaRepository(api(), {
        session.canEdit && !cache().use.value.offline
    })
    private var cachedApi: Pair<String, com.codeforge.codeforge.data.AnuarioApi>? = null
    @Synchronized fun api(): com.codeforge.codeforge.data.AnuarioApi {
        val endpoint = session.baseUrl
        return cachedApi?.takeIf { it.first == endpoint }?.second ?: createApi(endpoint, onUnauthorized = {
            if (session.baseUrl == endpoint) session.clearSession()
        }) {
            if (session.baseUrl == endpoint) session.token else null
        }.also { cachedApi = endpoint to it }
    }
}
