package com.cloudwrist.music.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class BoundedResponseTest {
    @Test fun exactLimitAcceptedAndOversizeRejected() = runBlocking {
        assertArrayEquals(byteArrayOf(1, 2, 3), ByteArrayInputStream(byteArrayOf(1, 2, 3)).readBounded(3))
        try {
            ByteArrayInputStream(ByteArray(4)).readBounded(3)
            fail("Oversized response accepted")
        } catch (_: IOException) { }
    }

    @Test fun cancellationStopsFurtherReads() = runBlocking {
        var reads = 0
        val request = launch(start = CoroutineStart.LAZY) {
            val job = currentCoroutineContext().job
            val input = object : InputStream() {
                override fun read(): Int = error("Buffered reads required")
                override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                    reads++
                    job.cancel()
                    bytes[offset] = 1
                    return 1
                }
            }
            input.readBounded(1024)
            fail("Cancelled read completed")
        }
        request.start()
        request.join()
        assertTrue(request.isCancelled)
        assertEquals(1, reads)
    }
}
