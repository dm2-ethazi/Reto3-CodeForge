package com.codeforge.codeforge.data

import com.google.gson.Gson
import org.msgpack.core.MessagePack
import org.msgpack.value.Value
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant

data class CacheMetadata(val version: Int, val generadoEn: String, val total: Int, val sha256: String)
data class AnuSnapshot(val metadata: CacheMetadata, val characters: List<CharacterDetail>) {
    fun isStale(now: Instant = Instant.now()): Boolean = Instant.parse(metadata.generadoEn).plusSeconds(86_400).isBefore(now)
    fun page(page: Int, size: Int, query: String?, house: String?): CharacterPage {
        require(page >= 1 && size in 1..100)
        val needle = searchText(query.orEmpty())
        val filtered = characters.filter { person ->
            (house == null || person.casa == house) && (needle.isEmpty() ||
                searchText(listOfNotNull(person.nombre, person.descripcion, person.alias?.joinToString(" ")).joinToString(" ")).contains(needle))
        }.sortedWith(compareBy({ searchText(it.nombre) }, { it.id }))
        return CharacterPage(filtered.size, page, (filtered.size + size - 1) / size,
            filtered.drop((page - 1) * size).take(size).map { it.summary() })
    }
}

fun searchText(value: String): String = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(java.util.Locale.ROOT)

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

object AnuCodec {
    const val MAX_BYTES = 64 * 1024 * 1024
    fun decode(bytes: ByteArray, etag: String? = null, expectedHash: String? = null): AnuSnapshot {
        try {
            require(bytes.isNotEmpty() && bytes.size <= MAX_BYTES) { "Invalid snapshot size" }
            if (etag != null) require(etag.trim('"') == sha256(bytes)) { "ETag mismatch" }
            val root = MessagePack.newDefaultUnpacker(bytes).use {
                val value = it.unpackValue().asMapValue()
                require(!it.hasNext()) { "Trailing data" }
                value
            }
            val entries = root.map().entries.toList()
            fun value(key: String): Value = requireNotNull(entries.firstOrNull { it.key.asStringValue().asString() == key }?.value)
            require(entries.map { it.key.asStringValue().asString() }.toSet() == setOf("version", "generadoEn", "total", "personajes", "sha256"))
            val version = value("version").asIntegerValue().asInt()
            require(version == 1) { "Unsupported snapshot version: $version" }
            val hash = value("sha256").asStringValue().asString()
            val canonical = MessagePack.newDefaultBufferPacker().use { packer ->
                packer.packMapHeader(entries.size - 1)
                entries.filterNot { it.key.asStringValue().asString() == "sha256" }.forEach { (key, content) ->
                    packer.packValue(key); packer.packValue(content)
                }
                packer.toByteArray()
            }
            require(hash == sha256(canonical) && (expectedHash == null || expectedHash == hash)) { "SHA-256 mismatch" }
            val generated = value("generadoEn").asStringValue().asString()
            Instant.parse(generated)
            val total = value("total").asIntegerValue().asInt()
            val gson = Gson()
            val characters = value("personajes").asArrayValue().list().map {
                gson.fromJson(it.toJson(), CharacterDetail::class.java).also { person ->
                    require(!person.id.isNullOrBlank() && !person.nombre.isNullOrBlank())
                }
            }
            require(total == characters.size && characters.map { it.id }.distinct().size == total) { "Invalid snapshot count" }
            return AnuSnapshot(CacheMetadata(version, generated, total, hash), characters)
        } catch (error: Exception) {
            throw IOException("Caché .anu corrupta o incompatible", error)
        }
    }
}
