package com.codeforge.codeforge.data

/** One entry point for the catalogue, independent from the screen lifecycle. */
class CharacterRepository(private val api: AnuarioApi, private val cache: AnuCache? = null) {
    suspend fun detail(id: String): CharacterDetail {
        if (cache?.useOffline() == true) return cache.offline().characters.firstOrNull { it.id == id }
            ?: throw java.io.IOException("El personaje no está en la caché")
        return try {
        api.character(id).also { cache?.online() }
    } catch (error: java.io.IOException) {
        cache?.offline()?.characters?.firstOrNull { it.id == id } ?: throw error
        }
    }
    suspend fun page(page: Int, size: Int, query: String?, house: String?): CharacterPage {
        if (cache?.useOffline() == true) return cache.offline().page(page, size, query, house)
        return try {
        api.characters(page, size, query?.takeIf { it.isNotBlank() }, house).also {
            cache?.online()
            if (page == 1 && cache != null) {
                try { cache.refresh(api) }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) { cache.use.value = cache.use.value.copy(warning = error.message) }
            }
        }
    } catch (error: java.io.IOException) {
        cache?.offline()?.page(page, size, query, house) ?: throw error
        }
    }
}
