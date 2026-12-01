package com.codeforge.codeforge.data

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

data class Credentials(val correo: String, val clave: String)

data class LoginResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("expires_in") val expiresIn: Long,
    val correo: String,
    val rol: String,
)

data class CharacterSummary(
    val id: String,
    val nombre: String,
    val casa: String,
    val rol: String?,
    val retrato: String?,
)

data class CharacterPage(
    val total: Int,
    val pagina: Int,
    val paginas: Int,
    val elementos: List<CharacterSummary>,
)

interface AnuarioApi {
    @PUT("characters/{id}/ubicacion")
    suspend fun saveLocation(
        @Path("id") id: String,
        @Body location: MuggleLocation,
    ): CharacterDetail

    @Multipart
    @POST("characters/{id}/video")
    suspend fun uploadVideo(@Path("id") id: String, @Part file: MultipartBody.Part): CharacterDetail

    @Multipart
    @POST("characters/{id}/imagen")
    suspend fun uploadImage(@Path("id") id: String, @Part file: MultipartBody.Part): CharacterDetail

    @GET("cache/anu/estado") suspend fun cacheStatus(): CacheMetadata

    @Streaming
    @GET("cache/anu")
    suspend fun snapshot(@Header("If-None-Match") etag: String?): Response<ResponseBody>

    @GET("characters/{id}") suspend fun character(@Path("id") id: String): CharacterDetail

    @Streaming
    @GET("media/{hash}")
    suspend fun media(@Path("hash") hash: String): ResponseBody

    @GET("/health") suspend fun health(): HealthStatus

    @POST("auth/token") suspend fun login(@Body credentials: Credentials): LoginResponse

    @GET("characters?orden=nombre")
    suspend fun characters(
        @Query("page") page: Int,
        @Query("tamano") size: Int,
        @Query("q") query: String? = null,
        @Query("casa") house: String? = null,
        @Query("rol") role: String? = null,
    ): CharacterPage
}

data class HealthStatus(
    val estado: String,
    val version: String?,
    val dependencias: Map<String, Any>?,
)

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

fun isLocalApi(baseUrl: String): Boolean {
    val host = baseUrl.toHttpUrlOrNull()?.host ?: return false
    return privateIpv4.containsMatchIn(host) || isLocalName(host) || isLocalIpv6(host)
}

private val privateIpv4 = Regex("^(10\\.|172\\.(1[6-9]|2[0-9]|3[01])\\.|192\\.168\\.|169\\.254\\.)")

private fun isLocalName(host: String): Boolean =
    host.endsWith(".local") ||
        host.endsWith(".lan") ||
        (host.none { it == '.' || it == ':' } && host != "localhost")

private fun isLocalIpv6(host: String): Boolean =
    host.contains(':') && listOf("fc", "fd", "fe80").any { host.startsWith(it) }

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

fun thumbnailUrl(baseUrl: String, hash: String?): String? =
    mediaHash(hash)?.let { "${baseUrl}media/$it/miniatura" }

fun mediaHash(reference: String?): String? =
    reference
        ?.let { MEDIA_REFERENCE.matchEntire(it)?.groupValues?.get(1) }

private val MEDIA_REFERENCE = Regex("(?:/media/)?([a-fA-F0-9]{64})")

private const val CONNECT_TIMEOUT_SECONDS = 10L
private const val READ_TIMEOUT_SECONDS = 20L
private const val CALL_TIMEOUT_SECONDS = 120L
