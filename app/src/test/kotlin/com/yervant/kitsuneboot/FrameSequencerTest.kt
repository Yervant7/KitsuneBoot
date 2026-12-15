package com.yervant.kitsuneboot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSequencerTest {

    private val dropped = mutableListOf<String>()
    private val sequencer = FrameSequencer<String> { dropped.add(it) }

    @Test
    fun inOrderFrames_areReleasedImmediately() {
        assertEquals(listOf("a"), sequencer.offer(0, "a"))
        assertEquals(listOf("b"), sequencer.offer(1, "b"))
    }

    @Test
    fun shuffledFrames_comeOutInAscendingOrder() {
        val out = mutableListOf<String>()
        for (i in listOf(3, 1, 0, 2, 5, 4)) out += sequencer.offer(i, "f$i")
        assertEquals((0..5).map { "f$it" }, out)
        assertTrue(dropped.isEmpty())
    }

    @Test
    fun gap_keepsLaterFramesPendingUntilFilled() {
        assertEquals(emptyList<String>(), sequencer.offer(1, "f1"))
        assertEquals(emptyList<String>(), sequencer.offer(2, "f2"))
        assertEquals(listOf("f0", "f1", "f2"), sequencer.offer(0, "f0"))
    }

    @Test
    fun alreadyWrittenIndex_isDroppedAsDuplicate() {
        sequencer.offer(0, "f0")
        assertEquals(emptyList<String>(), sequencer.offer(0, "dup"))
        assertEquals(listOf("dup"), dropped)
    }

    @Test
    fun duplicatePendingIndex_isDropped() {
        sequencer.offer(2, "first")
        sequencer.offer(2, "second")
        assertEquals(listOf("second"), dropped)
        assertEquals(listOf("first"), sequencer.drain())
    }

    @Test
    fun drain_returnsAndClearsPendingFrames() {
        sequencer.offer(5, "f5")
        sequencer.offer(7, "f7")
        assertEquals(setOf("f5", "f7"), sequencer.drain().toSet())
        assertTrue(sequencer.drain().isEmpty())
    }
}
