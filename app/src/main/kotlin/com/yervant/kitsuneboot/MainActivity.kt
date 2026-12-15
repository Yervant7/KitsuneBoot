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

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yervant.kitsuneboot.ui.components.*
import com.yervant.kitsuneboot.ui.components.BottomActionBar
import com.yervant.kitsuneboot.ui.dialogs.AboutDialog
import com.yervant.kitsuneboot.ui.dialogs.AnimationPreviewDialog
import com.yervant.kitsuneboot.ui.dialogs.OomWarningDialog
import com.yervant.kitsuneboot.ui.dialogs.ZipInspectorDialog
import com.yervant.kitsuneboot.ui.icons.SearchZipIcon
import com.yervant.kitsuneboot.ui.theme.KitsuneBootTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        GenerationManager.appInForeground = true
    }

    override fun onStop() {
        GenerationManager.appInForeground = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KitsuneBootTheme {
                BootAnimationApp()
            }
        }
    }
}

@Suppress("LocalContextResourcesRead")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BootAnimationApp(viewModel: BootAnimationViewModel = viewModel()) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var lastExportedUri by remember { mutableStateOf<Uri?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }
    val shareActionLabel = stringResource(R.string.action_share)
    val shareChooserTitle = stringResource(R.string.share_chooser_title)
    val couldNotShareMsg = stringResource(R.string.error_could_not_share)

    // Handle toast/snackbar messages
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { error ->
            viewModel.clearErrorMessage()
            scope.launch {
                snackbarHostState.showSnackbar("Error: $error")
            }
        }
    }

    LaunchedEffect(uiState.successMessage) {
        uiState.successMessage?.let { msg ->
            viewModel.clearSuccessMessage()
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = msg,
                    actionLabel = shareActionLabel,
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) {
                    lastExportedUri?.let { uri ->
                        try {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
                        } catch (e: Exception) {
                            Toast.makeText(context, couldNotShareMsg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    // Video file picker
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.onVideoSelected(context, it) }
    }

    // Loop video file picker
    val loopVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.onLoopVideoSelected(context, it) }
    }

    // ZIP Inspector file picker
    val zipInspectorLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.inspectZip(context, it) }
    }

    // Export document picker
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri?.let { outputUri ->
            lastExportedUri = outputUri
            viewModel.startGeneration(context, outputUri)
        }
    }

    val selectVideoErrorMsg = stringResource(R.string.error_select_video_first)
    val checkFormErrorMsg = stringResource(R.string.error_check_form)

    LaunchedEffect(Unit) { viewModel.cleanStaleCache(context) }

    // Notification permission (Android 13+). Non-blocking: generation works either way, the
    // permission only controls whether the progress notification is visible.
    var pendingExportName by remember { mutableStateOf<String?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        pendingExportName?.let { exportLauncher.launch(it) }
        pendingExportName = null
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.app_name),
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { zipInspectorLauncher.launch("application/zip") },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp).padding(end = 4.dp)
                    ) {
                        Icon(SearchZipIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(stringResource(R.string.action_inspect_zip), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(
                        onClick = { showAboutDialog = true }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = stringResource(R.string.action_about),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        bottomBar = {
            BottomActionBar(
                uiState = uiState,
                onPreview = { viewModel.openPreview(context) },
                onCreateZip = {
                    if (uiState.videoUri == null) {
                        Toast.makeText(context, selectVideoErrorMsg, Toast.LENGTH_SHORT).show()
                    } else if (!uiState.isFormValid) {
                        Toast.makeText(context, checkFormErrorMsg, Toast.LENGTH_SHORT).show()
                    } else {
                        val defaultName = if (uiState.exportAsMagiskModule) "KitsuneBootAnim_module.zip" else "bootanimation.zip"
                        val needsNotificationPermission = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (needsNotificationPermission) {
                            pendingExportName = defaultName
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            exportLauncher.launch(defaultName)
                        }
                    }
                },
                onCancel = { viewModel.cancelGeneration() }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                // Header Hero Banner
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.app_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Step 1: Video Selection & Trimming
                VideoSourceSection(
                    uiState = uiState,
                    onChooseVideo = { videoPickerLauncher.launch("video/*") },
                    onTrimRangeChanged = { start, end -> viewModel.onTrimRangeChanged(start, end) },
                    onRotationChanged = { deg -> viewModel.onRotationChanged(deg) },
                    onChooseLoopVideo = { loopVideoPickerLauncher.launch("video/*") },
                    onLoopTrimRangeChanged = { start, end -> viewModel.onLoopTrimRangeChanged(start, end) },
                    onLoopRotationChanged = { deg -> viewModel.onLoopRotationChanged(deg) }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Step 2: Resolution & Presets
                ResolutionSection(
                    uiState = uiState,
                    onDetectDevice = {
                        val metrics = context.resources.displayMetrics
                        viewModel.onDetectDeviceResolution(metrics.widthPixels, metrics.heightPixels)
                    },
                    onPresetSelected = { preset -> viewModel.applyPreset(preset) },
                    onCanvasWidthChanged = { viewModel.onCanvasWidthChanged(it) },
                    onCanvasHeightChanged = { viewModel.onCanvasHeightChanged(it) },
                    onFrameScalePercentChanged = { viewModel.onFrameScalePercentChanged(it) },
                    onCustomFrameResolutionChanged = { viewModel.onCustomFrameResolutionChanged(it) },
                    onFrameWidthChanged = { viewModel.onFrameWidthChanged(it) },
                    onFrameHeightChanged = { viewModel.onFrameHeightChanged(it) }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Step 3: Playback & Animation Loop
                PlaybackSection(
                    uiState = uiState,
                    onFpsChanged = { viewModel.onFpsChanged(it) },
                    onPartTypeChanged = { viewModel.onPartTypeChanged(it) },
                    onScalingModeChanged = { viewModel.onScalingModeChanged(it) },
                    onMultiPartModeChanged = { viewModel.onMultiPartModeChanged(it) },
                    onMultiPartSourceModeChanged = { viewModel.onMultiPartSourceModeChanged(it) },
                    onSplitPointChanged = { viewModel.onSplitPointChanged(it) },
                    onPart0LoopChanged = { viewModel.onPart0LoopChanged(it) },
                    onPart1LoopChanged = { viewModel.onPart1LoopChanged(it) },
                    onPart0PauseSecondsChanged = { viewModel.onPart0PauseSecondsChanged(it) },
                    onPingPongEnabledChanged = { viewModel.onPingPongEnabledChanged(it) },
                    onLoopCountChanged = { viewModel.onLoopCountChanged(it) },
                    onPauseCountChanged = { viewModel.onPauseCountChanged(it) }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Step 4: Formatting & Quality
                FormatSection(
                    uiState = uiState,
                    onFormatChanged = { viewModel.onImageFormatChanged(it) },
                    onQualityChanged = { viewModel.onJpegQualityChanged(it) },
                    onColorChanged = { viewModel.onBackgroundColorChanged(it) },
                    onHexChanged = { viewModel.onCustomHexColorChanged(it) }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Step 5: Export Type & Actions
                ExportSection(
                    uiState = uiState,
                    onExportMagiskChanged = { viewModel.onExportAsMagiskModuleChanged(it) },
                    onModuleNameChanged = { viewModel.onMagiskModuleNameChanged(it) },
                    onModuleAuthorChanged = { viewModel.onMagiskModuleAuthorChanged(it) }
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Preview Dialog
    if (uiState.isPreviewDialogOpen) {
        AnimationPreviewDialog(
            uiState = uiState,
            onDismiss = { viewModel.closePreview() }
        )
    }

    // Inspector Dialog
    uiState.inspectionResult?.let { inspection ->
        if (uiState.isInspectDialogOpen) {
            ZipInspectorDialog(
                info = inspection,
                onApply = { viewModel.applyInspectionToState(it) },
                onDismiss = { viewModel.closeInspectDialog() }
            )
        }
    }

    // About Dialog
    if (showAboutDialog) {
        AboutDialog(
            onDismiss = { showAboutDialog = false }
        )
    }

    // OOM Risk Warning Dialog (>90MB)
    if (uiState.showOomWarningDialog) {
        OomWarningDialog(
            fileSizeMb = uiState.generatedFileSizeMb,
            onDismiss = { viewModel.dismissOomWarningDialog() }
        )
    }
}

@Preview(name = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet", device = Devices.TABLET, showBackground = true)
@Composable
fun BootAnimationAppPreview() {
    KitsuneBootTheme {
        BootAnimationApp()
    }
}
