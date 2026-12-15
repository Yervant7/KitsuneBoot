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
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BootAnimationViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(BootAnimationUiState())
    val uiState: StateFlow<BootAnimationUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null
    private var videoMetadataJob: Job? = null
    private var loopMetadataJob: Job? = null

    init {
        // Generation runs in GenerationManager (application scope); mirror its state into the UI.
        viewModelScope.launch {
            GenerationManager.instance.state.collect { applyGenerationState(it) }
        }
    }

    /** Removes cache leftovers of generations killed together with the process. */
    fun cleanStaleCache(context: Context) {
        val cacheDir = context.applicationContext.cacheDir
        viewModelScope.launch(Dispatchers.IO) { GenerationManager.cleanStaleCacheFiles(cacheDir) }
    }

    fun onVideoSelected(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        val fileName = getFileName(appContext, uri)
        _uiState.update {
            it.copy(
                videoUri = uri,
                videoName = fileName,
                errorMessage = null,
                successMessage = null
            )
        }

        videoMetadataJob?.cancel()
        videoMetadataJob = viewModelScope.launch(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val captureRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
                val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull()
                val durationMs = durationStr?.toLongOrNull() ?: 0L

                val detectedFps = when {
                    captureRate != null && captureRate > 0f -> captureRate
                    frameCount != null && durationMs > 0L -> (frameCount / (durationMs / 1000f))
                    else -> null
                }
                val fpsString = if (detectedFps != null && detectedFps > 0f) {
                    detectedFps.toInt().coerceIn(1, 120).toString()
                } else null

                _uiState.update { state ->
                    state.copy(
                        videoDurationMs = durationMs,
                        videoStartMs = 0L,
                        videoEndMs = durationMs,
                        splitPointMs = durationMs / 2,
                        detectedFps = detectedFps,
                        canvasWidth = width ?: state.canvasWidth,
                        canvasHeight = height ?: state.canvasHeight,
                        frameWidth = width ?: state.frameWidth,
                        frameHeight = height ?: state.frameHeight,
                        fps = fpsString ?: state.fps
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Ignore metadata extraction errors and keep defaults
            } finally {
                try {
                    retriever.release()
                } catch (e: Exception) {
                    // Ignore release errors
                }
            }
        }
    }

    fun onTrimRangeChanged(startMs: Long, endMs: Long) = _uiState.update {
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart)
        it.copy(
            videoStartMs = safeStart,
            videoEndMs = safeEnd,
            splitPointMs = if (safeStart <= safeEnd) it.splitPointMs.coerceIn(safeStart, safeEnd) else safeStart
        )
    }

    fun onRotationChanged(degrees: Int) = _uiState.update { it.copy(rotationDegrees = degrees) }
    
    fun onFrameScalePercentChanged(percent: Int) = _uiState.update { state ->
        val safePercent = percent.coerceIn(10, 100)
        val cW = state.canvasWidth.toIntOrNull() ?: 1080
        val cH = state.canvasHeight.toIntOrNull() ?: 2400
        val fW = ((cW * safePercent) / 100).coerceAtLeast(100)
        val fH = ((cH * safePercent) / 100).coerceAtLeast(100)
        state.copy(
            frameScalePercent = safePercent,
            frameWidth = fW.toString(),
            frameHeight = fH.toString()
        )
    }

    fun onCustomFrameResolutionChanged(enabled: Boolean) = _uiState.update { state ->
        if (!enabled) {
            val cW = state.canvasWidth.toIntOrNull() ?: 1080
            val cH = state.canvasHeight.toIntOrNull() ?: 2400
            val fW = ((cW * state.frameScalePercent) / 100).coerceAtLeast(100)
            val fH = ((cH * state.frameScalePercent) / 100).coerceAtLeast(100)
            state.copy(
                customFrameResolution = false,
                frameWidth = fW.toString(),
                frameHeight = fH.toString()
            )
        } else {
            state.copy(customFrameResolution = true)
        }
    }

    fun onSyncFrameResolutionChanged(enabled: Boolean) = _uiState.update { state ->
        if (enabled) {
            val cW = state.canvasWidth.toIntOrNull() ?: 1080
            val cH = state.canvasHeight.toIntOrNull() ?: 2400
            val fW = ((cW * state.frameScalePercent) / 100).coerceAtLeast(100)
            val fH = ((cH * state.frameScalePercent) / 100).coerceAtLeast(100)
            state.copy(syncFrameResolution = true, customFrameResolution = false, frameWidth = fW.toString(), frameHeight = fH.toString())
        } else {
            state.copy(syncFrameResolution = false, customFrameResolution = true)
        }
    }

    fun onCanvasWidthChanged(value: String) = _uiState.update { state ->
        if (!state.customFrameResolution) {
            val cW = value.toIntOrNull() ?: (state.canvasWidth.toIntOrNull() ?: 1080)
            val fW = ((cW * state.frameScalePercent) / 100).coerceAtLeast(100)
            state.copy(canvasWidth = value, frameWidth = fW.toString())
        } else {
            state.copy(canvasWidth = value)
        }
    }

    fun onCanvasHeightChanged(value: String) = _uiState.update { state ->
        if (!state.customFrameResolution) {
            val cH = value.toIntOrNull() ?: (state.canvasHeight.toIntOrNull() ?: 2400)
            val fH = ((cH * state.frameScalePercent) / 100).coerceAtLeast(100)
            state.copy(canvasHeight = value, frameHeight = fH.toString())
        } else {
            state.copy(canvasHeight = value)
        }
    }

    fun onFrameWidthChanged(value: String) = _uiState.update { it.copy(frameWidth = value) }
    fun onFrameHeightChanged(value: String) = _uiState.update { it.copy(frameHeight = value) }
    fun onFpsChanged(value: String) = _uiState.update { state ->
        val fpsInt = value.toIntOrNull()?.coerceIn(1, 120)
        val newPauseCount = if (fpsInt != null && state.part0PauseSeconds > 0f) {
            (state.part0PauseSeconds * fpsInt).toInt().toString()
        } else {
            state.part0PauseCount
        }
        state.copy(fps = value, part0PauseCount = newPauseCount)
    }
    fun onLoopCountChanged(value: String) = _uiState.update { it.copy(loopCount = value) }
    fun onPauseCountChanged(value: String) = _uiState.update { it.copy(pauseCount = value) }
    fun onPartTypeChanged(value: Char) = _uiState.update { it.copy(partType = value) }
    fun onScalingModeChanged(value: ScalingMode) = _uiState.update { it.copy(scalingMode = value) }
    fun onImageFormatChanged(value: ImageFormat) = _uiState.update { it.copy(imageFormat = value) }
    fun onJpegQualityChanged(value: String) = _uiState.update { it.copy(jpegQuality = value) }
    fun onBackgroundColorChanged(value: Color) = _uiState.update { it.copy(backgroundColor = value, customHexColor = "") }
    fun onCustomHexColorChanged(value: String) = _uiState.update { it.copy(customHexColor = value) }

    fun onMultiPartModeChanged(enabled: Boolean) = _uiState.update { it.copy(multiPartMode = enabled) }
    fun onMultiPartSourceModeChanged(mode: MultiPartSourceMode) = _uiState.update { it.copy(multiPartSourceMode = mode) }
    fun onSplitPointChanged(value: Long) = _uiState.update { it.copy(splitPointMs = value) }
    fun onPart0LoopChanged(value: String) = _uiState.update { it.copy(part0LoopCount = value) }
    fun onPart0PauseChanged(value: String) = _uiState.update { state ->
        val frames = value.toIntOrNull() ?: 0
        val fpsInt = state.fps.toIntOrNull()?.coerceIn(1, 120) ?: 30
        val sec = frames.toFloat() / fpsInt.toFloat()
        state.copy(part0PauseCount = value, part0PauseSeconds = sec)
    }
    fun onPart0PauseSecondsChanged(seconds: Float) = _uiState.update { state ->
        val safeSec = seconds.coerceAtLeast(0f)
        val targetFps = state.fps.toIntOrNull()?.coerceIn(1, 120) ?: 30
        val pauseFrames = (safeSec * targetFps).toInt()
        state.copy(part0PauseSeconds = safeSec, part0PauseCount = pauseFrames.toString())
    }
    fun onPart1LoopChanged(value: String) = _uiState.update { it.copy(part1LoopCount = value) }
    fun onPart1PauseChanged(value: String) = _uiState.update { it.copy(part1PauseCount = value) }
    fun onPingPongEnabledChanged(enabled: Boolean) = _uiState.update { it.copy(isPingPongEnabled = enabled) }
    fun onCrossfadeEnabledChanged(enabled: Boolean) = _uiState.update { it.copy(isCrossfadeEnabled = enabled) }
    fun onCrossfadeFramesChanged(frames: Int) = _uiState.update { it.copy(crossfadeFrames = frames.coerceIn(2, 30)) }

    fun onLoopVideoSelected(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        val fileName = getFileName(appContext, uri)
        _uiState.update {
            it.copy(
                loopVideoUri = uri,
                loopVideoName = fileName,
                errorMessage = null,
                successMessage = null
            )
        }

        loopMetadataJob?.cancel()
        loopMetadataJob = viewModelScope.launch(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val captureRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
                val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull()
                val durationMs = durationStr?.toLongOrNull() ?: 0L

                val detectedFps = when {
                    captureRate != null && captureRate > 0f -> captureRate
                    frameCount != null && durationMs > 0L -> (frameCount / (durationMs / 1000f))
                    else -> null
                }

                _uiState.update { state ->
                    state.copy(
                        loopVideoDurationMs = durationMs,
                        loopVideoStartMs = 0L,
                        loopVideoEndMs = durationMs,
                        loopDetectedFps = detectedFps
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            } finally {
                try {
                    retriever.release()
                } catch (ignored: Exception) {}
            }
        }
    }

    fun onLoopTrimRangeChanged(startMs: Long, endMs: Long) = _uiState.update {
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart)
        it.copy(
            loopVideoStartMs = safeStart,
            loopVideoEndMs = safeEnd
        )
    }

    fun onLoopRotationChanged(degrees: Int) = _uiState.update { it.copy(loopRotationDegrees = degrees) }

    fun onExportAsMagiskModuleChanged(enabled: Boolean) = _uiState.update { it.copy(exportAsMagiskModule = enabled) }
    fun onMagiskModuleNameChanged(value: String) = _uiState.update { it.copy(magiskModuleName = value) }
    fun onMagiskModuleAuthorChanged(value: String) = _uiState.update { it.copy(magiskModuleAuthor = value) }

    fun applyPreset(preset: ResolutionPreset) {
        _uiState.update { state ->
            val fW = if (!state.customFrameResolution) ((preset.width * state.frameScalePercent) / 100).coerceAtLeast(100) else preset.width
            val fH = if (!state.customFrameResolution) ((preset.height * state.frameScalePercent) / 100).coerceAtLeast(100) else preset.height
            state.copy(
                canvasWidth = preset.width.toString(),
                canvasHeight = preset.height.toString(),
                frameWidth = fW.toString(),
                frameHeight = fH.toString()
            )
        }
    }

    fun onDetectDeviceResolution(width: Int, height: Int) {
        _uiState.update { state ->
            val fW = if (!state.customFrameResolution) ((width * state.frameScalePercent) / 100).coerceAtLeast(100) else width
            val fH = if (!state.customFrameResolution) ((height * state.frameScalePercent) / 100).coerceAtLeast(100) else height
            state.copy(
                canvasWidth = width.toString(),
                canvasHeight = height.toString(),
                frameWidth = fW.toString(),
                frameHeight = fH.toString()
            )
        }
    }

    fun openPreview(context: Context) {
        val appContext = context.applicationContext
        val currentState = _uiState.value
        val uri = currentState.videoUri ?: return

        _uiState.update { it.copy(isPreviewDialogOpen = true, isPreviewLoading = true) }

        previewJob?.cancel()
        previewJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                if (currentState.multiPartMode) {
                    val isDual = currentState.multiPartSourceMode == MultiPartSourceMode.DUAL_VIDEO
                    val p0Uri = uri
                    val p0Start = currentState.videoStartMs
                    val p0End = if (isDual) currentState.videoEndMs else currentState.splitPointMs
                    val p0Rot = currentState.rotationDegrees

                    val p1Uri = if (isDual) (currentState.loopVideoUri ?: uri) else uri
                    val p1Start = if (isDual) currentState.loopVideoStartMs else currentState.splitPointMs
                    val p1End = if (isDual) currentState.loopVideoEndMs else currentState.videoEndMs
                    val p1Rot = if (isDual) currentState.loopRotationDegrees else currentState.rotationDegrees

                    val (p0Frames, p1Frames) = BootAnimationGenerator.extractMultiPartPreviewFrames(
                        context = appContext,
                        part0Uri = p0Uri,
                        part0StartMs = p0Start,
                        part0EndMs = p0End,
                        part0Rotation = p0Rot,
                        part1Uri = p1Uri,
                        part1StartMs = p1Start,
                        part1EndMs = p1End,
                        part1Rotation = p1Rot,
                        isPingPongEnabled = currentState.isPingPongEnabled,
                        targetWidth = 360,
                        targetHeight = 640,
                        scalingMode = currentState.scalingMode,
                        backgroundColor = currentState.effectiveColor.toArgb(),
                        sampleCountPerPart = 12
                    )
                    _uiState.update {
                        it.copy(
                            isPreviewLoading = false,
                            previewBitmaps = p0Frames + p1Frames,
                            part0PreviewBitmaps = p0Frames,
                            part1PreviewBitmaps = p1Frames
                        )
                    }
                } else {
                    val frames = BootAnimationGenerator.extractPreviewFrames(
                        context = appContext,
                        videoUri = uri,
                        targetWidth = 360,
                        targetHeight = 640,
                        scalingMode = currentState.scalingMode,
                        backgroundColor = currentState.effectiveColor.toArgb(),
                        startMs = currentState.videoStartMs,
                        endMs = currentState.videoEndMs,
                        rotationDegrees = currentState.rotationDegrees,
                        sampleCount = 16
                    )
                    _uiState.update {
                        it.copy(
                            isPreviewLoading = false,
                            previewBitmaps = frames,
                            part0PreviewBitmaps = emptyList(),
                            part1PreviewBitmaps = emptyList()
                        )
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isPreviewLoading = false,
                        previewBitmaps = emptyList(),
                        part0PreviewBitmaps = emptyList(),
                        part1PreviewBitmaps = emptyList(),
                        errorMessage = "Failed to load preview frames: ${e.message}"
                    )
                }
            }
        }
    }

    fun closePreview() {
        previewJob?.cancel()
        previewJob = null
        _uiState.update {
            it.copy(
                isPreviewDialogOpen = false,
                isPreviewLoading = false,
                previewBitmaps = emptyList(),
                part0PreviewBitmaps = emptyList(),
                part1PreviewBitmaps = emptyList()
            )
        }
    }

    fun inspectZip(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = BootAnimationParser.parseFromUri(appContext, uri)
                _uiState.update {
                    it.copy(
                        isInspectDialogOpen = true,
                        inspectionResult = info,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(errorMessage = "Could not parse bootanimation.zip: ${e.message}")
                }
            }
        }
    }

    fun closeInspectDialog() {
        _uiState.update { it.copy(isInspectDialogOpen = false, inspectionResult = null) }
    }

    fun applyInspectionToState(info: BootAnimationInfo) {
        _uiState.update {
            it.copy(
                canvasWidth = info.width.toString(),
                canvasHeight = info.height.toString(),
                frameWidth = info.width.toString(),
                frameHeight = info.height.toString(),
                fps = info.fps.toString(),
                isInspectDialogOpen = false
            )
        }
    }

    fun startGeneration(context: Context, outputUri: Uri) {
        val appContext = context.applicationContext
        val request = _uiState.value.toGenerationRequest(outputUri) ?: return

        // The work is owned by GenerationManager (application scope) so it survives this ViewModel.
        if (!GenerationManager.instance.start(appContext, request)) return
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }

        try {
            ContextCompat.startForegroundService(appContext, Intent(appContext, GenerationService::class.java))
        } catch (e: Exception) {
            // Could not promote to foreground (e.g. background-start restrictions). The generation
            // still runs while the process is alive, so just carry on.
        }
    }

    /** Mirrors the manager's state into the UI state fields the screens already observe. */
    private fun applyGenerationState(state: GenerationState) {
        when (state) {
            GenerationState.Idle -> _uiState.update {
                if (it.isGenerating) it.copy(isGenerating = false) else it
            }
            is GenerationState.Running -> _uiState.update {
                it.copy(
                    isGenerating = true,
                    progressStep = state.step,
                    progressValue = state.progress
                )
            }
            is GenerationState.Finished -> {
                val sizeMb = state.sizeBytes / (1024f * 1024f)
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        successMessage = if (state.isMagisk) "Magisk Module created successfully!" else "bootanimation.zip created successfully!",
                        showOomWarningDialog = state.sizeBytes > BootAnimationUiState.OOM_THRESHOLD_BYTES,
                        generatedFileSizeMb = sizeMb
                    )
                }
                GenerationManager.instance.consumeResult()
            }
            is GenerationState.Failed -> {
                _uiState.update { it.copy(isGenerating = false, errorMessage = state.message) }
                GenerationManager.instance.consumeResult()
            }
        }
    }

    fun dismissOomWarningDialog() {
        _uiState.update { it.copy(showOomWarningDialog = false) }
    }

    fun cancelGeneration() {
        GenerationManager.instance.cancel()
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearSuccessMessage() {
        _uiState.update { it.copy(successMessage = null) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    private fun getFileName(context: Context, uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index != -1) {
                            result = cursor.getString(index)
                        }
                    }
                }
            } catch (e: Exception) {
                // Ignore cursor query failure
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        return result ?: "video_file"
    }
}
