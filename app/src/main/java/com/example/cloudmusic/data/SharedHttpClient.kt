package com.cloudwrist.music.data

import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.util.concurrent.TimeUnit

/**
 * Shared singleton OkHttpClient with HTTP/2 multiplexing and a persistent 16-connection pool.
 * Eliminates repeated TLS handshakes across NetEase APIs, multi-source lyrics, cover art,
 * external track resolution, and NCBL v3 playback reporting (faster loads + lower Watch battery).
 */
internal object SharedHttpClient {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = 6_000L,
        readTimeoutMs: Long = 10_000L,
        maxBytes: Int = 6 * 1024 * 1024,
    ): ByteArray? {
        val reqBuilder = Request.Builder().url(url).get()
        for ((k, v) in headers) reqBuilder.header(k, v)
        val scoped = if (connectTimeoutMs == 6_000L && readTimeoutMs == 10_000L) {
            client
        } else {
            client.newBuilder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .build()
        }
        return runCatching {
            scoped.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val len = body.contentLength()
                if (len > maxBytes) return@use null
                val bytes = body.bytes()
                if (bytes.size > maxBytes) null else bytes
            }
        }.getOrNull()
    }

    fun postRaw(
        url: String,
        body: RequestBody,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = 6_000L,
        readTimeoutMs: Long = 8_000L,
    ): Pair<Int, String>? {
        val reqBuilder = Request.Builder().url(url).post(body)
        for ((k, v) in headers) reqBuilder.header(k, v)
        val scoped = if (connectTimeoutMs == 6_000L && readTimeoutMs == 10_000L) {
            client
        } else {
            client.newBuilder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .build()
        }
        return runCatching {
            scoped.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code to (resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaType()
}
