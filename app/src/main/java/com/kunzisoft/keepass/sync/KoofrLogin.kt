package com.kunzisoft.keepass.sync

import okhttp3.Credentials
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header

data class KoofrMount(val id: String, val isPrimary: Boolean)
data class KoofrMountList(val mounts: List<KoofrMount>)

private interface KoofrMountApi {
    @GET("api/v2/mounts")
    suspend fun mounts(@Header("Authorization") auth: String): KoofrMountList
}

suspend fun koofrLogin(email: String, appPassword: String): KoofrCredentials {
    val api = Retrofit.Builder()
        .baseUrl("https://app.koofr.net/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(KoofrMountApi::class.java)
    val mount = api.mounts(Credentials.basic(email, appPassword)).mounts.first { it.isPrimary }
    return KoofrCredentials(email, appPassword, mount.id)
}
