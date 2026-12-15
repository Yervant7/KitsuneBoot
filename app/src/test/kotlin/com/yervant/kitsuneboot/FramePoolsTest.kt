package com.yervant.kitsuneboot

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class FramePoolsTest {

    @Test
    fun byteArrayPool_reusesReleasedBuffers() {
        val pool = ByteArrayPool(bufferSize = 16, maxPoolSize = 2)
        val first = pool.acquire()
        pool.release(first)
        assertSame(first, pool.acquire())
    }

    @Test
    fun byteArrayPool_ignoresBuffersSmallerThanBufferSize() {
        val pool = ByteArrayPool(bufferSize = 16, maxPoolSize = 2)
        pool.release(ByteArray(4))
        assertEquals(16, pool.acquire().size)
    }

    @Test
    fun pooledStream_growsAndKeepsContent() {
        val pool = ByteArrayPool(bufferSize = 4, maxPoolSize = 2)
        val stream = PooledByteArrayOutputStream(pool)
        val data = ByteArray(10) { it.toByte() }
        stream.write(data, 0, data.size)
        stream.write(10)

        assertEquals(11, stream.count)
        assertArrayEquals(data + 10.toByte(), stream.buffer.copyOf(stream.count))
    }

    @Test
    fun pooledStream_detachGivesAwayBufferAndStartsFresh() {
        val pool = ByteArrayPool(bufferSize = 8, maxPoolSize = 2)
        val stream = PooledByteArrayOutputStream(pool)
        stream.write(byteArrayOf(1, 2, 3), 0, 3)
        val originalBuffer = stream.buffer

        val (detached, length) = stream.detachBufferAndReset()

        assertSame(originalBuffer, detached)
        assertEquals(3, length)
        assertEquals(0, stream.count)
        assertNotSame(detached, stream.buffer)
    }

    @Test
    fun countingStream_tracksBytes() {
        val sink = java.io.ByteArrayOutputStream()
        val counting = CountingOutputStream(sink)
        counting.write(1)
        counting.write(byteArrayOf(1, 2, 3, 4), 1, 2)
        counting.write(byteArrayOf(9), 0, 0)
        assertEquals(3L, counting.bytesWritten)
        assertEquals(3, sink.size())
    }
}
