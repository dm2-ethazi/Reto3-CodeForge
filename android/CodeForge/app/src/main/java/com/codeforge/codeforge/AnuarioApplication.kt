package com.codeforge.codeforge

import android.app.Application
import com.codeforge.codeforge.data.SessionStorage
import com.codeforge.codeforge.data.createApi

class AnuarioApplication : Application() {
    val session by lazy { SessionStorage(this) }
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
