package com.codeforge.codeforge.data

import androidx.paging.PagingSource
import androidx.paging.PagingState

class CharacterPagingSource(
    private val repository: CharacterRepository,
    private val query: String?,
    private val house: String?,
) : PagingSource<Int, CharacterSummary>() {
    constructor(
        api: AnuarioApi,
        query: String?,
        house: String?,
    ) : this(CharacterRepository(api), query, house)

    private val seen = mutableSetOf<String>()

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

    override fun getRefreshKey(state: PagingState<Int, CharacterSummary>): Int? =
        state.anchorPosition?.let { anchor ->
            state.closestPageToPosition(anchor)?.let { page ->
                page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
            }
        }

    companion object {
        const val PAGE_SIZE = 20
    }
}
