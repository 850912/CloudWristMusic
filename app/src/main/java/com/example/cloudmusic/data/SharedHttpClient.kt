package com.cloudwrist.music.data

import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Shared singleton OkHttpClient with HTTP/2 multiplexing and a persistent 16-connection pool.
 * Eliminates repeated TLS handshakes across NetEase APIs, multi-source lyrics, cover art,
 * external track resolution, WebDAV/Subsonic, and NCBL v3 playback reporting.
 */
internal object SharedHttpClient {
    private const val DEFAULT_CONNECT_MS = 6_000L
    private const val DEFAULT_READ_MS = 10_000L

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(DEFAULT_CONNECT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(DEFAULT_READ_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun scopedClient(connectTimeoutMs: Long, readTimeoutMs: Long): OkHttpClient =
        if (connectTimeoutMs == DEFAULT_CONNECT_MS && readTimeoutMs == DEFAULT_READ_MS) {
            client
        } else {
            client.newBuilder()
                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .build()
        }

    fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = DEFAULT_CONNECT_MS,
        readTimeoutMs: Long = DEFAULT_READ_MS,
        maxBytes: Int = 6 * 1024 * 1024,
    ): ByteArray? {
        val reqBuilder = Request.Builder().url(url).get()
        for ((k, v) in headers) reqBuilder.header(k, v)
        val scoped = scopedClient(connectTimeoutMs, readTimeoutMs)
        return runCatching {
            scoped.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val len = body.contentLength()
                if (len > maxBytes) return@use null
                // Stream with hard byte ceiling so chunked (-1) responses can never OOM Wear OS heap
                body.byteStream().use { input ->
                    val out = ByteArrayOutputStream(if (len in 1..262_144) len.toInt() else 8192)
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) return@use null
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            }
        }.getOrNull()
    }

    fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = DEFAULT_CONNECT_MS,
        readTimeoutMs: Long = DEFAULT_READ_MS,
        maxBytes: Int = 2 * 1024 * 1024,
    ): String? = getBytes(url, headers, connectTimeoutMs, readTimeoutMs, maxBytes)?.toString(Charsets.UTF_8)

    fun postRaw(
        url: String,
        body: RequestBody,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Long = DEFAULT_CONNECT_MS,
        readTimeoutMs: Long = DEFAULT_READ_MS,
    ): Pair<Int, String>? {
        val reqBuilder = Request.Builder().url(url).post(body)
        for ((k, v) in headers) reqBuilder.header(k, v)
        val scoped = scopedClient(connectTimeoutMs, readTimeoutMs)
        return runCatching {
            scoped.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code to (resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaType()
}
