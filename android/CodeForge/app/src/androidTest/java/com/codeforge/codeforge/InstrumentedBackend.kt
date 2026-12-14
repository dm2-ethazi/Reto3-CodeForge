package com.codeforge.codeforge

import com.codeforge.codeforge.data.cache.sha256
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.msgpack.core.MessagePack
import org.msgpack.core.MessagePacker

/** Only installed in the test APK. No writes are sent to the configured production API. */
class InstrumentedBackend : java.io.Closeable {
    val server = MockWebServer()
    @Volatile var offline = false
    @Volatile var accountRole = "AUROR"
    @Volatile var rejectImage = false
    val images = AtomicInteger()
    val videos = AtomicInteger()
    val locations = AtomicInteger()
    @Volatile var image: ByteArray? = null
    @Volatile var video: ByteArray? = null
    @Volatile var location: JsonObject? = null
    private val imageHash = "a".repeat(64)
    private val videoHash = "b".repeat(64)
    val baseUrl
        get() = server.url("/api/v1/").toString()

    init {
        server.dispatcher =
            object : Dispatcher() {
                /**
                 * Enruta las peticiones del backend simulado y aplica los fallos o estados definidos por la
                 * prueba.
                 */
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (offline)
                        return json(
                            """{"codigo":"NO_DISPONIBLE","mensaje":"Servidor temporalmente no disponible"}""",
                            503,
                        )
                    val path = request.requestUrl!!.encodedPath
                    return when {
                        path == "/health" -> json("""{"estado":"ok","version":"fixture"}""")
                        path.endsWith("/auth/token") -> loginResponse(request)
                        path.endsWith("/cache/anu/estado") -> cacheStatusResponse()
                        path.endsWith("/cache/anu") -> {
                            val bytes = snapshot()
                            MockResponse()
                                .setHeader("ETag", "\"${sha256(bytes)}\"")
                                .setBody(Buffer().write(bytes))
                        }
                        path.endsWith("/characters/character/imagen") &&
                            request.method == "POST" -> {
                            if (rejectImage)
                                json(
                                    """
                    {"codigo":"MEDIO_NO_VALIDO",
                    "mensaje":"Imagen rechazada por el servidor de prueba"}
                    """,
                                    415,
                                )
                            else {
                                image = multipartFile(request)
                                images.incrementAndGet()
                                json(detail())
                            }
                        }
                        path.endsWith("/characters/character/video") &&
                            request.method == "POST" -> {
                            video = multipartFile(request)
                            videos.incrementAndGet()
                            json(detail())
                        }
                        path.endsWith("/characters/character/ubicacion") &&
                            request.method == "PUT" -> {
                            location = JsonParser.parseString(request.body.readUtf8()).asJsonObject
                            locations.incrementAndGet()
                            json(detail())
                        }
                        path.endsWith("/characters/character") -> json(detail())
                        path.endsWith("/characters") -> listResponse(request)
                        path == "/api/v1/media/$imageHash" && image != null ->
                            MockResponse()
                                .setHeader("Content-Type", "image/jpeg")
                                .setBody(Buffer().write(image!!))
                        path == "/api/v1/media/$videoHash" && video != null ->
                            MockResponse()
                                .setHeader("Content-Type", "video/mp4")
                                .setBody(Buffer().write(video!!))
                        else -> json("""{"mensaje":"Recurso de prueba no encontrado"}""", 404)
                    }
                }
            }
        server.start()
    }

    /** Valida las credenciales de prueba y devuelve el token o el error de autenticación simulado. */
    private fun loginResponse(request: RecordedRequest): MockResponse {

        return if (request.body.readUtf8().contains("incorrect"))
            json("""{"mensaje":"Credenciales de prueba incorrectas"}""", 401)
        else
            json(
                """
                    {"access_token":"instrumented-fixture",
                    "expires_in":3600,
                    "correo":"editor@example.org",
                    "rol":"$accountRole"}
                    """
            )
    }

    /** Devuelve metadatos coherentes con la instantánea .anu generada por el backend de pruebas. */
    private fun cacheStatusResponse(): MockResponse {

        val snapshot = snapshot()
        val root =
            MessagePack.newDefaultUnpacker(snapshot).use { it.unpackValue().asMapValue().map() }
        val hash =
            root.entries
                .first { it.key.asStringValue().asString() == "sha256" }
                .value
                .asStringValue()
                .asString()
        return json(
            """{"version":1,"generadoEn":"2026-11-30T00:00:00Z","total":1,"sha256":"$hash"}"""
        )
    }

    /** Filtra y pagina los personajes simulados según los parámetros de consulta recibidos. */
    private fun listResponse(request: RecordedRequest): MockResponse {

        val query = request.requestUrl?.queryParameter("q").orEmpty()
        val house = request.requestUrl?.queryParameter("casa")
        val found =
            (query.isEmpty() || "fixture".contains(query.lowercase())) &&
                (house == null || house == "Ravenclaw")
        val entries =
            if (found)
                """
                    [{"id":"character",
                    "nombre":"Fixture",
                    "casa":"Ravenclaw",
                    "rol":"Estudiante",
                    "retrato":null}]
                    """
            else "[]"
        return json(
            """{"total":${if (found) 1 else 0},"pagina":1,"paginas":1,"elementos":$entries}"""
        )
    }

    /**
     * Genera la ficha JSON del personaje de prueba con los medios y la ubicación almacenados por el
     * servidor simulado.
     */
    fun detail(): String =
        """
                    {"id":"character",
                    "slug":"fixture",
                    "nombre":"Fixture",
                    "casa":"Ravenclaw",
                    "rol":"Estudiante",
                    "alias":["Alias"],
                    "varita":{"madera":"Roble",
                    "nucleo":"Fénix",
                    "longitudCm":30.0},
                    "anioNacimiento":1980,
                    "fechaNacimiento":"1980-07-31",
                    "lugarNacimiento":"Godric’s Hollow",
                    "paisNacimiento":"Reino Unido",
                    "especie":"Humano",
                    "genero":"Masculino",
                    "linaje":"Mestizo",
                    "patronus":"Ciervo",
                    "animagus":null,
                    "origenId":null,
                    "editorial":{"biografia":["Biografía de prueba"],
                    "citas":["Una cita"],
                    "curiosidades":["Un dato"],
                    "etiquetas":["Una etiqueta"]},
                    "medios":{"retrato":null,
                    "autorretrato":${if (image != null) "\"$imageHash\"" else "null"},
                    "video":${if (video != null) "\"$videoHash\"" else "null"}},
                    "ubicacionMuggle":${location?.toString() ?: "null"},
                    "creadoEn":"2026-11-30T00:00:00Z",
                    "actualizadoEn":"2026-11-30T00:00:00Z"}
                    """

    /** Construye una respuesta HTTP JSON con el cuerpo y el estado solicitados. */
    private fun json(body: String, status: Int = 200) =
        MockResponse()
            .setResponseCode(status)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    /** Cierra el servidor y libera los recursos del backend instrumentado. */
    override fun close() {
        server.shutdown()
    }

    /** Extrae los bytes del archivo de una petición multipart para comprobar el contenido enviado por Android. */
    private fun multipartFile(request: RecordedRequest): ByteArray {
        val bytes = request.body.readByteArray()
        val boundary = request.getHeader("Content-Type")!!.substringAfter("boundary=").trim('"')
        /** Localiza una secuencia de bytes desde el principio o desde el final del cuerpo multipart. */
        fun find(pattern: ByteArray, fromEnd: Boolean): Int {
            val range =
                if (fromEnd) (bytes.size - pattern.size downTo 0)
                else (0..bytes.size - pattern.size)
            return range.first { index -> pattern.indices.all { bytes[index + it] == pattern[it] } }
        }
        val start = find("\r\n\r\n".toByteArray(), false) + 4
        val end = find("\r\n--$boundary".toByteArray(), true)
        return bytes.copyOfRange(start, end)
    }

    /**
     * Construye una instantánea MessagePack de los personajes con su hash canónico para las pruebas sin
     * conexión.
     */
    private fun snapshot(): ByteArray {
        val body =
            JsonObject().apply {
                addProperty("version", 1)
                addProperty("generadoEn", "2026-11-30T00:00:00Z")
                addProperty("total", 1)
                add("personajes", JsonParser.parseString("[${detail()}]"))
            }
        val canonical =
            MessagePack.newDefaultBufferPacker().use {
                pack(it, body)
                it.toByteArray()
            }
        body.addProperty("sha256", sha256(canonical))
        return MessagePack.newDefaultBufferPacker().use {
            pack(it, body)
            it.toByteArray()
        }
    }

    /** Serializa recursivamente un valor JSON dentro del empaquetador MessagePack de pruebas. */
    private fun pack(packer: MessagePacker, value: JsonElement) {
        when {
            value.isJsonNull -> packer.packNil()
            value.isJsonObject -> {
                packer.packMapHeader(value.asJsonObject.size())
                value.asJsonObject.entrySet().forEach { (key, item) ->
                    packer.packString(key)
                    pack(packer, item)
                }
            }
            value.isJsonArray -> {
                packer.packArrayHeader(value.asJsonArray.size())
                value.asJsonArray.forEach { pack(packer, it) }
            }
            value.asJsonPrimitive.isNumber -> {
                val number = value.asBigDecimal
                if (number.scale() <= 0) packer.packLong(number.longValueExact())
                else packer.packDouble(number.toDouble())
            }
            else -> packer.packString(value.asString)
        }
    }
}
