package com.kunzisoft.keepass.sync

interface SyncProvider {
    /** Creates a new file and never replaces an existing one. */
    suspend fun create(path: String, data: ByteArray): String? = TODO("Not supported yet")
    suspend fun remoteVersion(path: String): String?
    suspend fun download(path: String): ByteArray
    suspend fun upload(path: String, data: ByteArray, expectedVersion: String?): String?
}

sealed class SyncException(message: String) : Exception(message) {
    class AlreadyExists : SyncException("Remote file already exists")
    class BadLogin : SyncException("Wrong email or app password")
    class Conflict : SyncException("Remote file changed")
    class RateLimited : SyncException("Too many requests, wait before retrying")
}

class WebDavProvider : SyncProvider {
    override suspend fun remoteVersion(path: String): String? = TODO("WebDAV later")
    override suspend fun download(path: String): ByteArray = TODO("WebDAV later")
    override suspend fun upload(path: String, data: ByteArray, expectedVersion: String?): String? = TODO("WebDAV later")
}

class FileProviderSync : SyncProvider {
    override suspend fun remoteVersion(path: String): String? = TODO("File provider later")
    override suspend fun download(path: String): ByteArray = TODO("File provider later")
    override suspend fun upload(path: String, data: ByteArray, expectedVersion: String?): String? = TODO("File provider later")
}
