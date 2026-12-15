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

/**
 * Sizes the generation pipeline (workers, channel capacities, buffer sizes) from the memory
 * actually available, so large frames on low-memory devices do not end in an OutOfMemoryError.
 *
 * Pure function: no Android dependencies, unit-testable on the JVM.
 */
internal object GenerationBudget {
    const val MAX_WORKERS = 8

    private const val KB = 1024L
    private const val MB = 1024L * 1024L

    data class Plan(
        val workerCount: Int,
        val channelCapacity: Int,
        val initialBufferBytes: Int
    )

    /**
     * @param maxHeapBytes Java heap limit (`Runtime.maxMemory()`); bounds the compressed frame buffers.
     * @param availNativeBytes available system memory; bounds the raw ARGB_8888 bitmaps (native memory).
     */
    fun plan(
        cores: Int,
        maxHeapBytes: Long,
        availNativeBytes: Long,
        frameWidth: Int,
        frameHeight: Int,
        format: ImageFormat,
        decoderCount: Int
    ): Plan {
        val pixels = frameWidth.toLong() * frameHeight.toLong()
        val bitmapBytes = pixels * 4L

        val initialBuffer = (if (format == ImageFormat.PNG) pixels / 2 else pixels / 8)
            .coerceIn(512 * KB, 8 * MB)

        // Worst case for one compressed-frame buffer after the pooled stream doubled its capacity.
        val bufferSlot = if (format == ImageFormat.PNG) pixels * 2 else pixels / 2
        // Per worker: one frame in the compressed channel, one being written and one in the pool.
        val heapPerWorker = (3 * bufferSlot).coerceAtLeast(1L)
        // Per worker: one bitmap in the raw channel, one being compressed and one in the pool.
        val nativePerWorker = (3 * bitmapBytes).coerceAtLeast(1L)

        val heapBudget = (maxHeapBytes * 0.5).toLong()
        // Decoders keep a bitmap in flight plus a direct pixel buffer each.
        val nativeBudget = (availNativeBytes * 0.25).toLong() - decoderCount * 2L * bitmapBytes

        val byHeap = (heapBudget / heapPerWorker).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val byNative = (nativeBudget / nativePerWorker).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val byCores = cores.coerceIn(2, MAX_WORKERS)

        val workers = minOf(byHeap, byNative, byCores).coerceAtLeast(1)
        return Plan(
            workerCount = workers,
            channelCapacity = workers,
            initialBufferBytes = initialBuffer.toInt()
        )
    }
}
