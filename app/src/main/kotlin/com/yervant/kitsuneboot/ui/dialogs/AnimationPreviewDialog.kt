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

package com.yervant.kitsuneboot.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.yervant.kitsuneboot.*
import com.yervant.kitsuneboot.R
import com.yervant.kitsuneboot.ui.components.*
import com.yervant.kitsuneboot.ui.components.ControlledSlider
import com.yervant.kitsuneboot.ui.icons.PauseIcon
import com.yervant.kitsuneboot.ui.icons.SkipNextIcon
import com.yervant.kitsuneboot.ui.icons.SkipPreviousIcon
import kotlinx.coroutines.delay

@Composable
internal fun AnimationPreviewDialog(
    uiState: BootAnimationUiState,
    onDismiss: () -> Unit
) {
    val isMultiPart = uiState.multiPartMode &&
            uiState.part0PreviewBitmaps.isNotEmpty() &&
            uiState.part1PreviewBitmaps.isNotEmpty()

    var currentPart by remember { mutableIntStateOf(0) }
    var currentFrameIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }

    val currentFrames = if (isMultiPart) {
        if (currentPart == 0) uiState.part0PreviewBitmaps else uiState.part1PreviewBitmaps
    } else {
        uiState.previewBitmaps
    }

    LaunchedEffect(
        isMultiPart,
        uiState.part0PreviewBitmaps,
        uiState.part1PreviewBitmaps,
        uiState.previewBitmaps,
        isPlaying,
        currentPart
    ) {
        if (!isPlaying) return@LaunchedEffect
        val fps = uiState.fps.toIntOrNull()?.coerceIn(1, 60) ?: 30
        val frameDelayMs = (1000L / fps).coerceAtLeast(16L)

        while (isPlaying) {
            if (isMultiPart) {
                if (currentPart == 0) {
                    val p0Frames = uiState.part0PreviewBitmaps
                    if (p0Frames.isEmpty()) break
                    if (currentFrameIndex < p0Frames.size - 1) {
                        delay(frameDelayMs)
                        currentFrameIndex++
                    } else {
                        // Hold pause on last frame of part0
                        val pauseMs = (uiState.part0PauseSeconds * 1000L).toLong()
                        if (pauseMs > 0L) {
                            delay(pauseMs)
                        } else {
                            delay(frameDelayMs)
                        }
                        currentPart = 1
                        currentFrameIndex = 0
                    }
                } else {
                    val p1Frames = uiState.part1PreviewBitmaps
                    if (p1Frames.isEmpty()) break
                    delay(frameDelayMs)
                    currentFrameIndex = (currentFrameIndex + 1) % p1Frames.size
                }
            } else {
                val frames = uiState.previewBitmaps
                if (frames.isEmpty()) break
                delay(frameDelayMs)
                currentFrameIndex = (currentFrameIndex + 1) % frames.size
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(8.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.preview_dialog_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SuggestionChip(
                        onClick = {},
                        label = {
                            Text(
                                stringResource(R.string.preview_fps_label, uiState.fps.toIntOrNull() ?: 30),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        shape = RoundedCornerShape(8.dp)
                    )
                }

                if (isMultiPart) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = currentPart == 0,
                            onClick = {
                                currentPart = 0
                                currentFrameIndex = 0
                            },
                            label = {
                                Text(
                                    stringResource(R.string.part0_badge),
                                    fontWeight = if (currentPart == 0) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = currentPart == 1,
                            onClick = {
                                currentPart = 1
                                currentFrameIndex = 0
                            },
                            label = {
                                Text(
                                    stringResource(R.string.part1_badge),
                                    fontWeight = if (currentPart == 1) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = if (currentPart == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (currentPart == 0) stringResource(R.string.preview_playing_part0) else stringResource(R.string.preview_playing_part1),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (currentPart == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val canvasW = uiState.canvasWidth.toFloatOrNull() ?: 1080f
                val canvasH = uiState.canvasHeight.toFloatOrNull() ?: 2400f
                val aspect = if (canvasH > 0f) (canvasW / canvasH).coerceIn(0.45f, 2.2f) else 0.5625f

                if (uiState.isPreviewLoading) {
                    Box(
                        modifier = Modifier
                            .height(280.dp)
                            .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.preview_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (currentFrames.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 200.dp, max = 300.dp)
                            .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                            .clip(RoundedCornerShape(16.dp))
                            .background(uiState.effectiveColor)
                            .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = currentFrames[currentFrameIndex.coerceIn(0, currentFrames.size - 1)].asImageBitmap(),
                            contentDescription = stringResource(R.string.preview_frame_description),
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.preview_frame_indicator, currentFrameIndex + 1, currentFrames.size),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    // Scrubber Slider
                    ControlledSlider(
                        value = currentFrameIndex.toFloat().coerceIn(0f, maxOf(0f, (currentFrames.size - 1).toFloat())),
                        onValueChange = {
                            isPlaying = false
                            currentFrameIndex = it.toInt().coerceIn(0, currentFrames.size - 1)
                        },
                        valueRange = 0f..maxOf(1f, (currentFrames.size - 1).toFloat()),
                        enabled = currentFrames.size > 1,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isMultiPart) {
                            FilledTonalButton(
                                onClick = {
                                    currentPart = 0
                                    currentFrameIndex = 0
                                    isPlaying = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    stringResource(R.string.restart_boot_preview),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                isPlaying = false
                                currentFrameIndex = if (currentFrameIndex > 0) currentFrameIndex - 1 else currentFrames.size - 1
                            },
                            enabled = currentFrames.size > 1
                        ) {
                            Icon(
                                imageVector = SkipPreviousIcon,
                                contentDescription = stringResource(R.string.previous_frame_description),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FilledTonalButton(
                            onClick = { isPlaying = !isPlaying },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) PauseIcon else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (isPlaying) stringResource(R.string.pause_preview) else stringResource(R.string.play_preview),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        IconButton(
                            onClick = {
                                isPlaying = false
                                currentFrameIndex = (currentFrameIndex + 1) % currentFrames.size
                            },
                            enabled = currentFrames.size > 1
                        ) {
                            Icon(
                                imageVector = SkipNextIcon,
                                contentDescription = stringResource(R.string.next_frame_description),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.no_preview_frames),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.close_button), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
