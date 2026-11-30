package com.codeforge.codeforge.data

import com.google.gson.annotations.SerializedName
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Path
import retrofit2.http.Header
import retrofit2.http.Streaming
import retrofit2.http.Multipart
import retrofit2.http.Part
import retrofit2.http.PUT
import okhttp3.MultipartBody
import retrofit2.Response
import okhttp3.ResponseBody
import java.util.concurrent.TimeUnit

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
    suspend fun saveLocation(@Path("id") id: String, @Body location: MuggleLocation): CharacterDetail

    @Multipart
    @POST("characters/{id}/video")
    suspend fun uploadVideo(@Path("id") id: String, @Part file: MultipartBody.Part): CharacterDetail

    @Multipart
    @POST("characters/{id}/imagen")
    suspend fun uploadImage(@Path("id") id: String, @Part file: MultipartBody.Part): CharacterDetail

    @GET("cache/anu/estado")
    suspend fun cacheStatus(): CacheMetadata

    @Streaming
    @GET("cache/anu")
    suspend fun snapshot(@Header("If-None-Match") etag: String?): Response<ResponseBody>

    @GET("characters/{id}")
    suspend fun character(@Path("id") id: String): CharacterDetail

    @GET("/health")
    suspend fun health(): HealthStatus

    @POST("auth/token")
    suspend fun login(@Body credentials: Credentials): LoginResponse

    @GET("characters")
    suspend fun characters(
        @Query("page") page: Int,
        @Query("tamano") size: Int,
        @Query("q") query: String? = null,
        @Query("casa") house: String? = null,
        @Query("orden") order: String = "nombre",
        @Query("rol") role: String? = null,
    ): CharacterPage
}

data class HealthStatus(val estado: String, val version: String?, val dependencias: Map<String, Any>?)

fun normalizeApiUrl(value: String): String? {
    val url = value.trim().toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) return null
    val path = url.encodedPath.trimEnd('/')
    return url.newBuilder().encodedPath(if (path.isEmpty()) "/api/v1/" else "$path/").build().toString()
}

fun isLocalApi(baseUrl: String): Boolean {
    val host = baseUrl.toHttpUrlOrNull()?.host ?: return false
    val parts = host.split('.').mapNotNull { it.toIntOrNull() }
    return (parts.size == 4 && (parts[0] == 10 || (parts[0] == 172 && parts[1] in 16..31) ||
        (parts[0] == 192 && parts[1] == 168) || (parts[0] == 169 && parts[1] == 254))) ||
        host.endsWith(".local") || host.endsWith(".lan") || !host.contains('.') && !host.contains(':') && host != "localhost" ||
        host.contains(':') && (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80"))
}

fun createApi(baseUrl: String, onUnauthorized: () -> Unit = {}, token: () -> String?): AnuarioApi {
    val endpoint = requireNotNull(baseUrl.toHttpUrlOrNull())
    val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            val sameServer = request.url.scheme == endpoint.scheme && request.url.host == endpoint.host &&
                request.url.port == endpoint.port && request.url.encodedPath.startsWith(endpoint.encodedPath)
            val bearer = if (sameServer && !request.url.encodedPath.endsWith("/auth/token")) token() else null
            val response = chain.proceed(request.newBuilder().apply {
                header("Accept", "application/json")
                if (!bearer.isNullOrBlank()) header("Authorization", "Bearer $bearer")
            }.build())
            if (response.code == 401 && !request.url.encodedPath.endsWith("/auth/token")) onUnauthorized()
            response
        }
        .build()
    return Retrofit.Builder().baseUrl(endpoint).client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(AnuarioApi::class.java)
}

fun thumbnailUrl(baseUrl: String, hash: String?): String? = hash
    ?.takeIf { it.matches(Regex("[a-fA-F0-9]{64}")) }
    ?.let { "${baseUrl}media/$it/miniatura" }
