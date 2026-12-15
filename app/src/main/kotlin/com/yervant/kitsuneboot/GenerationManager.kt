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

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal sealed interface GenerationState {
    data object Idle : GenerationState
    data class Running(val step: String, val progress: Float) : GenerationState
    data class Finished(val isMagisk: Boolean, val sizeBytes: Long) : GenerationState
    data class Failed(val message: String) : GenerationState
}

/**
 * Owns the (single) running generation. It lives at application scope, so the work survives the
 * Activity/ViewModel being destroyed; [GenerationService] keeps the process alive meanwhile.
 */
internal class GenerationManager(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val _state = MutableStateFlow<GenerationState>(GenerationState.Idle)
    val state: StateFlow<GenerationState> = _state.asStateFlow()

    private var job: Job? = null

    // Progress throttling: avoid one state emission (and recomposition) per frame.
    private var lastPercent = -1
    private var lastStepShape = ""

    /** Starts [request]. Returns false when a generation is already running. */
    @Synchronized
    fun start(context: Context, request: GenerationRequest): Boolean = start(request.toJob(context))

    @Synchronized
    fun start(generationJob: GenerationJob): Boolean {
        if (job?.isActive == true || _state.value is GenerationState.Running) return false
        _state.value = GenerationState.Running("Starting...", 0f)
        job = scope.launch { run(generationJob) }
        return true
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
        job = null
        if (_state.value is GenerationState.Running) _state.value = GenerationState.Idle
    }

    /** Acknowledges a [GenerationState.Finished] / [GenerationState.Failed] result. */
    fun consumeResult() {
        val current = _state.value
        if (current is GenerationState.Finished || current is GenerationState.Failed) {
            _state.value = GenerationState.Idle
        }
    }

    internal fun isRunning(): Boolean = _state.value is GenerationState.Running

    /** Orchestration core; internal so tests can drive it directly. */
    internal suspend fun run(generationJob: GenerationJob) {
        lastPercent = -1
        lastStepShape = ""
        var success = false
        try {
            _state.value = GenerationState.Running("Starting...", 0f)
            val onProgress: (String, Float) -> Unit = { step, progress -> report(step, progress) }

            // Fail fast: a destination that cannot be opened must never end up as "success".
            val destination = generationJob.openOutput()
                ?: throw IOException("Could not open the destination file for writing.")

            val magisk = generationJob.magisk
            val bytes: Long = destination.use { out ->
                if (magisk != null) {
                    val temp = generationJob.newTempFile()
                    try {
                        val generated = FileOutputStream(temp).use { tempOut ->
                            generationJob.generate(tempOut, onProgress)
                        }
                        _state.value = GenerationState.Running("Packaging Magisk Module...", 0.95f)
                        MagiskModuleGenerator.createModule(
                            bootAnimFile = temp,
                            moduleName = magisk.moduleName,
                            moduleAuthor = magisk.moduleAuthor,
                            outputStream = out
                        )
                        generated
                    } finally {
                        temp.delete()
                    }
                } else {
                    generationJob.generate(out, onProgress)
                }
            }

            success = true
            _state.value = GenerationState.Finished(isMagisk = magisk != null, sizeBytes = bytes)
        } catch (e: CancellationException) {
            _state.value = GenerationState.Idle
            throw e
        } catch (e: InterruptedException) {
            _state.value = GenerationState.Idle
        } catch (e: Exception) {
            _state.value = GenerationState.Failed(e.message ?: "An unexpected error occurred.")
        } finally {
            if (!success) {
                withContext(NonCancellable) {
                    try {
                        generationJob.deleteOutput()
                    } catch (ignored: Exception) {
                        // Ignore cleanup errors
                    }
                }
            }
        }
    }

    @Synchronized
    private fun report(step: String, progress: Float) {
        val percent = (progress * 100).toInt()
        val shape = step.filterNot { it.isDigit() }
        if (percent == lastPercent && shape == lastStepShape) return
        lastPercent = percent
        lastStepShape = shape
        _state.value = GenerationState.Running(step, progress)
    }

    companion object {
        const val TEMP_ZIP_PREFIX = "temp_bootanimation_"
        private const val BOUNCE_DIR_PREFIX = "bounce_"

        val instance: GenerationManager by lazy { GenerationManager() }

        /** Set by the Activity; used to avoid a result notification while the user is looking at the app. */
        @Volatile
        var appInForeground: Boolean = false

        /** Removes leftovers of generations that were killed with the process. */
        fun cleanStaleCacheFiles(cacheDir: File) {
            if (instance.isRunning()) return
            cacheDir.listFiles()?.forEach { file ->
                val stale = (file.isDirectory && file.name.startsWith(BOUNCE_DIR_PREFIX)) ||
                    (file.isFile && file.name.startsWith(TEMP_ZIP_PREFIX))
                if (stale) {
                    try { file.deleteRecursively() } catch (ignored: Exception) {}
                }
            }
        }
    }
}
