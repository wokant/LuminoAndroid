package com.wokant.luminostudy.offline

import android.util.Base64
import com.wokant.luminostudy.network.ApiFailure
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Trust is populated only from a successful JWKS response on the existing API client. */
@Singleton
class BackendOfflineGrantTrust @Inject constructor(private val api: OfflineGrantApi) : OfflineTrustedJwksSource {
    @Volatile private var trusted: TrustedOfflineJwks? = null

    override fun currentTrustedJwks(): TrustedOfflineJwks? = trusted

    suspend fun refresh(): TrustedOfflineJwks? {
        val response = try { api.jwks() } catch (failure: IOException) {
            throw ApiFailure.Transport(failure)
        }
        if (!response.isSuccessful) return null
        val body = response.body() ?: return null
        if (body.version.isBlank() || body.keys.isEmpty() || body.keys.size > MAX_KEYS) return null
        val keys = body.keys.map { key ->
            if (key.kty != "EC" || key.crv != "P-256" || key.alg != "ES256" || key.use != "sig" ||
                !key.kid.matches(BASE64URL_32) || !key.x.matches(BASE64URL_32) || !key.y.matches(BASE64URL_32)
            ) return null
            OfflinePublicJwk(key.kid, key.kty, key.crv, key.x, key.y, key.alg, key.use)
        }
        if (keys.map { it.kid }.toSet().size != keys.size) return null
        val calculatedVersion = versionFor(body.keys)
        if (!MessageDigest.isEqual(body.version.toByteArray(Charsets.US_ASCII), calculatedVersion.toByteArray(Charsets.US_ASCII))) return null
        return TrustedOfflineJwks(body.version, keys).also { trusted = it }
    }

    private fun versionFor(keys: List<OfflineGrantJwkDto>): String {
        val canonical = keys.joinToString(prefix = "[", postfix = "]", separator = ",") { key ->
            "{\"kty\":\"" + key.kty + "\",\"crv\":\"" + key.crv + "\",\"x\":\"" + key.x +
                "\",\"y\":\"" + key.y + "\",\"kid\":\"" + key.kid + "\",\"use\":\"" + key.use +
                "\",\"alg\":\"" + key.alg + "\"}"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private companion object {
        const val MAX_KEYS = 5
        val BASE64URL_32 = Regex("^[A-Za-z0-9_-]{43}$")
    }
}
