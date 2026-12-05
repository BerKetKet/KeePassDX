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

data class KoofrNewFolder(val name: String)

private interface KoofrApi {
    @POST("api/v2/mounts/{mount}/files/folder")
    suspend fun newFolder(@Path("mount") mount: String, @Query("path") parent: String, @Body folder: KoofrNewFolder): ResponseBody

    @Multipart
    @POST("content/api/v2/mounts/{mount}/files/put?info=true&autorename=false&overwrite=false")
    suspend fun create(
        @Path("mount") mount: String,
        @Query("path") folder: String,
        @Query("filename") filename: String,
        @Part file: MultipartBody.Part
    ): KoofrFile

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

    /** null means the file is definitely not there. Other failures throw. */
    override suspend fun remoteVersion(path: String): String? = try {
        request { api.list(mountId, folderOf(path)).files.firstOrNull { it.name == nameOf(path) }?.hash }
    } catch (e: HttpException) {
        if (e.code() == 404) null else throw e
    }

    private suspend fun ensureFolder(folder: String) {
        if (folder == "/") return
        try {
            request { api.list(mountId, folder) }
        } catch (e: HttpException) {
            if (e.code() != 404) throw e
            request { api.newFolder(mountId, folderOf(folder), KoofrNewFolder(nameOf(folder))).close() }
        }
    }

    override suspend fun create(path: String, data: ByteArray): String? {
        ensureFolder(folderOf(path))
        val body = data.toRequestBody("application/octet-stream".toMediaType())
        val part = MultipartBody.Part.createFormData("file", nameOf(path), body)
        return try {
            request { api.create(mountId, folderOf(path), nameOf(path), part).hash }
        } catch (e: HttpException) {
            if (e.code() == 400 && remoteVersion(path) != null) throw SyncException.AlreadyExists()
            throw e
        }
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
