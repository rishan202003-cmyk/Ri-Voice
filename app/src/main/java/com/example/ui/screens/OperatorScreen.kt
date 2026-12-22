package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BubbleVisualState
import com.example.data.SttEngineMode
import com.example.ui.DashboardUiState
import com.example.ui.components.OperatorCard
import com.example.ui.components.PermissionRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OnCyan
import com.example.ui.theme.RoseWarn
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TextSecondary

@Composable
fun OperatorScreen(
    state: DashboardUiState,
    bubbleState: BubbleVisualState,
    isOverlayRunning: Boolean,
    isAccessibilityConnected: Boolean,
    lastStatusMessage: String,
    livePartialTranscript: String,
    liveAmplitude: Float,
    onToggleOverlay: () -> Unit,
    onShowOverlayCard: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestAccessibilityPermission: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onSimulatorInputChange: (String) -> Unit,
    onRunSimulator: (String?) -> Unit,
    onCopySimulatorText: () -> Unit,
    onSpeakBengali: () -> Unit,
    onPopupMic: () -> Unit,
    onEngineModeSelected: (SttEngineMode) -> Unit,
    onSpeechLocaleSelected: (String) -> Unit,
    onOpenOfflineSpeechSettings: () -> Unit,
    onReextractModel: () -> Unit,
    onToggleAutoInject: (Boolean) -> Unit
) {
    val quickSamples = listOf(
        "ইউটিউব খোলো",
        "হোয়াটসঅ্যাপ ওপেন করো",
        "নিচে নামো",
        "উপরে ওঠো",
        "পেছনে যাও",
        "হোমে যাও",
        "লিখো আমি ৫ মিনিটে আসছি"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            HeroOperatorBanner(
                bubbleState = bubbleState,
                isOverlayRunning = isOverlayRunning,
                coreReady = state.permissions.coreReady,
                lastStatusMessage = lastStatusMessage,
                onToggleOverlay = onToggleOverlay,
                onShowOverlayCard = onShowOverlayCard,
                modifier = Modifier.widthIn(max = 680.dp)
            )
        }

        item {
            OperatorCard(modifier = Modifier.widthIn(max = 680.dp)) {
                SectionHeader(
                    icon = Icons.Rounded.Terminal,
                    title = "Bengali Command Simulator",
                    badgeText = state.simulatorPreviewIntent,
                    badgeColor = GoldAccent
                )

                Text(
                    text = "Test Bengali normalization, intent parsing, app launching, Accessibility actions, or clipboard copy without speaking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickSamples.forEach { sample ->
                        FilterChip(
                            selected = state.simulatorInput == sample,
                            onClick = { onSimulatorInputChange(sample) },
                            label = {
                                Text(
                                    text = sample,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanAccent.copy(alpha = 0.2f),
                                selectedLabelColor = CyanAccent
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = state.simulatorInput,
                    onValueChange = onSimulatorInputChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("simulator_input"),
                    label = { Text("বাংলা কমান্ড বা ডিক্টেশন") },
                    placeholder = { Text("যেমন: ইউটিউব খোলো") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = HairlineBorder,
                        focusedLabelColor = CyanAccent,
                        cursorColor = CyanAccent
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onSpeakBengali,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("speak_bengali_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isListeningInApp) RoseWarn else CyanAccent,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Icon(
                            imageVector = if (state.isListeningInApp) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = if (state.isListeningInApp) "থামান" else "বাংলায় বলুন",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    if (state.engineMode == SttEngineMode.SYSTEM_BN) {
                        OutlinedButton(
                            onClick = onPopupMic,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("popup_mic_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("System পপআপ", maxLines = 1)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onRunSimulator(null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("simulate_run_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.btn_simulate), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onCopySimulatorText,
                        modifier = Modifier.testTag("simulate_copy_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanAccent)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy text",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.btn_copy_text), maxLines = 1)
                    }
                }

                AnimatedVisibility(visible = state.isListeningInApp || (livePartialTranscript.isNotBlank() && bubbleState == BubbleVisualState.LISTENING)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CyanAccent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (livePartialTranscript.isNotBlank()) "শোনা যাচ্ছে: $livePartialTranscript" else "শুনছি… স্পষ্ট করে বাংলায় বলুন",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CyanAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Mic ${(liveAmplitude * 100f).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (liveAmplitude > 0.08f) EmeraldOk else GoldAccent
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(SlateSurfaceHigh)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(liveAmplitude.coerceIn(0.08f, 1f))
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(CyanAccent)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = state.simulatorResult.isNotBlank()) {
                    val ok = state.simulatorSuccess == true
                    val isPending = state.simulatorSuccess == null
                    val accent = when {
                        isPending -> CyanAccent
                        ok -> EmeraldOk
                        else -> RoseWarn
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    isPending -> Icons.Rounded.Mic
                                    ok -> Icons.Rounded.CheckCircle
                                    else -> Icons.Rounded.ErrorOutline
                                },
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = state.simulatorResult,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        item {
            OperatorCard(modifier = Modifier.widthIn(max = 680.dp)) {
                val grantedCount = listOf(
                    state.permissions.overlayGranted,
                    state.permissions.micGranted,
                    state.permissions.notificationGranted,
                    state.permissions.accessibilityEnabled,
                    state.permissions.batteryUnrestricted
                ).count { it }

                SectionHeader(
                    icon = Icons.Rounded.Security,
                    title = "System Permissions",
                    badgeText = "$grantedCount / 5",
                    badgeColor = if (grantedCount >= 4) EmeraldOk else CyanAccent
                )

                PermissionRow(
                    icon = Icons.Rounded.Layers,
                    title = "Floating Overlay",
                    subtitle = "Display draggable Ri robot above other apps",
                    granted = state.permissions.overlayGranted,
                    actionLabel = "Allow",
                    requiredForCore = true,
                    testTag = "perm_overlay_button",
                    onAction = onRequestOverlayPermission
                )

                PermissionRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    subtitle = "16kHz mono PCM capture for offline Bengali STT",
                    granted = state.permissions.micGranted,
                    actionLabel = "Grant",
                    requiredForCore = true,
                    testTag = "perm_mic_button",
                    onAction = onRequestMicPermission
                )

                PermissionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Notifications",
                    subtitle = "Keeps the foreground bubble service visible",
                    granted = state.permissions.notificationGranted,
                    actionLabel = "Grant",
                    requiredForCore = false,
                    testTag = "perm_notif_button",
                    onAction = onRequestNotificationPermission
                )

                PermissionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Accessibility Service",
                    subtitle = if (isAccessibilityConnected) {
                        "Connected · clicks, scroll, back/home, and paste ready"
                    } else {
                        "Required for UI click, scroll, back/home, and text inject"
                    },
                    granted = state.permissions.accessibilityEnabled,
                    actionLabel = "Enable",
                    requiredForCore = false,
                    testTag = "perm_accessibility_button",
                    onAction = onRequestAccessibilityPermission
                )

                PermissionRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Battery Unrestricted",
                    subtitle = "Prevents OS from killing the floating buddy",
                    granted = state.permissions.batteryUnrestricted,
                    actionLabel = "Open",
                    requiredForCore = false,
                    testTag = "perm_battery_button",
                    onAction = onRequestBatteryOptimization
                )

                Text(
                    text = "Tip (Android 13+ sideloaded APKs): If Accessibility is greyed out, open App Info → ⋮ → Allow restricted settings, then return here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GoldAccent.copy(alpha = 0.9f)
                )
            }
        }

        item {
            OperatorCard(modifier = Modifier.widthIn(max = 680.dp)) {
                val diagnostics = state.modelDiagnostics
                val bundled = diagnostics?.bundled == true
                val extracted = diagnostics?.extracted == true
                val ready = diagnostics?.ready == true
                val statusColor = when {
                    ready -> EmeraldOk
                    extracted || state.isPreparingModel -> GoldAccent
                    else -> RoseWarn
                }
                val statusBadge = when {
                    ready -> "READY"
                    state.isPreparingModel -> "EXTRACTING"
                    else -> "NOT READY"
                }

                SectionHeader(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Offline Bengali STT · Bundled Sherpa-ONNX",
                    badgeText = statusBadge,
                    badgeColor = statusColor
                )

                Text(
                    text = "Active: ${state.activeEngineLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (state.engineMode == SttEngineMode.SHERPA_LOCAL) EmeraldOk else GoldAccent
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "Bundled",
                        accentColor = when {
                            diagnostics == null -> GoldAccent
                            bundled -> EmeraldOk
                            else -> RoseWarn
                        },
                        modifier = Modifier.testTag("model_status_bundled")
                    )
                    StatusPill(
                        text = "Extracted",
                        accentColor = when {
                            diagnostics == null -> GoldAccent
                            extracted -> EmeraldOk
                            state.isPreparingModel -> GoldAccent
                            else -> RoseWarn
                        },
                        modifier = Modifier.testTag("model_status_extracted")
                    )
                    StatusPill(
                        text = "Ready",
                        accentColor = when {
                            diagnostics == null -> GoldAccent
                            ready -> EmeraldOk
                            state.isPreparingModel -> GoldAccent
                            else -> RoseWarn
                        },
                        modifier = Modifier.testTag("model_status_ready")
                    )
                }

                Text(
                    text = diagnostics?.summary ?: "APK-তে bundled বাংলা মডেল যাচাই করা হচ্ছে…",
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        ready -> MaterialTheme.colorScheme.onSurface
                        state.isPreparingModel -> GoldAccent
                        else -> RoseWarn
                    },
                    modifier = Modifier.testTag("model_summary_text")
                )

                Button(
                    onClick = onReextractModel,
                    enabled = !state.isPreparingModel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reextract_model_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanAccent,
                        contentColor = ObsidianBg,
                        disabledContainerColor = CyanAccent.copy(alpha = 0.35f),
                        disabledContentColor = ObsidianBg
                    )
                ) {
                    if (state.isPreparingModel) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianBg
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = if (state.isPreparingModel) "মডেল এক্সট্র্যাক্ট / যাচাই হচ্ছে…" else "Re-extract / Verify Model",
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurfaceHigh,
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Loaded paths & engine diagnostics",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (diagnostics == null) {
                            Text(
                                text = "মডেল এক্সট্র্যাক্ট হয়ে ফাইল পাথ লোড হচ্ছে…",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        } else {
                            val pathRows = buildList {
                                add("Model ID" to diagnostics.modelId)
                                add("Extraction folder" to diagnostics.directoryPath)
                                add("tokens.txt" to (diagnostics.tokensPath ?: "—"))
                                add(
                                    "Encoder / single model" to (
                                        diagnostics.encoderPath
                                            ?: diagnostics.singleModelPath
                                            ?: "—"
                                        )
                                )
                                if (diagnostics.decoderPath != null) {
                                    add("Decoder" to diagnostics.decoderPath)
                                }
                                if (diagnostics.joinerPath != null) {
                                    add("Joiner" to diagnostics.joinerPath)
                                }
                                add("Architecture" to diagnostics.architecture)
                                add("Native engine" to diagnostics.backend)
                                add(
                                    "Files on disk" to diagnostics.foundFiles.joinToString(", ").ifBlank { "—" }
                                )
                                if (diagnostics.missingFiles.isNotEmpty()) {
                                    add("Missing" to diagnostics.missingFiles.joinToString(", "))
                                }
                            }
                            pathRows.forEach { (label, value) ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (label == "Missing") {
                                            RoseWarn
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.testTag(
                                            when (label) {
                                                "Extraction folder" -> "diag_folder_path"
                                                "tokens.txt" -> "diag_tokens_path"
                                                "Encoder / single model" -> "diag_encoder_path"
                                                else -> "diag_${label.lowercase().replace(' ', '_')}"
                                            }
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "প্রথমবার ওপেনের সময় APK assets থেকে internal filesDir-এ মডেল কপি হয় (কয়েক সেকেন্ড); এরপর ইন্টারনেট ছাড়াই সরাসরি চলে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                HorizontalDivider(color = HairlineBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Android/Google Speech fallback (optional)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Off by default. চালু করলে শুধু তখনই Android/Google Speech ব্যবহার হবে; Sherpa-ONNX কখনো নিজে থেকে Google-এ ফিরবে না।",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = state.engineMode == SttEngineMode.SYSTEM_BN,
                        onCheckedChange = { enabled ->
                            onEngineModeSelected(
                                if (enabled) SttEngineMode.SYSTEM_BN else SttEngineMode.SHERPA_LOCAL
                            )
                        },
                        modifier = Modifier.testTag("system_fallback_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBg,
                            checkedTrackColor = GoldAccent,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = SlateSurfaceHigh,
                            uncheckedBorderColor = HairlineBorder
                        )
                    )
                }

                if (state.engineMode == SttEngineMode.SYSTEM_BN) {
                    Text(
                        text = "Speech service: ${if (state.systemRecognizerAvailable) "Available" else "Missing"} · " +
                            "On-device pack: ${if (state.onDeviceSpeechAvailable) "Installed" else "Not installed"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.systemRecognizerAvailable) GoldAccent else RoseWarn
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Fallback locale:",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        listOf("bn-BD" to "বাংলাদেশ (bn-BD)", "bn-IN" to "ভারত (bn-IN)").forEach { (tag, label) ->
                            FilterChip(
                                selected = state.speechLocale == tag,
                                onClick = { onSpeechLocaleSelected(tag) },
                                label = { Text(label, style = MaterialTheme.typography.bodySmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GoldAccent.copy(alpha = 0.2f),
                                    selectedLabelColor = GoldAccent
                                )
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenOfflineSpeechSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fallback_voice_settings_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent)
                    ) {
                        Text("System voice settings খুলুন")
                    }
                } else {
                    Text(
                        text = "100% Offline · মাইকের অডিও ও মডেল ডিভাইসের ভেতরেই থাকে; ইন্টারনেট বা Google Speech লাগে না।",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldOk
                    )
                }

                HorizontalDivider(color = HairlineBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-inject dictation into focused box",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Falls back to clipboard (কপি হয়েছে) when a field blocks Accessibility paste.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = state.autoInjectDictation,
                        onCheckedChange = onToggleAutoInject,
                        modifier = Modifier.testTag("auto_inject_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBg,
                            checkedTrackColor = CyanAccent
                        )
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun HeroOperatorBanner(
    bubbleState: BubbleVisualState,
    isOverlayRunning: Boolean,
    coreReady: Boolean,
    lastStatusMessage: String,
    onToggleOverlay: () -> Unit,
    onShowOverlayCard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stateAccent = when (bubbleState) {
        BubbleVisualState.IDLE -> CyanAccent
        BubbleVisualState.LISTENING -> CyanAccent
        BubbleVisualState.PROCESSING -> GoldAccent
        BubbleVisualState.DONE -> EmeraldOk
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, if (isOverlayRunning) CyanAccent.copy(alpha = 0.5f) else HairlineBorder)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_ri_banner),
                contentDescription = "Ri Voice acoustic wave banner",
                contentScale = ContentScale.Crop,
                alpha = 0.55f,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(24.dp))
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                ObsidianBg.copy(alpha = 0.94f),
                                ObsidianBg.copy(alpha = 0.72f),
                                ObsidianBg.copy(alpha = 0.35f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_robot_buddy),
                        contentDescription = stringResource(R.string.cd_floating_bubble),
                        modifier = Modifier.size(54.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Ri Voice",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            StatusPill(
                                text = if (isOverlayRunning) bubbleState.name else "OFF",
                                accentColor = if (isOverlayRunning) stateAccent else TextSecondary
                            )
                        }
                        Text(
                            text = stringResource(R.string.hero_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                Text(
                    text = lastStatusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isOverlayRunning) CyanAccent else GoldAccent.copy(alpha = 0.92f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onToggleOverlay,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_floating_bubble_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isOverlayRunning) RoseWarn else CyanAccent,
                            contentColor = if (isOverlayRunning) ObsidianBg else OnCyan
                        )
                    ) {
                        Icon(
                            imageVector = if (isOverlayRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = if (isOverlayRunning) {
                                stringResource(R.string.btn_stop_bubble)
                            } else {
                                stringResource(R.string.btn_start_bubble)
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (isOverlayRunning) {
                        OutlinedButton(
                            onClick = onShowOverlayCard,
                            modifier = Modifier.testTag("toggle_transcript_card_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = "Open floating transcript card",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Card")
                        }
                    }
                }

                if (!coreReady && !isOverlayRunning) {
                    Text(
                        text = "Grant Floating Overlay + Microphone permissions below to launch the bubble.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GoldAccent
                    )
                }
            }
        }
    }
}
