package com.wokant.luminostudy.features.publishedreports

import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PrivateBinaryTransport(baseUrl: String?, sessionClient: OkHttpClient) {
    private val base = ApiBaseUrl.requireConfigured(baseUrl).toHttpUrl()
    private val client = sessionClient.newBuilder().cache(null).followRedirects(false).followSslRedirects(false).build()

    suspend fun load(school: String, segments: List<String>, types: Set<String>): ByteArray =
        suspendCancellableCoroutine { continuation ->
            require(school.isNotBlank() && segments.all { it.matches(Regex("[A-Za-z0-9_-]+")) })
            val url = base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()
            val request = Request.Builder().url(url).header("X-School-Id", school)
                .header("Accept", types.joinToString(", ")).header("Cache-Control", "no-store").build()
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(ApiFailure.Transport(e))
                }
                override fun onResponse(call: Call, response: Response) {
                    val buffer = ByteArray(MAX_PRIVATE_BYTES)
                    try {
                        response.use {
                            if (!it.isSuccessful) throw ApiFailure.Http(it.code, null)
                            val body = it.body ?: throw ApiFailure.InvalidResponse
                            val mime = body.contentType()?.let { type -> "${type.type}/${type.subtype}" }
                            if (mime !in types || body.contentLength() > MAX_PRIVATE_BYTES) throw ApiFailure.InvalidResponse
                            val input = body.byteStream()
                            var size = 0
                            while (true) {
                                if (!continuation.isActive) return
                                if (size == buffer.size) {
                                    if (input.read() != -1) throw ApiFailure.InvalidResponse
                                    break
                                }
                                val count = input.read(buffer, size, buffer.size - size)
                                if (count < 0) break
                                size += count
                            }
                            if (size == 0) throw ApiFailure.InvalidResponse
                            val result = buffer.copyOf(size)
                            continuation.resume(result) { _, bytes, _ -> bytes.fill(0) }
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    } finally { buffer.fill(0) }
                }
            })
        }

    companion object { const val MAX_PRIVATE_BYTES = 5 * 1024 * 1024 }
}
