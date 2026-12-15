package com.yervant.kitsuneboot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationBudgetTest {

    private val mb = 1024L * 1024L

    private fun plan(
        cores: Int = 8,
        heapMb: Long = 256,
        nativeMb: Long = 4096,
        w: Int = 1080,
        h: Int = 2400,
        format: ImageFormat = ImageFormat.PNG,
        decoders: Int = 4
    ) = GenerationBudget.plan(cores, heapMb * mb, nativeMb * mb, w, h, format, decoders)

    @Test
    fun plentyOfMemory_usesAllCoresUpToCap() {
        assertEquals(8, plan(cores = 8).workerCount)
        assertEquals(GenerationBudget.MAX_WORKERS, plan(cores = 32, heapMb = 1024).workerCount)
    }

    @Test
    fun smallHeap_reducesWorkers() {
        val small = plan(heapMb = 64).workerCount
        val big = plan(heapMb = 512).workerCount
        assertTrue("small=$small big=$big", small < big)
        assertEquals(2, small)
    }

    @Test
    fun lowNativeMemory_reducesWorkers() {
        assertEquals(1, plan(nativeMb = 100).workerCount)
    }

    @Test
    fun hugeFrames_neverDropBelowOneWorker() {
        val p = plan(heapMb = 512, w = 8000, h = 8000)
        assertEquals(1, p.workerCount)
        assertEquals(1, p.channelCapacity)
    }

    @Test
    fun fewCores_stillUsesAtLeastTwoWhenMemoryAllows() {
        assertEquals(2, plan(cores = 1).workerCount)
    }

    @Test
    fun jpegNeverNeedsMoreMemoryThanPng() {
        val png = plan(heapMb = 128, format = ImageFormat.PNG).workerCount
        val jpeg = plan(heapMb = 128, format = ImageFormat.JPEG).workerCount
        assertTrue("png=$png jpeg=$jpeg", jpeg >= png)
    }

    @Test
    fun initialBuffer_isClamped() {
        val tiny = plan(w = 100, h = 100).initialBufferBytes
        val huge = plan(w = 8000, h = 8000).initialBufferBytes
        assertEquals(512 * 1024, tiny)
        assertEquals(8 * 1024 * 1024, huge)
    }

    @Test
    fun channelCapacity_matchesWorkers() {
        val p = plan()
        assertEquals(p.workerCount, p.channelCapacity)
    }
}
