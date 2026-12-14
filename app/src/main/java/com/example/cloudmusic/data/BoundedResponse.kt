package com.cloudwrist.music.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

internal suspend fun InputStream.readBounded(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        coroutineContext.ensureActive()
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > limit) throw IOException("Response exceeds $limit bytes")
        output.write(buffer, 0, count)
    }
    coroutineContext.ensureActive()
    return output.toByteArray()
}
