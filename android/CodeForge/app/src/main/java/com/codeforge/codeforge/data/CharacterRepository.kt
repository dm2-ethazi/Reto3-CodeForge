package com.codeforge.codeforge.data

import java.io.IOException
import java.net.HttpURLConnection
import retrofit2.HttpException

/** One entry point for the catalogue, independent from the screen lifecycle. */
class CharacterRepository(private val api: AnuarioApi, private val cache: AnuCache? = null) {
    suspend fun detail(id: String): CharacterDetail {
        if (cache?.useOffline() == true) return cachedCharacter(cache.offline(), id)
        return clientResult { api.character(id).validated(id).also { cache?.online() } }
            .getOrElse { error -> cachedCharacter(fallback(error), id) }
    }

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

    private fun cachedCharacter(snapshot: AnuSnapshot, id: String): CharacterDetail =
        snapshot.characters.firstOrNull { it.id == id }
            ?: throw IOException("El personaje no está en la caché")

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

private fun CharacterDetail.validated(requestedId: String): CharacterDetail = apply {
    require(id == requestedId && !nombre.isNullOrBlank()) { "Incomplete character response" }
}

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
