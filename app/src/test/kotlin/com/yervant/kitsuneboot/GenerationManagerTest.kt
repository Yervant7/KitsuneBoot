package com.yervant.kitsuneboot

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipInputStream

class GenerationManagerTest {

    private class Fixture(
        val output: ByteArrayOutputStream? = ByteArrayOutputStream(),
        magisk: MagiskSpec? = null,
        generate: suspend (OutputStream, (String, Float) -> Unit) -> Long = { out, _ ->
            out.write(byteArrayOf(1, 2, 3))
            3L
        }
    ) {
        var deleted = false
        val temps = mutableListOf<File>()
        val job = GenerationJob(
            magisk = magisk,
            openOutput = { output },
            deleteOutput = { deleted = true },
            newTempFile = { File.createTempFile("kb_test", ".zip").also { temps += it } },
            generate = generate
        )
    }

    private fun manager() = GenerationManager(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Test
    fun success_producesFinishedAndKeepsOutput() = runBlocking {
        val fixture = Fixture()
        val manager = manager()

        manager.run(fixture.job)

        assertEquals(GenerationState.Finished(isMagisk = false, sizeBytes = 3L), manager.state.value)
        assertFalse(fixture.deleted)
        assertEquals(3, fixture.output!!.size())
    }

    @Test
    fun nullOutputStream_failsInsteadOfReportingSuccess() = runBlocking {
        var generateCalled = false
        val fixture = Fixture(output = null, generate = { _, _ -> generateCalled = true; 0L })
        val manager = manager()

        manager.run(fixture.job)

        assertTrue(manager.state.value is GenerationState.Failed)
        assertFalse("generation must not start without a destination", generateCalled)
        assertTrue(fixture.deleted)
    }

    @Test
    fun generatorException_producesFailedAndDeletesOutput() = runBlocking {
        val fixture = Fixture(generate = { _, _ -> throw IllegalArgumentException("boom") })
        val manager = manager()

        manager.run(fixture.job)

        assertEquals(GenerationState.Failed("boom"), manager.state.value)
        assertTrue(fixture.deleted)
    }

    @Test
    fun magiskExport_packagesModuleAndCleansTempFile() = runBlocking {
        val fixture = Fixture(magisk = MagiskSpec("My Module", "Me"))
        val manager = manager()

        manager.run(fixture.job)

        assertEquals(GenerationState.Finished(isMagisk = true, sizeBytes = 3L), manager.state.value)
        val names = mutableListOf<String>()
        ZipInputStream(fixture.output!!.toByteArray().inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                names += entry.name
                entry = zip.nextEntry
            }
        }
        assertTrue(names.containsAll(listOf("module.prop", "customize.sh", "bootanimation.zip")))
        assertTrue(fixture.temps.all { !it.exists() })
    }

    @Test
    fun magiskExport_failureStillCleansTempFile() = runBlocking {
        val fixture = Fixture(
            magisk = MagiskSpec("M", "A"),
            generate = { _, _ -> throw IllegalStateException("fail") }
        )
        val manager = manager()

        manager.run(fixture.job)

        assertTrue(manager.state.value is GenerationState.Failed)
        assertTrue(fixture.temps.all { !it.exists() })
    }

    @Test
    fun cancel_resetsToIdleAndDeletesOutput() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val fixture = Fixture(generate = { _, _ ->
            started.complete(Unit)
            kotlinx.coroutines.awaitCancellation()
        })
        val manager = manager()

        val running = launch(Dispatchers.Default) { manager.run(fixture.job) }
        withTimeout(5_000) { started.await() }
        running.cancelAndJoin()

        assertEquals(GenerationState.Idle, manager.state.value)
        assertTrue(fixture.deleted)
    }

    @Test
    fun start_rejectsSecondGenerationWhileRunning() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val first = Fixture(generate = { _, _ -> release.await(); 1L })
        val second = Fixture()
        val manager = manager()

        assertTrue(manager.start(first.job))
        assertFalse(manager.start(second.job))

        release.complete(Unit)
        withTimeout(5_000) {
            while (manager.state.value !is GenerationState.Finished) kotlinx.coroutines.delay(10)
        }
    }

    @Test
    fun consumeResult_returnsToIdle() = runBlocking {
        val manager = manager()
        manager.run(Fixture().job)

        manager.consumeResult()

        assertEquals(GenerationState.Idle, manager.state.value)
    }

    @Test
    fun progress_isThrottledToPercentChanges() = runBlocking {
        val seen = mutableListOf<GenerationState>()
        val fixture = Fixture(generate = { _, onProgress ->
            repeat(1000) { onProgress("Frame $it", 0.5f) }
            1L
        })
        val manager = manager()
        val collector = launch(Dispatchers.Unconfined) { manager.state.collect { seen += it } }

        manager.run(fixture.job)
        collector.cancelAndJoin()

        val progressEvents = seen.filterIsInstance<GenerationState.Running>().filter { it.progress == 0.5f }
        assertEquals(1, progressEvents.size)
    }
}
