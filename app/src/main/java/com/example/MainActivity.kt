package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.overlay.FloatingAssistantService
import com.example.ui.MainViewModel
import com.example.ui.screens.AliasesScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.OperatorScreen
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RiVoiceTheme
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import com.example.util.PermissionHelper

private data class NavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            RiVoiceTheme {
                RiVoiceDashboardApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun RiVoiceDashboardApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bubbleState by viewModel.bubbleState.collectAsStateWithLifecycle()
    val isOverlayRunning by viewModel.isOverlayRunning.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val lastStatusMessage by viewModel.lastStatusMessage.collectAsStateWithLifecycle()
    val livePartialTranscript by viewModel.livePartialTranscript.collectAsStateWithLifecycle()
    val liveAmplitude by viewModel.liveAmplitude.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val aliases by viewModel.aliases.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val voiceIntentFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            viewModel.onSystemVoiceIntentResult(spoken)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshStatus()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshStatus()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.userMessage) {
        val message = uiState.userMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearUserMessage()
    }

    val tabs = remember {
        listOf(
            NavTab(
                label = "Operator",
                selectedIcon = Icons.Rounded.SmartToy,
                unselectedIcon = Icons.Outlined.SmartToy,
                testTag = "nav_tab_operator"
            ),
            NavTab(
                label = "Aliases",
                selectedIcon = Icons.Rounded.Apps,
                unselectedIcon = Icons.Outlined.Apps,
                testTag = "nav_tab_aliases"
            ),
            NavTab(
                label = "Logs",
                selectedIcon = Icons.Rounded.History,
                unselectedIcon = Icons.Outlined.History,
                testTag = "nav_tab_logs"
            )
        )
    }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = SlateSurface,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = selectedTab == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = index },
                        modifier = Modifier.testTag(tab.testTag),
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyanAccent,
                            selectedTextColor = CyanAccent,
                            indicatorColor = CyanAccent.copy(alpha = 0.14f),
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> OperatorScreen(
                    state = uiState,
                    bubbleState = bubbleState,
                    isOverlayRunning = isOverlayRunning,
                    isAccessibilityConnected = isAccessibilityConnected,
                    lastStatusMessage = lastStatusMessage,
                    livePartialTranscript = livePartialTranscript,
                    liveAmplitude = liveAmplitude,
                    onToggleOverlay = {
                        if (isOverlayRunning) {
                            FloatingAssistantService.stop(context)
                        } else if (!PermissionHelper.hasOverlayPermission(context)) {
                            PermissionHelper.openOverlaySettings(context)
                        } else if (!PermissionHelper.hasMicPermission(context)) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            FloatingAssistantService.start(context)
                        }
                    },
                    onShowOverlayCard = {
                        FloatingAssistantService.toggleCard(context)
                    },
                    onRequestOverlayPermission = {
                        PermissionHelper.openOverlaySettings(context)
                    },
                    onRequestMicPermission = {
                        if (PermissionHelper.hasMicPermission(context)) {
                            PermissionHelper.openAppDetailsSettings(context)
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !PermissionHelper.hasNotificationPermission(context)
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            PermissionHelper.openNotificationSettings(context)
                        }
                    },
                    onRequestAccessibilityPermission = {
                        PermissionHelper.openAccessibilitySettings(context)
                    },
                    onRequestBatteryOptimization = {
                        PermissionHelper.openBatteryOptimizationSettings(context)
                    },
                    onSimulatorInputChange = viewModel::onSimulatorInputChanged,
                    onRunSimulator = viewModel::runSimulatedCommand,
                    onCopySimulatorText = viewModel::copySimulatorText,
                    onSpeakBengali = {
                        if (!PermissionHelper.hasMicPermission(context)) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (uiState.engineMode != com.example.data.SttEngineMode.SYSTEM_BN || uiState.systemRecognizerAvailable) {
                            viewModel.startOrStopInAppListening(
                                onPopupFallback = {
                                    if (uiState.engineMode == com.example.data.SttEngineMode.SYSTEM_BN) {
                                        runCatching {
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(
                                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                                )
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, uiState.speechLocale)
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "বাংলায় বলুন…")
                                            }
                                            voiceIntentFallbackLauncher.launch(intent)
                                        }
                                    }
                                }
                            )
                        } else {
                            runCatching {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                    )
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, uiState.speechLocale)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "বাংলায় বলুন…")
                                }
                                voiceIntentFallbackLauncher.launch(intent)
                            }
                        }
                    },
                    onPopupMic = {
                        if (!PermissionHelper.hasMicPermission(context)) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            runCatching {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                    )
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, uiState.speechLocale)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "বাংলায় বলুন… (যেমন: ইউটিউব খোলো)")
                                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                                }
                                voiceIntentFallbackLauncher.launch(intent)
                            }.onFailure {
                                android.widget.Toast.makeText(
                                    context,
                                    "এই ফোনে সিস্টেম ভয়েস ডায়ালগ নেই। Google Speech Services ইনস্টল করুন।",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    onEngineModeSelected = viewModel::onEngineModeSelected,
                    onSpeechLocaleSelected = viewModel::onSpeechLocaleSelected,
                    onOpenOfflineSpeechSettings = {
                        PermissionHelper.openOfflineSpeechSettings(context)
                    },
                    onModelPathChange = viewModel::onModelPathInputChanged,
                    onInspectModelDir = viewModel::saveAndInspectModelDir,
                    onToggleAutoInject = viewModel::toggleAutoInjectDictation
                )

                1 -> AliasesScreen(
                    state = uiState,
                    aliases = aliases,
                    installedApps = installedApps,
                    onQueryChange = viewModel::onAliasQueryChanged,
                    onNewAliasNameChange = viewModel::onNewAliasNameChanged,
                    onNewAliasPackageChange = viewModel::onNewAliasPackageChanged,
                    onSelectInstalledApp = viewModel::selectInstalledApp,
                    onSaveAlias = viewModel::saveAlias,
                    onRemoveAlias = viewModel::removeAlias
                )

                2 -> LogsScreen(
                    logs = logs,
                    onClearLogs = viewModel::clearLogs
                )
            }
        }
    }
}
