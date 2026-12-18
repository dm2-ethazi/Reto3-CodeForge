package com.codeforge.codeforge.data.repository

import com.codeforge.codeforge.data.cache.AnuCache
import com.codeforge.codeforge.data.cache.AnuSnapshot
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.model.CharacterDetail
import com.codeforge.codeforge.data.remote.AnuarioApi
import com.codeforge.codeforge.data.remote.CharacterPage
import java.io.IOException
import java.net.HttpURLConnection
import retrofit2.HttpException

/** One entry point for the catalogue, independent from the screen lifecycle. */
class CharacterRepository(private val api: AnuarioApi, private val cache: AnuCache? = null) {
    /**
     * Obtiene y valida una ficha, usando la instantánea local si está sin conexión o la red falla de forma
     * recuperable.
     */
    suspend fun detail(id: String): CharacterDetail {
        if (cache?.useOffline() == true) return cachedCharacter(cache.offline(), id)
        return clientResult { api.character(id).validated(id).also { cache?.online() } }
            .getOrElse { error -> cachedCharacter(fallback(error), id) }
    }

    /**
     * Obtiene y valida una página; intenta actualizar la instantánea en la primera página y admite consulta
     * local.
     */
    suspend fun page(page: Int, size: Int, query: String?, house: String?): CharacterPage {
        if (cache?.useOffline() == true) return cache.offline().page(page, size, query, house)
        return clientResult {
                api.characters(page, size, query?.takeIf { it.isNotBlank() }, house)
                    .validated()
                    .also {
                        cache?.online()
                        if (page == 1 && cache != null) {
                            clientResult { cache.refresh(api) }
                                .onFailure { error ->
                                    cache.use.value = cache.use.value.copy(warning = error.message)
                                }
                        }
                    }
            }
            .getOrElse { error -> fallback(error).page(page, size, query, house) }
    }

    /** Busca [id] en la instantánea o lanza IOException si el personaje no está disponible localmente. */
    private fun cachedCharacter(snapshot: AnuSnapshot, id: String): CharacterDetail =
        snapshot.characters.firstOrNull { it.id == id }
            ?: throw IOException("El personaje no está en la caché")

    /**
     * Carga la caché solo ante errores de IO o HTTP transitorios; propaga los demás errores y conserva su
     * causa.
     */
    private suspend fun fallback(error: Throwable): AnuSnapshot {
        val retryable =
            error is IOException ||
                (error is HttpException && error.code() in TRANSIENT_SERVER_ERRORS)
        val local = cache
        if (!retryable || local == null) throw error
        return try {
            local.offline()
        } catch (cacheError: IOException) {
            error.addSuppressed(cacheError)
            throw error
        }
    }
}

/** Exige que la ficha tenga nombre e identificador coincidente con [requestedId] antes de presentarla. */
private fun CharacterDetail.validated(requestedId: String): CharacterDetail = apply {
    require(id == requestedId && !nombre.isNullOrBlank()) { "Incomplete character response" }
}

/** Comprueba los metadatos de paginación y que cada resumen tenga identificador y nombre. */
private fun CharacterPage.validated(): CharacterPage = apply {
    require(total >= 0 && pagina >= 1 && paginas >= 0) { "Invalid pagination response" }
    requireNotNull(elementos) { "Missing character list" }
        .forEach { entry ->
            val character = requireNotNull(entry) { "Null character entry" }
            require(!character.id.isNullOrBlank() && !character.nombre.isNullOrBlank()) {
                "Incomplete character summary"
            }
        }
}

private val TRANSIENT_SERVER_ERRORS =
    setOf(
        HttpURLConnection.HTTP_BAD_GATEWAY,
        HttpURLConnection.HTTP_UNAVAILABLE,
        HttpURLConnection.HTTP_GATEWAY_TIMEOUT,
    )
