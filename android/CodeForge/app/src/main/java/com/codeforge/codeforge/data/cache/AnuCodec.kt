package com.codeforge.codeforge.data.cache

import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.model.CharacterDetail
import com.codeforge.codeforge.data.remote.CharacterPage
import com.google.gson.Gson
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import org.msgpack.core.MessagePack
import org.msgpack.value.Value

/** Metadatos del formato .anu: versión, fecha ISO-8601, número de personajes y SHA-256 canónico. */
data class CacheMetadata(
    val version: Int,
    val generadoEn: String,
    val total: Int,
    val sha256: String,
)

/** Instantánea del catálogo con metadatos de integridad y fichas completas para consultas sin conexión. */
data class AnuSnapshot(val metadata: CacheMetadata, val characters: List<CharacterDetail>) {
    /** Indica si han pasado más de 24 horas desde la generación respecto a [now]. */
    fun isStale(now: Instant = Instant.now()): Boolean =
        Instant.parse(metadata.generadoEn).plusSeconds(CACHE_MAX_AGE_SECONDS).isBefore(now)

    /**
     * Filtra, ordena y pagina la instantánea local por nombre, biografía, alias y casa.
     *
     * @param page Página solicitada, empezando en uno.
     * @param size Tamaño entre 1 y 100.
     * @param query Búsqueda sin distinguir mayúsculas ni diacríticos; null equivale a texto vacío.
     * @param house Casa exacta; null incluye todas.
     */
    fun page(page: Int, size: Int, query: String?, house: String?): CharacterPage {
        require(page >= 1 && size in 1..MAX_PAGE_SIZE)
        val needle = searchText(query.orEmpty())
        val filtered =
            characters
                .filter { person ->
                    (house == null || person.summary().casa == house) &&
                        (needle.isEmpty() ||
                            searchText(
                                    listOfNotNull(
                                            person.nombre,
                                            person.editorial?.biografia?.joinToString(" "),
                                            person.alias?.joinToString(" "),
                                        )
                                        .joinToString(" ")
                                )
                                .contains(needle))
                }
                .sortedWith(compareBy({ searchText(it.nombre) }, { it.id }))
        return CharacterPage(
            filtered.size,
            page,
            (filtered.size + size - 1) / size,
            filtered.drop((page - 1) * size).take(size).map { it.summary() },
            tamano = size,
        )
    }
}

/** Normaliza el texto a minúsculas sin diacríticos usando una configuración regional estable. */
fun searchText(value: String): String =
    java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(java.util.Locale.ROOT)

/** Calcula el SHA-256 de [bytes] como 64 caracteres hexadecimales en minúsculas. */
fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Decodificador MessagePack del formato .anu con validación de estructura e integridad. */
object AnuCodec {
    const val MAX_BYTES = 64 * 1024 * 1024

    /**
     * Decodifica una instantánea .anu y verifica su versión, fechas, personajes y sumas de comprobación.
     *
     * @param bytes Archivo completo, limitado a 64 MiB.
     * @param etag Hash opcional de los bytes completos, con o sin comillas.
     * @param expectedHash SHA-256 canónico opcional anunciado por el endpoint de estado.
     * @throws IOException Si el archivo es corrupto, incompatible o no coincide con los hashes esperados.
     */
    fun decode(bytes: ByteArray, etag: String? = null, expectedHash: String? = null): AnuSnapshot {
        clientResult {
                require(bytes.isNotEmpty() && bytes.size <= MAX_BYTES) { "Invalid snapshot size" }
                if (etag != null) require(etag.trim('"') == sha256(bytes)) { "ETag mismatch" }
                val root =
                    MessagePack.newDefaultUnpacker(bytes).use {
                        val value = it.unpackValue().asMapValue()
                        require(!it.hasNext()) { "Trailing data" }
                        value
                    }
                val entries = root.map().entries.toList()
                /** Obtiene un campo obligatorio del mapa MessagePack o rechaza la instantánea si falta. */
                fun value(key: String): Value =
                    requireNotNull(
                        entries.firstOrNull { it.key.asStringValue().asString() == key }?.value
                    )
                require(
                    entries.map { it.key.asStringValue().asString() }.toSet() ==
                        setOf("version", "generadoEn", "total", "personajes", "sha256")
                )
                val version = value("version").asIntegerValue().asInt()
                require(version == 1) { "Unsupported snapshot version: $version" }
                val hash = value("sha256").asStringValue().asString()
                val canonical =
                    MessagePack.newDefaultBufferPacker().use { packer ->
                        packer.packMapHeader(entries.size - 1)
                        entries
                            .filterNot { it.key.asStringValue().asString() == "sha256" }
                            .forEach { (key, content) ->
                                packer.packValue(key)
                                packer.packValue(content)
                            }
                        packer.toByteArray()
                    }
                require(
                    hash == sha256(canonical) && (expectedHash == null || expectedHash == hash)
                ) {
                    "SHA-256 mismatch"
                }
                val generated = value("generadoEn").asStringValue().asString()
                Instant.parse(generated)
                val total = value("total").asIntegerValue().asInt()
                val gson = Gson()
                val characters =
                    value("personajes").asArrayValue().list().map {
                        gson.fromJson(it.toJson(), CharacterDetail::class.java).also { person ->
                            require(!person.id.isNullOrBlank() && !person.nombre.isNullOrBlank())
                        }
                    }
                require(
                    total == characters.size && characters.map { it.id }.distinct().size == total
                ) {
                    "Invalid snapshot count"
                }
                return AnuSnapshot(CacheMetadata(version, generated, total, hash), characters)
            }
            .getOrElse { error -> throw IOException("Caché .anu corrupta o incompatible", error) }
    }
}

private const val CACHE_MAX_AGE_SECONDS = 86_400L
private const val MAX_PAGE_SIZE = 100
