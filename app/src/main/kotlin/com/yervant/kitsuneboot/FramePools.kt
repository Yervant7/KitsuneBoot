/*
 * Kitsune Boot - Boot Animation Maker for Android
 * Copyright (C) 2026 Yervant
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.yervant.kitsuneboot

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue

class BitmapPool(
    val width: Int,
    val height: Int,
    val config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    maxPoolSize: Int = 16
) {
    private val pool = ArrayBlockingQueue<Bitmap>(maxPoolSize)

    fun acquire(): Bitmap {
        return pool.poll() ?: createBitmap(width, height, config)
    }

    fun release(bitmap: Bitmap) {
        if (!bitmap.isRecycled && bitmap.width == width && bitmap.height == height && bitmap.config == config) {
            if (!pool.offer(bitmap)) {
                bitmap.recycle()
            }
        } else if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    fun clear() {
        while (true) {
            val bmp = pool.poll() ?: break
            if (!bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }
}

class ByteArrayPool(
    val bufferSize: Int,
    maxPoolSize: Int = 16
) {
    private val pool = ArrayBlockingQueue<ByteArray>(maxPoolSize)

    fun acquire(): ByteArray {
        return pool.poll() ?: ByteArray(bufferSize)
    }

    fun release(buffer: ByteArray) {
        if (buffer.size >= bufferSize) {
            pool.offer(buffer)
        }
    }
}

class PooledByteArrayOutputStream(
    private val pool: ByteArrayPool
) : OutputStream() {
    var buffer: ByteArray = pool.acquire()
        private set
    var count: Int = 0
        private set

    override fun write(b: Int) {
        ensureCapacity(count + 1)
        buffer[count++] = b.toByte()
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len <= 0) return
        ensureCapacity(count + len)
        System.arraycopy(b, off, buffer, count, len)
        count += len
    }

    private fun ensureCapacity(minCapacity: Int) {
        if (minCapacity > buffer.size) {
            val newSize = maxOf(buffer.size * 2, minCapacity)
            val newBuffer = ByteArray(newSize)
            System.arraycopy(buffer, 0, newBuffer, 0, count)
            buffer = newBuffer
        }
    }

    fun reset() {
        count = 0
    }

    fun detachBufferAndReset(): Pair<ByteArray, Int> {
        val currentBuf = buffer
        val currentCount = count
        buffer = pool.acquire()
        count = 0
        return Pair(currentBuf, currentCount)
    }

    fun release() {
        pool.release(buffer)
    }
}

class CountingOutputStream(private val target: OutputStream) : OutputStream() {
    var bytesWritten: Long = 0L
        private set

    override fun write(b: Int) {
        target.write(b)
        bytesWritten++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len > 0) {
            target.write(b, off, len)
            bytesWritten += len
        }
    }

    override fun flush() = target.flush()
    override fun close() = target.close()
}
