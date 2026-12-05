package com.kunzisoft.keepass.sync

import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class KoofrFile(val name: String, val type: String, val hash: String?)
data class KoofrFileList(val files: List<KoofrFile>)

private interface KoofrApi {
    @GET("api/v2/mounts/{mount}/files/list")
    suspend fun list(@Path("mount") mount: String, @Query("path") path: String): KoofrFileList

    @GET("content/api/v2/mounts/{mount}/files/get")
    suspend fun download(@Path("mount") mount: String, @Query("path") path: String): ResponseBody

    @Multipart
    @POST("content/api/v2/mounts/{mount}/files/put?info=true&autorename=false&overwrite=false")
    suspend fun upload(
        @Path("mount") mount: String,
        @Query("path") folder: String,
        @Query("filename") filename: String,
        @Query("overwriteIfHash") expectedHash: String,
        @Part file: MultipartBody.Part
    ): KoofrFile
}

class KoofrRestProvider(
    email: String,
    appPassword: String,
    private val mountId: String
) : SyncProvider {

    private val api: KoofrApi = Retrofit.Builder()
        .baseUrl("https://app.koofr.net/")
        .client(OkHttpClient.Builder().addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("Authorization", Credentials.basic(email, appPassword))
                    .build()
            )
        }.build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(KoofrApi::class.java)

    private fun folderOf(path: String) = path.substringBeforeLast('/').ifEmpty { "/" }
    private fun nameOf(path: String) = path.substringAfterLast('/')

    override suspend fun remoteVersion(path: String): String? = request {
        api.list(mountId, folderOf(path)).files.firstOrNull { it.name == nameOf(path) }?.hash
    }

    override suspend fun download(path: String): ByteArray = request {
        api.download(mountId, path).use { it.bytes() }
    }

    override suspend fun upload(path: String, data: ByteArray, expectedVersion: String?): String? = request {
        val hash = requireNotNull(expectedVersion) { "Creating new remote files is not supported yet" }
        val body = data.toRequestBody("application/octet-stream".toMediaType())
        val part = MultipartBody.Part.createFormData("file", nameOf(path), body)
        api.upload(mountId, folderOf(path), nameOf(path), hash, part).hash
    }

    private suspend fun <T> request(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        throw when (e.code()) {
            401 -> SyncException.BadLogin()
            409 -> SyncException.Conflict()
            429 -> SyncException.RateLimited()
            else -> e
        }
    }
}
