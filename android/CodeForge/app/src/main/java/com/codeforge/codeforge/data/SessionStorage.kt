@file:Suppress("DEPRECATION")

package com.codeforge.codeforge.data

import android.content.Context
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SessionStorage(context: Context) {
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val encrypted =
        EncryptedSharedPreferences.create(
            context,
            "session",
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

    init {
        if (settings.getString("base_url", null) == LEGACY_DEFAULT_URL) {
            clearSession()
            settings.edit(commit = true) { putString("base_url", DEFAULT_URL) }
        }
    }

    val baseUrl: String
        get() = settings.getString("base_url", DEFAULT_URL) ?: DEFAULT_URL

    val token: String?
        get() =
            if (encrypted.getLong("expires_at", 0) > System.currentTimeMillis())
                encrypted.getString("token", null)
            else null

    val hasSession: Boolean
        get() = !token.isNullOrBlank()

    val email: String
        get() = encrypted.getString("email", "") ?: ""

    val role: AccountRole
        get() = AccountRole.fromApi(encrypted.getString("role", null))

    val canEdit: Boolean
        get() = hasSession && role.canEdit

    fun saveSession(response: LoginResponse) {
        require(response.accessToken.isNotBlank() && response.expiresIn > 0)
        encrypted.edit(commit = true) {
            putString("token", response.accessToken)
            putString("email", response.correo)
            putString("role", response.rol)
            putLong(
                "expires_at",
                System.currentTimeMillis() + response.expiresIn * MILLIS_PER_SECOND,
            )
        }
    }

    fun changeServer(url: String): Boolean {
        val normalized = requireNotNull(normalizeApiUrl(url))
        if (normalized == baseUrl) return false
        clearSession()
        settings.edit(commit = true) { putString("base_url", normalized) }
        return true
    }

    fun clearSession() {
        encrypted.edit(commit = true) { clear() }
    }

    companion object {
        const val DEFAULT_URL = "https://anuario-api.tailcfa8c2.ts.net/api/v1/"
        private const val LEGACY_DEFAULT_URL = "http://10.0.2.2:8000/api/v1/"
    }
}

private const val MILLIS_PER_SECOND = 1_000L
