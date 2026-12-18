package com.codeforge.codeforge.data.repository

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.remote.AnuarioApi
import com.codeforge.codeforge.data.remote.CharacterSummary

/** Fuente de Paging que mantiene el tamaño de página y descarta personajes repetidos entre páginas. */
class CharacterPagingSource(
    private val repository: CharacterRepository,
    private val query: String?,
    private val house: String?,
) : PagingSource<Int, CharacterSummary>() {
    /** Crea la fuente paginada a partir de una API, sin configurar una caché local. */
    constructor(
        api: AnuarioApi,
        query: String?,
        house: String?,
    ) : this(CharacterRepository(api), query, house)

    private val seen = mutableSetOf<String>()

    /** Carga la página solicitada o la primera, deduplica por id y expone el error para permitir reintentos. */
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, CharacterSummary> {
        val page = params.key ?: 1
        return clientResult<LoadResult<Int, CharacterSummary>> {
                // A fixed size keeps page offsets stable, including refreshes and retries.
                val response = repository.page(page, PAGE_SIZE, query, house)
                val unique =
                    synchronized(seen) {
                        if (params is LoadParams.Refresh) seen.clear()
                        response.elementos.filter { seen.add(it.id) }
                    }
                LoadResult.Page(
                    data = unique,
                    prevKey = if (page == 1) null else page - 1,
                    nextKey =
                        if (page >= response.paginas || response.elementos.isEmpty()) null
                        else page + 1,
                )
            }
            .getOrElse { error -> LoadResult.Error(error) }
    }

    /** Calcula la página más cercana al ancla visible para conservar la posición al refrescar. */
    override fun getRefreshKey(state: PagingState<Int, CharacterSummary>): Int? =
        state.anchorPosition?.let { anchor ->
            state.closestPageToPosition(anchor)?.let { page ->
                page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
            }
        }

    /** Configuración del tamaño fijo usado en las peticiones del catálogo. */
    companion object {
        const val PAGE_SIZE = 20
    }
}
