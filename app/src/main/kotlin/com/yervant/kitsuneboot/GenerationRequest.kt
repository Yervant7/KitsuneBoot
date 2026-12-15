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
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.io.OutputStream

/** Immutable snapshot of everything needed to generate an animation, independent of the UI state. */
internal data class GenerationRequest(
    val videoUri: Uri,
    val outputUri: Uri,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    val fps: Int,
    val scalingMode: ScalingMode,
    val backgroundColor: Int,
    val loopCount: Int,
    val pauseCount: Int,
    val partType: Char,
    val imageFormat: ImageFormat,
    val jpegQuality: Int,
    val startMs: Long,
    val endMs: Long,
    val rotationDegrees: Int,
    val multiPartMode: Boolean,
    val multiPartSourceMode: MultiPartSourceMode,
    val loopVideoUri: Uri?,
    val loopStartMs: Long,
    val loopEndMs: Long,
    val loopRotationDegrees: Int,
    val isPingPongEnabled: Boolean,
    val isCrossfadeEnabled: Boolean,
    val crossfadeFrames: Int,
    val splitPointMs: Long,
    val part0LoopCount: Int,
    val part0PauseCount: Int,
    val part1LoopCount: Int,
    val part1PauseCount: Int,
    val exportAsMagiskModule: Boolean,
    val magiskModuleName: String,
    val magiskModuleAuthor: String
)

/** Returns null when no video has been selected yet. */
internal fun BootAnimationUiState.toGenerationRequest(outputUri: Uri): GenerationRequest? {
    val video = videoUri ?: return null
    return GenerationRequest(
        videoUri = video,
        outputUri = outputUri,
        canvasWidth = canvasWidth.toIntOrNull() ?: 1080,
        canvasHeight = canvasHeight.toIntOrNull() ?: 2400,
        frameWidth = frameWidth.toIntOrNull() ?: 1080,
        frameHeight = frameHeight.toIntOrNull() ?: 2400,
        fps = fps.toIntOrNull() ?: 30,
        scalingMode = scalingMode,
        backgroundColor = effectiveColor.toArgb(),
        loopCount = loopCount.toIntOrNull() ?: 0,
        pauseCount = pauseCount.toIntOrNull() ?: 0,
        partType = partType,
        imageFormat = imageFormat,
        jpegQuality = jpegQuality.toIntOrNull() ?: 90,
        startMs = videoStartMs,
        endMs = videoEndMs,
        rotationDegrees = rotationDegrees,
        multiPartMode = multiPartMode,
        multiPartSourceMode = multiPartSourceMode,
        loopVideoUri = loopVideoUri,
        loopStartMs = loopVideoStartMs,
        loopEndMs = loopVideoEndMs,
        loopRotationDegrees = loopRotationDegrees,
        isPingPongEnabled = isPingPongEnabled,
        isCrossfadeEnabled = isCrossfadeEnabled,
        crossfadeFrames = crossfadeFrames,
        splitPointMs = splitPointMs,
        part0LoopCount = part0LoopCount.toIntOrNull() ?: 1,
        part0PauseCount = part0PauseCount.toIntOrNull() ?: 0,
        part1LoopCount = part1LoopCount.toIntOrNull() ?: 0,
        part1PauseCount = part1PauseCount.toIntOrNull() ?: 0,
        exportAsMagiskModule = exportAsMagiskModule,
        magiskModuleName = magiskModuleName,
        magiskModuleAuthor = magiskModuleAuthor
    )
}

/** Magisk packaging options; null in a [GenerationJob] means a plain bootanimation.zip. */
internal data class MagiskSpec(val moduleName: String, val moduleAuthor: String)

/**
 * The side effects of one generation, expressed as functions so the orchestration in
 * [GenerationManager] can be unit-tested without Android.
 */
internal class GenerationJob(
    val magisk: MagiskSpec?,
    /** Opens the destination. May return null (e.g. a document provider that refuses). */
    val openOutput: () -> OutputStream?,
    /** Removes a partially written destination. */
    val deleteOutput: () -> Unit,
    val newTempFile: () -> File,
    /** Writes the bootanimation.zip into the stream and returns the number of bytes written. */
    val generate: suspend (OutputStream, (String, Float) -> Unit) -> Long
)

internal fun GenerationRequest.toJob(context: Context): GenerationJob {
    val appContext = context.applicationContext
    val request = this
    return GenerationJob(
        magisk = if (exportAsMagiskModule) MagiskSpec(magiskModuleName, magiskModuleAuthor) else null,
        openOutput = { appContext.contentResolver.openOutputStream(request.outputUri) },
        deleteOutput = { DocumentsContract.deleteDocument(appContext.contentResolver, request.outputUri) },
        newTempFile = { File(appContext.cacheDir, "${GenerationManager.TEMP_ZIP_PREFIX}${System.currentTimeMillis()}.zip") },
        generate = { out, onProgress ->
            BootAnimationGenerator.generate(
                context = appContext,
                videoUri = request.videoUri,
                canvasWidth = request.canvasWidth,
                canvasHeight = request.canvasHeight,
                frameWidth = request.frameWidth,
                frameHeight = request.frameHeight,
                targetFps = request.fps,
                scalingMode = request.scalingMode,
                backgroundColor = request.backgroundColor,
                loopCount = request.loopCount,
                pauseCount = request.pauseCount,
                partType = request.partType,
                imageFormat = request.imageFormat,
                jpegQuality = request.jpegQuality,
                startMs = request.startMs,
                endMs = request.endMs,
                rotationDegrees = request.rotationDegrees,
                multiPartMode = request.multiPartMode,
                multiPartSourceMode = request.multiPartSourceMode,
                loopVideoUri = request.loopVideoUri,
                loopStartMs = request.loopStartMs,
                loopEndMs = request.loopEndMs,
                loopRotationDegrees = request.loopRotationDegrees,
                isPingPongEnabled = request.isPingPongEnabled,
                isCrossfadeEnabled = request.isCrossfadeEnabled,
                crossfadeFrames = request.crossfadeFrames,
                splitPointMs = request.splitPointMs,
                part0LoopCount = request.part0LoopCount,
                part0PauseCount = request.part0PauseCount,
                part1LoopCount = request.part1LoopCount,
                part1PauseCount = request.part1PauseCount,
                outputStream = out,
                onProgress = onProgress
            )
        }
    )
}
