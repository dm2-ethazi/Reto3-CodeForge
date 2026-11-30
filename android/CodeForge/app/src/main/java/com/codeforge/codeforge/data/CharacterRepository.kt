package com.codeforge.codeforge.data

/** One entry point for the catalogue, independent from the screen lifecycle. */
class CharacterRepository(private val api: AnuarioApi) {
    suspend fun detail(id: String): CharacterDetail = api.character(id)
    suspend fun page(page: Int, size: Int, query: String?, house: String?): CharacterPage =
        api.characters(page, size, query?.takeIf { it.isNotBlank() }, house)
}
