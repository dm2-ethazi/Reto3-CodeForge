package com.codeforge.codeforge.data.remote

import com.codeforge.codeforge.data.cache.CacheMetadata
import com.codeforge.codeforge.data.model.CharacterDetail
import com.codeforge.codeforge.data.model.MuggleLocation
import com.google.gson.annotations.SerializedName
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

/** Credenciales de acceso con los nombres de campo que espera el servidor: correo y clave. */
data class Credentials(val correo: String, val clave: String)

/** Token de acceso, duración en segundos e identidad devueltos al autenticar una cuenta. */
data class LoginResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("expires_in") val expiresIn: Long,
    val correo: String,
    val rol: String,
)

/** Datos de una tarjeta del catálogo, incluida la referencia opcional del retrato. */
data class CharacterSummary(
    val id: String,
    val nombre: String,
    val casa: String,
    val rol: String?,
    val retrato: String?,
    val slug: String? = null,
    val alias: List<String>? = null,
    val actualizadoEn: String? = null,
)

/** Página del catálogo con número de página, total de páginas y resúmenes de personajes. */
data class CharacterPage(
    val total: Int,
    val pagina: Int,
    val paginas: Int,
    val elementos: List<CharacterSummary>,
    val tamano: Int? = null,
)

/** Contrato Retrofit de la API configurada para autenticación, catálogo, medios y caché .anu. */
interface AnuarioApi {
    /** Guarda la ubicación muggle de [id] y devuelve la ficha actualizada. Requiere permiso de edición. */
    @PUT("characters/{id}/ubicacion")
    suspend fun saveLocation(
        @Path("id") id: String,
        @Body location: MuggleLocation,
    ): CharacterDetail

    /** Envía el vídeo multipart de [id] y devuelve la ficha actualizada. [file] debe usar el campo archivo. */
    @Multipart
    @POST("characters/{id}/video")
    suspend fun uploadVideo(@Path("id") id: String, @Part file: MultipartBody.Part): CharacterDetail

    /**
     * Envía el autorretrato multipart de [id] y devuelve la ficha actualizada. [file] debe usar el campo
     * archivo.
     */
    @Multipart
    @POST("characters/{id}/imagen")
    suspend fun uploadImage(@Path("id") id: String, @Part file: MultipartBody.Part): CharacterDetail

    /** Consulta la versión, fecha y suma de comprobación de la instantánea publicada. */
    @GET("cache/anu/estado") suspend fun cacheStatus(): CacheMetadata

    /**
     * Descarga la instantánea .anu o devuelve HTTP 304 si coincide [etag]. El consumidor debe cerrar el
     * cuerpo.
     */
    @Streaming
    @GET("cache/anu")
    suspend fun snapshot(@Header("If-None-Match") etag: String?): Response<ResponseBody>

    /** Obtiene la ficha completa del personaje identificado por [id]. */
    @GET("characters/{id}") suspend fun character(@Path("id") id: String): CharacterDetail

    /** Abre el contenido multimedia identificado por [hash]. El consumidor debe cerrar el cuerpo de respuesta. */
    @Streaming
    @GET("media/{hash}")
    suspend fun media(@Path("hash") hash: String): ResponseBody

    /** Consulta /health en la raíz del servidor para comprobar su disponibilidad. */
    @GET("/health") suspend fun health(): HealthStatus

    /** Solicita un token con [credentials]; esta petición se envía sin reutilizar un token anterior. */
    @POST("auth/token") suspend fun login(@Body credentials: Credentials): LoginResponse

    /**
     * Obtiene una página ordenada por nombre con filtros opcionales de texto, casa y rol.
     *
     * @param page Número de página, empezando en uno.
     * @param size Cantidad solicitada mediante el parámetro tamano.
     * @param query Texto de búsqueda; null omite el filtro.
     * @param house Casa que se desea consultar; null incluye todas.
     * @param role Rol del personaje; null incluye todos.
     */
    @GET("characters?orden=nombre")
    suspend fun characters(
        @Query("page") page: Int,
        @Query("tamano") size: Int,
        @Query("q") query: String? = null,
        @Query("casa") house: String? = null,
        @Query("rol") role: String? = null,
    ): CharacterPage
}

/** Estado del servicio, versión opcional y resultados de sus dependencias. */
data class HealthStatus(
    val estado: String,
    val version: String?,
    val dependencias: Map<String, Any>?,
)

/**
 * Normaliza una URL HTTP(S) y añade /api/v1/ cuando no tiene ruta.
 *
 * @return URL terminada en barra, o null si es inválida o contiene credenciales, consulta o fragmento.
 */
fun normalizeApiUrl(value: String): String? {
    val url = value.trim().toHttpUrlOrNull() ?: return null
    val hasUserInfo = url.username.isNotEmpty() || url.password.isNotEmpty()
    val valid = !hasUserInfo && url.query == null && url.fragment == null
    val path = url.encodedPath.trimEnd('/')
    return if (!valid) null
    else
        url.newBuilder()
            .encodedPath(if (path.isEmpty()) "/api/v1/" else "$path/")
            .build()
            .toString()
}

/** Indica si el host pertenece a una red privada o tiene nombre local; excluye los nombres de loopback. */
fun isLocalApi(baseUrl: String): Boolean {
    val host = baseUrl.toHttpUrlOrNull()?.host ?: return false
    return privateIpv4.containsMatchIn(host) || isLocalName(host) || isLocalIpv6(host)
}

private val privateIpv4 = Regex("^(10\\.|172\\.(1[6-9]|2[0-9]|3[01])\\.|192\\.168\\.|169\\.254\\.)")

/** Reconoce dominios .local, .lan y nombres simples distintos de localhost. */
private fun isLocalName(host: String): Boolean =
    host.endsWith(".local") ||
        host.endsWith(".lan") ||
        (host.none { it == '.' || it == ':' } && host != "localhost")

/** Reconoce los prefijos IPv6 locales fc, fd y fe80 usados por la comprobación de acceso a la LAN. */
private fun isLocalIpv6(host: String): Boolean =
    host.contains(':') && listOf("fc", "fd", "fe80").any { host.startsWith(it) }

/**
 * Construye el cliente Retrofit para el servidor configurado.
 *
 * El token solo se adjunta a rutas de la misma base y se omite al iniciar sesión.
 * @param baseUrl URL base válida y terminada en barra.
 * @param onUnauthorized Acción ejecutada ante un 401 fuera del inicio de sesión.
 * @param token Proveedor del token vigente, consultado en cada petición.
 */
fun createApi(baseUrl: String, onUnauthorized: () -> Unit = {}, token: () -> String?): AnuarioApi {
    val endpoint = requireNotNull(baseUrl.toHttpUrlOrNull())
    val client =
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                val sameServer =
                    request.url.scheme == endpoint.scheme &&
                        request.url.host == endpoint.host &&
                        request.url.port == endpoint.port &&
                        request.url.encodedPath.startsWith(endpoint.encodedPath)
                val bearer =
                    if (sameServer && !request.url.encodedPath.endsWith("/auth/token")) token()
                    else null
                val response =
                    chain.proceed(
                        request
                            .newBuilder()
                            .apply {
                                header("Accept", "application/json")
                                if (!bearer.isNullOrBlank())
                                    header("Authorization", "Bearer $bearer")
                            }
                            .build()
                    )
                if (
                    response.code == java.net.HttpURLConnection.HTTP_UNAUTHORIZED &&
                        !request.url.encodedPath.endsWith("/auth/token")
                )
                    onUnauthorized()
                response
            }
            .build()
    return Retrofit.Builder()
        .baseUrl(endpoint)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(AnuarioApi::class.java)
}

/** Construye la URL de miniatura en [baseUrl]; devuelve null si [hash] no es una referencia multimedia válida. */
fun thumbnailUrl(baseUrl: String, hash: String?): String? =
    mediaHash(hash)?.let { "${baseUrl}media/$it/miniatura" }

/**
 * Extrae un hash hexadecimal de 64 caracteres, solo o con prefijo /media/; devuelve null para otras
 * referencias.
 */
fun mediaHash(reference: String?): String? =
    reference
        ?.let { MEDIA_REFERENCE.matchEntire(it)?.groupValues?.get(1) }

private val MEDIA_REFERENCE = Regex("(?:/media/)?([a-fA-F0-9]{64})")

private const val CONNECT_TIMEOUT_SECONDS = 10L
private const val READ_TIMEOUT_SECONDS = 20L
private const val CALL_TIMEOUT_SECONDS = 120L
