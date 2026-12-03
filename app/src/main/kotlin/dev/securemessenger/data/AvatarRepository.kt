package dev.securemessenger.data

import dev.securemessenger.data.remote.ApiException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class AvatarRepository @Inject constructor(
    private val accounts: AuthRepository,
) {
    private val cache = ConcurrentHashMap<String, ByteArray>()
    private val fetchMutex = Mutex()

    suspend fun get(username: String, version: Long): ByteArray? {
        if (version <= 0) return null
        val key = "$username:$version"
        cache[key]?.let { return it }
        return fetchMutex.withLock {
            cache[key]?.let { return@withLock it }
            val avatar = try {
                accounts.avatar(username)
            } catch (error: ApiException) {
                if (error.code == "AVATAR_NOT_FOUND") null else throw error
            } ?: return@withLock null
            cache.keys.removeIf { it.startsWith("$username:") }
            cache[key] = avatar
            avatar
        }
    }

    fun clear() = cache.clear()
}
