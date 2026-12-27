package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.LaptopWindows
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.LaptopWindows
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.AdMobController
import com.example.ads.AdPlacement
import com.example.data.ThemeMode
import com.example.ui.BeamDropViewModel
import com.example.ui.components.AppPickerSheet
import com.example.ui.components.HowItWorksSheet
import com.example.ui.components.InterstitialAdDialog
import com.example.ui.components.QrScannerDialog
import com.example.ui.screens.PcShareScreen
import com.example.ui.screens.ReceiveScreen
import com.example.ui.screens.SendScreen
import com.example.ui.screens.SettingsSheet
import com.example.ui.screens.TransfersScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.LocalBeamDropColors
import com.example.ui.theme.MyApplicationTheme

enum class BeamDropTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    SEND("send", "Send", Icons.Rounded.Upload, Icons.Outlined.Upload),
    RECEIVE("receive", "Receive", Icons.Rounded.Download, Icons.Outlined.Download),
    PC_WEB("pc_web", "PC Web", Icons.Rounded.LaptopWindows, Icons.Outlined.LaptopWindows),
    TRANSFERS("transfers", "Queue", Icons.Rounded.SwapVert, Icons.Outlined.SwapVert),
    VAULT("vault", "Vault", Icons.Rounded.FolderCopy, Icons.Outlined.FolderCopy)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AdMobController.initialize(this)
        setContent {
            BeamDropApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeamDropApp(viewModel: BeamDropViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val useDarkTheme = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MyApplicationTheme(darkTheme = useDarkTheme) {
        val stagedFiles by viewModel.stagedFiles.collectAsStateWithLifecycle()
        val peers by viewModel.wifiDirectManager.peers.collectAsStateWithLifecycle()
        val isDiscovering by viewModel.wifiDirectManager.isDiscovering.collectAsStateWithLifecycle()
        val discoveryStatus by viewModel.wifiDirectManager.statusMessage.collectAsStateWithLifecycle()
        val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
        val shareableApps by viewModel.shareableApps.collectAsStateWithLifecycle()
        val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
        val isReceiverActive by viewModel.isReceiverActive.collectAsStateWithLifecycle()
        val receiverStatus by viewModel.receiverStatus.collectAsStateWithLifecycle()
        val pairingQrBitmap by viewModel.pairingQrBitmap.collectAsStateWithLifecycle()
        val pairingPin by viewModel.pairingPin.collectAsStateWithLifecycle()
        val localIp by viewModel.localIp.collectAsStateWithLifecycle()
        val fingerprint by viewModel.deviceFingerprint.collectAsStateWithLifecycle()
        val incomingPrompt by viewModel.incomingPrompt.collectAsStateWithLifecycle()
        val activeInterstitialAd by viewModel.activeInterstitialAd.collectAsStateWithLifecycle()
        val allTransfers by viewModel.allTransfers.collectAsStateWithLifecycle()
        val vaultFiles by viewModel.vaultFiles.collectAsStateWithLifecycle()
        val vaultUiState by viewModel.vaultUiState.collectAsStateWithLifecycle()
        val trustedPeers by viewModel.trustedPeers.collectAsStateWithLifecycle()
        val isPcShareActive by viewModel.isPcShareActive.collectAsStateWithLifecycle()
        val pcPortalUrl by viewModel.pcPortalUrl.collectAsStateWithLifecycle()
        val pcShareStatus by viewModel.pcShareStatus.collectAsStateWithLifecycle()
        val connectedPcClients by viewModel.connectedPcClients.collectAsStateWithLifecycle()
        val activeRelays by viewModel.activeRelays.collectAsStateWithLifecycle()
        val liveSpeedTest by viewModel.liveSpeedTest.collectAsStateWithLifecycle()
        val speedTestHistory by viewModel.speedTestHistory.collectAsStateWithLifecycle()
        val pcQrBitmap by viewModel.pcQrBitmap.collectAsStateWithLifecycle()
        val webSharedFiles by viewModel.webSharedFiles.collectAsStateWithLifecycle()

        var currentTab by remember { mutableStateOf(BeamDropTab.SEND) }
        var showAppPicker by remember { mutableStateOf(false) }
        var showQrScanner by remember { mutableStateOf(false) }
        var showSettings by remember { mutableStateOf(false) }
        var showHowItWorks by remember { mutableStateOf(false) }
        var dismissedFirstRun by remember { mutableStateOf(false) }

        val snackbarHostState = remember { SnackbarHostState() }

        // Back button returns from secondary tabs to Transfer home tab
        BackHandler(enabled = currentTab != BeamDropTab.SEND) {
            currentTab = BeamDropTab.SEND
        }

        // Collect toast/snackbar notifications
        LaunchedEffect(Unit) {
            viewModel.toastMessages.collect { msg ->
                snackbarHostState.showSnackbar(msg)
            }
        }

        val activity = context as? Activity
        var hasOpenedTransferOnce by remember { mutableStateOf(false) }

        // Track impressions & show real AdMob interstitials when opening Transfer or Receive sections
        LaunchedEffect(currentTab) {
            when (currentTab) {
                BeamDropTab.SEND -> {
                    viewModel.triggerAdImpression(AdPlacement.TRANSFER_OPEN)
                    if (hasOpenedTransferOnce) {
                        AdMobController.showInterstitial(activity, AdPlacement.TRANSFER_OPEN)
                    } else {
                        hasOpenedTransferOnce = true
                    }
                }
                BeamDropTab.RECEIVE -> {
                    viewModel.triggerAdImpression(AdPlacement.RECEIVE_OPEN)
                    AdMobController.showInterstitial(activity, AdPlacement.RECEIVE_OPEN)
                }
                else -> Unit
            }
        }

        val requiredWifiPermissions = remember {
            buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.NEARBY_WIFI_DEVICES)
                    add(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                }
            }.toTypedArray()
        }

        val permissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) {
            viewModel.startPeerDiscovery()
        }

        val activeOrPausedCount = remember(allTransfers) {
            allTransfers.count { it.status == "TRANSFERRING" || it.status == "QUEUED" || it.status == "PAUSED" }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 840.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        BeamDropTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        badgeCount = if (tab == BeamDropTab.TRANSFERS) activeOrPausedCount else 0
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_rail_${tab.route}")
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    contentWindowInsets = WindowInsets.safeDrawing,
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = LocalBeamDropColors.current.verified,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "BeamDrop",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showHowItWorks = true },
                                    modifier = Modifier.testTag("open_help_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                        contentDescription = "How BeamDrop works"
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.cycleThemeDarkLight() },
                                    modifier = Modifier.testTag("toggle_theme_button")
                                ) {
                                    Icon(
                                        imageVector = if (useDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                        contentDescription = if (useDarkTheme) "Switch to light mode" else "Switch to dark mode"
                                    )
                                }
                                IconButton(
                                    onClick = { showSettings = true },
                                    modifier = Modifier.testTag("open_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Settings and security"
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                BeamDropTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            TabIconWithBadge(
                                                tab = tab,
                                                selected = selected,
                                                badgeCount = if (tab == BeamDropTab.TRANSFERS) activeOrPausedCount else 0
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                        modifier = Modifier.testTag("nav_bar_${tab.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    val contentModifier = Modifier.padding(innerPadding)
                    when (currentTab) {
                        BeamDropTab.SEND -> SendScreen(
                            stagedFiles = stagedFiles,
                            peers = peers,
                            selectedPeer = selectedPeer,
                            isDiscovering = isDiscovering,
                            discoveryStatus = discoveryStatus,
                            fingerprint = fingerprint,
                            onStageUris = viewModel::stageUris,
                            onRemoveStaged = viewModel::removeStagedFile,
                            onClearStaged = viewModel::clearStagedFiles,
                            onOpenAppPicker = {
                                viewModel.loadShareableApps()
                                showAppPicker = true
                            },
                            onStartDiscovery = {
                                val allGranted = requiredWifiPermissions.all { perm ->
                                    ContextCompat.checkSelfPermission(context, perm) ==
                                        PackageManager.PERMISSION_GRANTED
                                }
                                if (allGranted) viewModel.startPeerDiscovery()
                                else permissionLauncher.launch(requiredWifiPermissions)
                            },
                            onStopDiscovery = viewModel::stopPeerDiscovery,
                            onSelectPeer = viewModel::selectPeer,
                            onOpenQrScanner = { showQrScanner = true },
                            onManualPair = viewModel::pairManuallyByIp,
                            onSendNow = {
                                viewModel.sendStagedFiles()
                                if (stagedFiles.isNotEmpty() && selectedPeer != null) {
                                    currentTab = BeamDropTab.TRANSFERS
                                }
                            },
                            onOpenPcShare = {
                                currentTab = BeamDropTab.PC_WEB
                                if (!isPcShareActive) viewModel.startPcShare()
                            },
                            onAdClick = {
                                viewModel.showMessage("Sponsored ad (AdMob live unit)")
                            },
                            modifier = contentModifier
                        )

                        BeamDropTab.RECEIVE -> ReceiveScreen(
                            deviceName = settings.deviceName,
                            localIp = localIp,
                            pairingPin = pairingPin,
                            fingerprint = fingerprint,
                            qrBitmap = pairingQrBitmap,
                            isReceiverActive = isReceiverActive,
                            receiverStatus = receiverStatus,
                            incomingPrompt = incomingPrompt,
                            onToggleReceiver = {
                                if (!isReceiverActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val notifGranted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!notifGranted) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.NEARBY_WIFI_DEVICES))
                                    }
                                }
                                viewModel.toggleReceiver()
                            },
                            onRefreshQr = viewModel::refreshPairingQr,
                            onOpenQrScanner = { showQrScanner = true },
                            onRespondOffer = viewModel::respondToIncomingOffer,
                            onAdClick = {
                                viewModel.showMessage("Sponsored ad (AdMob live unit)")
                            },
                            modifier = contentModifier
                        )

                        BeamDropTab.PC_WEB -> PcShareScreen(
                            isRunning = isPcShareActive,
                            portalUrl = pcPortalUrl,
                            statusMessage = pcShareStatus,
                            connectedPcs = connectedPcClients,
                            activeRelays = activeRelays,
                            liveSpeedTest = liveSpeedTest,
                            speedHistory = speedTestHistory,
                            qrBitmap = pcQrBitmap,
                            sharedFiles = webSharedFiles,
                            onToggleServer = {
                                if (!isPcShareActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val notifGranted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!notifGranted) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                                    }
                                }
                                viewModel.togglePcShare()
                            },
                            onRegenerateLink = viewModel::regeneratePcShareLink,
                            onCancelRelay = viewModel::cancelDirectRelay,
                            onClearSpeedHistory = viewModel::clearSpeedTestHistory,
                            onStageUris = viewModel::stageUris,
                            onRemoveStaged = viewModel::removeStagedFile,
                            onShowMessage = viewModel::showMessage,
                            modifier = contentModifier
                        )

                        BeamDropTab.TRANSFERS -> TransfersScreen(
                            transfers = allTransfers,
                            onPause = viewModel::pauseTransfer,
                            onResume = viewModel::resumeTransfer,
                            onCancel = viewModel::cancelTransfer,
                            onDelete = { viewModel.deleteTransferRecord(it, deleteFile = false) },
                            onClearCompleted = viewModel::clearCompletedTransfers,
                            modifier = contentModifier
                        )

                        BeamDropTab.VAULT -> VaultScreen(
                            files = vaultFiles,
                            uiState = vaultUiState,
                            onSelectCategory = viewModel::selectVaultCategory,
                            onSearchChange = viewModel::updateVaultSearch,
                            onToggleSort = viewModel::toggleVaultSort,
                            onDeleteFile = { viewModel.deleteTransferRecord(it, deleteFile = true) },
                            onShowToast = viewModel::showMessage,
                            modifier = contentModifier
                        )
                    }
                }
            }
        }

        if (showAppPicker) {
            AppPickerSheet(
                apps = shareableApps,
                isLoading = isLoadingApps,
                onSelectApp = { app ->
                    viewModel.selectAppToShare(app)
                    val showedLiveAd = AdMobController.showInterstitial(
                        activity = activity,
                        placement = AdPlacement.APP_SELECTED,
                        forceShow = true
                    )
                    if (showedLiveAd) {
                        viewModel.dismissInterstitialAd()
                    }
                },
                onDismiss = { showAppPicker = false }
            )
        }

        if (showQrScanner) {
            QrScannerDialog(
                onQrDecoded = { raw ->
                    val ok = viewModel.handleQrScanResult(raw)
                    if (ok) currentTab = BeamDropTab.SEND
                    ok
                },
                onDismiss = { showQrScanner = false }
            )
        }

        if (showSettings) {
            SettingsSheet(
                settings = settings,
                fingerprint = fingerprint,
                trustedPeers = trustedPeers,
                onThemeModeChange = viewModel::setThemeMode,
                onDeviceNameChange = viewModel::setDeviceName,
                onChunkSizeChange = viewModel::setChunkSizeKb,
                onAutoAcceptQrChange = viewModel::setAutoAcceptQr,
                onAutoResumeChange = viewModel::setAutoResume,
                onAlwaysVerifySasChange = viewModel::setAlwaysVerifySas,
                onRotateKeys = viewModel::rotateIdentityKeyPair,
                onSelectTrustedPeer = { peer ->
                    viewModel.pairWithTrustedPeer(peer)
                    currentTab = BeamDropTab.SEND
                },
                onRemoveTrustedPeer = viewModel::removeTrustedPeer,
                onOpenHowItWorks = { showHowItWorks = true },
                onDismiss = { showSettings = false }
            )
        }

        val showOnboardingNow = showHowItWorks || (!settings.hasCompletedOnboarding && !dismissedFirstRun)
        if (showOnboardingNow) {
            HowItWorksSheet(
                isFirstRun = !settings.hasCompletedOnboarding,
                onDone = {
                    showHowItWorks = false
                    dismissedFirstRun = true
                    viewModel.completeOnboarding()
                }
            )
        }

        activeInterstitialAd?.let { ad ->
            InterstitialAdDialog(
                ad = ad,
                onDismiss = viewModel::dismissInterstitialAd,
                onCtaClick = {
                    viewModel.showMessage("Sponsored offer preview (${ad.placement.advertiser})")
                }
            )
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: BeamDropTab,
    selected: Boolean,
    badgeCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(if (badgeCount > 9) "9+" else "$badgeCount") }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label)
    }
}
