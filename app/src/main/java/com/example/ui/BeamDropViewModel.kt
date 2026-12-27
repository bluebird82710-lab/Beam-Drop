package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ads.ActiveInterstitialAd
import com.example.ads.AdPlacement
import com.example.crypto.E2eeEngine
import com.example.data.AppPreferences
import com.example.data.BeamDropDatabase
import com.example.data.ThemeMode
import com.example.data.TransferRecordEntity
import com.example.data.TransferRepository
import com.example.data.TrustedPeerEntity
import com.example.data.UserSettings
import com.example.transfer.ConnectedPcClient
import com.example.transfer.DirectRelayInfo
import com.example.transfer.DiscoveredPeer
import com.example.transfer.LiveSpeedTestSample
import com.example.transfer.OutgoingFileItem
import com.example.transfer.PairingPayload
import com.example.transfer.PeerTransport
import com.example.transfer.QrPairingManager
import com.example.transfer.SocketTransferEngine
import com.example.transfer.SpeedTestRecord
import com.example.transfer.TransferForegroundService
import com.example.transfer.TransferProtocol
import com.example.transfer.WebDropServer
import com.example.transfer.WebSharedFile
import com.example.transfer.WifiDirectManager
import com.example.util.AppShareHelper
import com.example.util.FileCategory
import com.example.util.FileCategorizer
import com.example.util.ShareableAppInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class IncomingOfferPrompt(
    val peerName: String,
    val fileName: String,
    val sizeBytes: Long,
    val sasCode: String,
    val fingerprint: String,
    val decision: CompletableDeferred<Boolean>
)

data class VaultUiState(
    val selectedCategory: FileCategory? = null,
    val searchQuery: String = "",
    val sortBySizeDesc: Boolean = false
)

class BeamDropViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val database = BeamDropDatabase.getInstance(appContext)
    private val repository = TransferRepository(database)
    private val preferences = AppPreferences(appContext)
    val wifiDirectManager = WifiDirectManager(appContext)

    private var identityKeyPair: KeyPair = E2eeEngine.generateIdentityKeyPair()
    private val _deviceFingerprint = MutableStateFlow(E2eeEngine.fingerprintOf(identityKeyPair.public))
    val deviceFingerprint: StateFlow<String> = _deviceFingerprint.asStateFlow()

    val settings: StateFlow<UserSettings> = preferences.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val allTransfers: StateFlow<List<TransferRecordEntity>> = repository.allTransfers.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val vaultFiles: StateFlow<List<TransferRecordEntity>> = repository.receivedVault.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val trustedPeers: StateFlow<List<TrustedPeerEntity>> = repository.trustedPeers.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _stagedFiles = MutableStateFlow<List<OutgoingFileItem>>(emptyList())
    val stagedFiles: StateFlow<List<OutgoingFileItem>> = _stagedFiles.asStateFlow()

    private val _selectedPeer = MutableStateFlow<DiscoveredPeer?>(null)
    val selectedPeer: StateFlow<DiscoveredPeer?> = _selectedPeer.asStateFlow()

    private val _shareableApps = MutableStateFlow<List<ShareableAppInfo>>(emptyList())
    val shareableApps: StateFlow<List<ShareableAppInfo>> = _shareableApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _isReceiverActive = MutableStateFlow(false)
    val isReceiverActive: StateFlow<Boolean> = _isReceiverActive.asStateFlow()

    private val _receiverStatus = MutableStateFlow("Tap Start Receiving to accept encrypted transfers")
    val receiverStatus: StateFlow<String> = _receiverStatus.asStateFlow()

    private val _pairingQrBitmap = MutableStateFlow<Bitmap?>(null)
    val pairingQrBitmap: StateFlow<Bitmap?> = _pairingQrBitmap.asStateFlow()

    private val _pairingPin = MutableStateFlow(generatePin())
    val pairingPin: StateFlow<String> = _pairingPin.asStateFlow()

    private val _localIp = MutableStateFlow(QrPairingManager.getLocalWifiIpAddress())
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _incomingPrompt = MutableStateFlow<IncomingOfferPrompt?>(null)
    val incomingPrompt: StateFlow<IncomingOfferPrompt?> = _incomingPrompt.asStateFlow()

    private val _activeInterstitialAd = MutableStateFlow<ActiveInterstitialAd?>(null)
    val activeInterstitialAd: StateFlow<ActiveInterstitialAd?> = _activeInterstitialAd.asStateFlow()

    private val _vaultUiState = MutableStateFlow(VaultUiState())
    val vaultUiState: StateFlow<VaultUiState> = _vaultUiState.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    private val _isPcShareActive = MutableStateFlow(false)
    val isPcShareActive: StateFlow<Boolean> = _isPcShareActive.asStateFlow()

    private val _pcPortalUrl = MutableStateFlow("")
    val pcPortalUrl: StateFlow<String> = _pcPortalUrl.asStateFlow()

    private val _pcShareStatus = MutableStateFlow("Tap Start PC Hub to share files between Windows PCs and your phone")
    val pcShareStatus: StateFlow<String> = _pcShareStatus.asStateFlow()

    private val _connectedPcClients = MutableStateFlow<List<ConnectedPcClient>>(emptyList())
    val connectedPcClients: StateFlow<List<ConnectedPcClient>> = _connectedPcClients.asStateFlow()

    private val _pcQrBitmap = MutableStateFlow<Bitmap?>(null)
    val pcQrBitmap: StateFlow<Bitmap?> = _pcQrBitmap.asStateFlow()

    private val _liveSpeedTest = MutableStateFlow<LiveSpeedTestSample?>(null)
    val liveSpeedTest: StateFlow<LiveSpeedTestSample?> = _liveSpeedTest.asStateFlow()

    private val _speedTestHistory = MutableStateFlow<List<SpeedTestRecord>>(emptyList())
    val speedTestHistory: StateFlow<List<SpeedTestRecord>> = _speedTestHistory.asStateFlow()

    private val _activeRelays = MutableStateFlow<List<DirectRelayInfo>>(emptyList())
    val activeRelays: StateFlow<List<DirectRelayInfo>> = _activeRelays.asStateFlow()

    val webSharedFiles: StateFlow<List<WebSharedFile>> = combine(
        stagedFiles,
        vaultFiles
    ) { staged, vault ->
        val stagedItems = staged.map {
            WebSharedFile(
                id = it.id,
                name = it.displayName,
                mimeType = it.mimeType,
                sizeBytes = it.sizeBytes,
                category = it.category,
                sourceLabel = "Queued",
                uri = it.uri
            )
        }
        val vaultItems = vault.mapNotNull { rec ->
            val path = rec.localPath ?: return@mapNotNull null
            val f = File(path)
            if (!f.exists() || !f.canRead()) return@mapNotNull null
            WebSharedFile(
                id = "vault_${rec.id}",
                name = rec.fileName,
                mimeType = rec.mimeType,
                sizeBytes = rec.totalBytes,
                category = FileCategory.fromId(rec.categoryId),
                sourceLabel = if (rec.peerFingerprint == "LAN-PC") rec.peerName else "Vault",
                localFile = f
            )
        }
        stagedItems + vaultItems
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val pausedTransferIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledTransferIds = ConcurrentHashMap.newKeySet<String>()
    private var serverJob: Job? = null
    private var sendJob: Job? = null
    private var webServerJob: Job? = null

    private val transferEngine = SocketTransferEngine(
        context = appContext,
        identityProvider = { identityKeyPair },
        deviceNameProvider = { settings.value.deviceName }
    )

    private val webDropServer = WebDropServer(
        context = appContext,
        deviceNameProvider = { settings.value.deviceName },
        sharedFilesProvider = { webSharedFiles.value }
    )

    init {
        wifiDirectManager.start()
        refreshPairingQr()
    }

    override fun onCleared() {
        serverJob?.cancel()
        sendJob?.cancel()
        webServerJob?.cancel()
        transferEngine.stopServer()
        webDropServer.stop()
        wifiDirectManager.stop()
        TransferForegroundService.stop(appContext)
        super.onCleared()
    }

    fun togglePcShare() {
        if (_isPcShareActive.value) stopPcShare() else startPcShare()
    }

    fun startPcShare() {
        if (webDropServer.isRunning()) return
        webServerJob = viewModelScope.launch {
            webDropServer.start(
                onStateChanged = { running, url, message ->
                    _isPcShareActive.value = running
                    _pcPortalUrl.value = url
                    _pcShareStatus.value = message
                    if (running && url.isNotBlank()) {
                        viewModelScope.launch(Dispatchers.Default) {
                            _pcQrBitmap.value = QrPairingManager.generateQrBitmap(url, 480)
                        }
                        TransferForegroundService.updateProgress(
                            appContext,
                            title = "BeamDrop PC-to-PC Hub active",
                            subtitle = url,
                            progressPercent = 0,
                            indeterminate = true
                        )
                    } else {
                        _pcQrBitmap.value = null
                        TransferForegroundService.stop(appContext)
                    }
                },
                onPeersUpdated = { peers ->
                    _connectedPcClients.value = peers
                },
                onUploadProgress = { event ->
                    repository.applyProgressEvent(event, direction = "RECEIVE")
                    if (event.status == "COMPLETED") {
                        _toastMessages.tryEmit("Shared ${event.fileName} from ${event.peerName} → Vault & other PCs")
                    }
                },
                onDownloadCompleted = { fileName, clientLabel ->
                    _toastMessages.tryEmit("Sent $fileName to $clientLabel")
                },
                onSpeedProgress = { sample ->
                    _liveSpeedTest.value = sample
                },
                onSpeedHistoryUpdated = { history ->
                    _speedTestHistory.value = history
                    history.firstOrNull()?.let { latest ->
                        _toastMessages.tryEmit(
                            "Speed test (${latest.peerName}): ↓ ${"%.1f".format(latest.downloadMbps)} • ↑ ${"%.1f".format(latest.uploadMbps)} Mbps"
                        )
                    }
                },
                onRelaysUpdated = { relays ->
                    _activeRelays.value = relays
                },
                onRelayCompleted = { info ->
                    _toastMessages.tryEmit(
                        "Relayed ${info.fileName} (${FileCategorizer.formatBytes(info.totalBytes)}) directly: ${info.senderName} → ${info.receiverName ?: "PC"} (0 B stored)"
                    )
                }
            )
        }
    }

    fun stopPcShare() {
        webServerJob?.cancel()
        webDropServer.stop()
        _isPcShareActive.value = false
        _pcPortalUrl.value = ""
        _pcQrBitmap.value = null
        _connectedPcClients.value = emptyList()
        _liveSpeedTest.value = null
        _activeRelays.value = emptyList()
        _pcShareStatus.value = "PC Web Hub stopped"
        TransferForegroundService.stop(appContext)
    }

    fun regeneratePcShareLink() {
        webDropServer.regenerateToken()
        _connectedPcClients.value = emptyList()
        _liveSpeedTest.value = null
        _speedTestHistory.value = emptyList()
        _activeRelays.value = emptyList()
        if (_isPcShareActive.value) {
            val url = webDropServer.getPortalUrl()
            _pcPortalUrl.value = url
            viewModelScope.launch(Dispatchers.Default) {
                _pcQrBitmap.value = QrPairingManager.generateQrBitmap(url, 480)
            }
            _toastMessages.tryEmit("Generated a fresh private PC Hub link")
        }
    }

    fun clearSpeedTestHistory() {
        webDropServer.clearSpeedHistory()
        _speedTestHistory.value = emptyList()
        _toastMessages.tryEmit("Cleared speed test history")
    }

    fun cancelDirectRelay(id: String) {
        if (webDropServer.cancelRelay(id)) {
            _toastMessages.tryEmit("Cancelled direct PC-to-PC relay")
        }
    }

    fun startPeerDiscovery() {
        wifiDirectManager.startDiscovery(settings.value.deviceName)
    }

    fun stopPeerDiscovery() {
        wifiDirectManager.stopDiscovery()
    }

    fun selectPeer(peer: DiscoveredPeer) {
        _selectedPeer.value = peer
        wifiDirectManager.connectToPeer(peer) { _, message ->
            _toastMessages.tryEmit(message)
        }
    }

    fun pairManuallyByIp(ipInput: String, portInput: String, label: String) {
        val ip = ipInput.trim()
        val port = portInput.trim().toIntOrNull() ?: TransferProtocol.DEFAULT_PORT
        if (!QrPairingManager.isAllowedLocalIpv4(ip) || port !in 1024..65535) {
            _toastMessages.tryEmit("Enter a valid local Wi-Fi IP (e.g. 192.168.1.42) and port")
            return
        }
        val peer = DiscoveredPeer(
            id = "manual_${ip}_$port",
            name = label.trim().ifBlank { "Local Peer" },
            subtitle = "Direct LAN • $ip:$port",
            address = ip,
            ipAddress = ip,
            port = port,
            transport = PeerTransport.QR_PAIRED,
            isConnected = true
        )
        _selectedPeer.value = peer
        viewModelScope.launch {
            repository.saveTrustedPeer(
                TrustedPeerEntity(
                    id = peer.id,
                    displayName = peer.name,
                    lastIp = ip,
                    lastPort = port,
                    fingerprint = peer.fingerprint.orEmpty()
                )
            )
        }
        _toastMessages.tryEmit("Paired with ${peer.name} ($ip:$port)")
    }

    fun handleQrScanResult(rawPayload: String): Boolean {
        val parsed = PairingPayload.parse(rawPayload)
        if (parsed == null) {
            _toastMessages.tryEmit("Invalid BeamDrop QR code")
            return false
        }
        val peer = wifiDirectManager.registerQrPairedPeer(parsed)
        _selectedPeer.value = peer
        viewModelScope.launch {
            repository.saveTrustedPeer(
                TrustedPeerEntity(
                    id = peer.id,
                    displayName = parsed.deviceName,
                    lastIp = parsed.ip,
                    lastPort = parsed.port,
                    fingerprint = parsed.fingerprint
                )
            )
        }
        _toastMessages.tryEmit("Zero-config paired with ${parsed.deviceName} (E2EE ready)")
        return true
    }

    fun stageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val batchId = UUID.randomUUID().toString()
            val added = uris.mapNotNull { uri -> queryOutgoingItem(uri, batchId) }
            if (added.isNotEmpty()) {
                _stagedFiles.update { current ->
                    val existingUris = current.map { it.uri.toString() }.toSet()
                    current + added.filterNot { it.uri.toString() in existingUris }
                }
                _toastMessages.tryEmit("Added ${added.size} file${if (added.size == 1) "" else "s"} to encrypted queue")
            }
        }
    }

    fun loadShareableApps() {
        if (_shareableApps.value.isNotEmpty()) return
        _isLoadingApps.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val apps = AppShareHelper.loadLaunchableApps(appContext)
            _shareableApps.value = apps
            _isLoadingApps.value = false
        }
    }

    /**
     * Stages an installed app APK for sharing and triggers the explicitly requested
     * "app selected" interstitial ad placement to monetize the platform.
     */
    fun selectAppToShare(app: ShareableAppInfo) {
        val batchId = UUID.randomUUID().toString()
        val item = OutgoingFileItem(
            batchId = batchId,
            uri = app.toUri(),
            displayName = E2eeEngine.sanitizeFileName("${app.appName}_${app.versionName}.apk"),
            mimeType = "application/vnd.android.package-archive",
            sizeBytes = app.sizeBytes,
            category = FileCategory.APPS
        )
        _stagedFiles.update { current ->
            if (current.any { it.uri == item.uri }) current else current + item
        }
        triggerAdImpression(AdPlacement.APP_SELECTED, showInterstitial = true, contextLabel = app.appName)
        _toastMessages.tryEmit("${app.appName} queued for E2EE sharing")
    }

    fun removeStagedFile(id: String) {
        _stagedFiles.update { list -> list.filterNot { it.id == id } }
    }

    fun clearStagedFiles() {
        _stagedFiles.value = emptyList()
    }

    fun sendStagedFiles() {
        val items = _stagedFiles.value
        val peer = _selectedPeer.value
        if (items.isEmpty()) {
            _toastMessages.tryEmit("Add at least one file or app to send")
            return
        }
        if (peer == null) {
            _toastMessages.tryEmit("Select a nearby device or scan a QR code first")
            return
        }
        val targetIp = peer.ipAddress ?: wifiDirectManager.connectionInfo.value?.groupOwnerAddress?.hostAddress
        if (targetIp.isNullOrBlank()) {
            _toastMessages.tryEmit("Still negotiating Wi-Fi Direct IP — or pair via QR code")
            return
        }
        launchBatchSend(items, peer.name, targetIp, peer.port)
        _stagedFiles.value = emptyList()
    }

    private fun launchBatchSend(
        items: List<OutgoingFileItem>,
        peerName: String,
        hostIp: String,
        port: Int
    ) {
        val chunkSizeBytes = settings.value.chunkSizeKb * 1024
        viewModelScope.launch {
            items.forEach { item ->
                pausedTransferIds.remove(item.id)
                cancelledTransferIds.remove(item.id)
                repository.recordOutgoing(
                    TransferRecordEntity(
                        id = item.id,
                        batchId = item.batchId,
                        fileName = item.displayName,
                        sourceUri = item.uri.toString(),
                        mimeType = item.mimeType,
                        categoryId = item.category.id,
                        direction = "SEND",
                        totalBytes = item.sizeBytes,
                        transferredBytes = item.resumeFromBytes,
                        status = "QUEUED",
                        peerName = peerName,
                        peerIp = hostIp,
                        peerPort = port,
                        encrypted = true
                    )
                )
            }
        }

        TransferForegroundService.updateProgress(
            appContext,
            title = "Sending ${items.size} encrypted file${if (items.size == 1) "" else "s"}",
            subtitle = "Connecting to $peerName via AES-256-GCM",
            progressPercent = 0,
            indeterminate = true
        )

        sendJob = viewModelScope.launch {
            transferEngine.sendBatch(
                hostIp = hostIp,
                port = port,
                peerName = peerName,
                items = items,
                chunkSizeBytes = chunkSizeBytes,
                isPaused = { pausedTransferIds.contains(it) },
                isCancelled = { cancelledTransferIds.contains(it) },
                onProgress = { event ->
                    repository.applyProgressEvent(event, direction = "SEND", peerIp = hostIp, peerPort = port)
                    val percent = if (event.totalBytes > 0) {
                        ((event.transferredBytes * 100L) / event.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                    if (event.status == "TRANSFERRING") {
                        TransferForegroundService.updateProgress(
                            appContext,
                            title = "Sending ${event.fileName}",
                            subtitle = "${FileCategorizer.formatSpeed(event.speedBytesPerSec)} • E2EE AES-256-GCM",
                            progressPercent = percent
                        )
                    }
                }
            )
            TransferForegroundService.stop(appContext)
        }
    }

    fun pauseTransfer(record: TransferRecordEntity) {
        pausedTransferIds.add(record.id)
        viewModelScope.launch { repository.setStatus(record.id, "PAUSED") }
        _toastMessages.tryEmit("Paused ${record.fileName} — resume anytime")
    }

    fun cancelTransfer(record: TransferRecordEntity) {
        cancelledTransferIds.add(record.id)
        viewModelScope.launch { repository.setStatus(record.id, "CANCELLED") }
        TransferForegroundService.stop(appContext)
    }

    fun resumeTransfer(record: TransferRecordEntity) {
        if (record.direction == "SEND" && !record.sourceUri.isNullOrBlank() && !record.peerIp.isNullOrBlank()) {
            val item = OutgoingFileItem(
                id = record.id,
                batchId = record.batchId,
                uri = Uri.parse(record.sourceUri),
                displayName = record.fileName,
                mimeType = record.mimeType,
                sizeBytes = record.totalBytes,
                category = FileCategory.fromId(record.categoryId),
                resumeFromBytes = record.transferredBytes
            )
            launchBatchSend(listOf(item), record.peerName, record.peerIp, record.peerPort)
            _toastMessages.tryEmit("Resuming ${record.fileName} from ${FileCategorizer.formatBytes(record.transferredBytes)}")
        } else {
            if (!_isReceiverActive.value) startReceiving()
            _toastMessages.tryEmit("Receiver listening — sender can resume ${record.fileName} from ${FileCategorizer.formatBytes(record.transferredBytes)}")
        }
    }

    fun toggleReceiver() {
        if (_isReceiverActive.value) stopReceiving() else startReceiving()
    }

    fun startReceiving() {
        if (transferEngine.isServerRunning()) return
        _localIp.value = QrPairingManager.getLocalWifiIpAddress()
        wifiDirectManager.createWifiDirectGroup()
        wifiDirectManager.startAdvertising(settings.value.deviceName, TransferProtocol.DEFAULT_PORT)
        refreshPairingQr()

        serverJob = viewModelScope.launch {
            transferEngine.startServer(
                port = TransferProtocol.DEFAULT_PORT,
                onServerStateChanged = { running, msg ->
                    _isReceiverActive.value = running
                    _receiverStatus.value = msg
                },
                onIncomingOffer = { peerName, fileName, sizeBytes, sasCode, fingerprint ->
                    if (settings.value.autoAcceptQrPeers && !settings.value.alwaysVerifySas) {
                        true
                    } else {
                        val decision = CompletableDeferred<Boolean>()
                        _incomingPrompt.value = IncomingOfferPrompt(
                            peerName = peerName,
                            fileName = fileName,
                            sizeBytes = sizeBytes,
                            sasCode = sasCode,
                            fingerprint = fingerprint,
                            decision = decision
                        )
                        try {
                            decision.await()
                        } finally {
                            _incomingPrompt.value = null
                        }
                    }
                },
                onProgress = { event ->
                    repository.applyProgressEvent(event, direction = "RECEIVE")
                    val percent = if (event.totalBytes > 0) {
                        ((event.transferredBytes * 100L) / event.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                    when (event.status) {
                        "TRANSFERRING" -> TransferForegroundService.updateProgress(
                            appContext,
                            title = "Receiving ${event.fileName}",
                            subtitle = "${FileCategorizer.formatSpeed(event.speedBytesPerSec)} • ${event.category.label}",
                            progressPercent = percent
                        )
                        "COMPLETED" -> {
                            TransferForegroundService.stop(appContext)
                            _toastMessages.tryEmit("Saved ${event.fileName} to ${event.category.label}")
                        }
                        "PAUSED" -> TransferForegroundService.stop(appContext)
                    }
                }
            )
        }
    }

    fun stopReceiving() {
        serverJob?.cancel()
        transferEngine.stopServer()
        wifiDirectManager.stopAdvertising()
        _isReceiverActive.value = false
        _receiverStatus.value = "Receiver paused"
        TransferForegroundService.stop(appContext)
    }

    fun respondToIncomingOffer(accepted: Boolean) {
        _incomingPrompt.value?.decision?.complete(accepted)
        _incomingPrompt.value = null
    }

    fun refreshPairingQr() {
        viewModelScope.launch(Dispatchers.Default) {
            val ip = QrPairingManager.getLocalWifiIpAddress()
            val pin = generatePin()
            val payload = PairingPayload(
                ip = ip,
                port = TransferProtocol.DEFAULT_PORT,
                deviceName = settings.value.deviceName,
                publicKeyBase64 = E2eeEngine.encodePublicKey(identityKeyPair.public),
                fingerprint = _deviceFingerprint.value,
                pin = pin
            )
            val bitmap = QrPairingManager.generateQrBitmap(payload.toJsonString(), 640)
            _localIp.value = ip
            _pairingPin.value = pin
            _pairingQrBitmap.value = bitmap
        }
    }

    fun rotateIdentityKeyPair() {
        identityKeyPair = E2eeEngine.generateIdentityKeyPair()
        _deviceFingerprint.value = E2eeEngine.fingerprintOf(identityKeyPair.public)
        refreshPairingQr()
        _toastMessages.tryEmit("Generated fresh ECDH P-256 identity key")
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun cycleThemeDarkLight() {
        val next = if (settings.value.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        setThemeMode(next)
    }

    fun setDeviceName(name: String) {
        viewModelScope.launch {
            preferences.setDeviceName(name)
            refreshPairingQr()
        }
    }

    fun setChunkSizeKb(kb: Int) {
        viewModelScope.launch { preferences.setChunkSizeKb(kb) }
    }

    fun setAutoAcceptQr(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoAcceptQr(enabled) }
    }

    fun setAutoResume(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoResume(enabled) }
    }

    fun setAlwaysVerifySas(enabled: Boolean) {
        viewModelScope.launch { preferences.setAlwaysVerifySas(enabled) }
    }

    fun deleteTransferRecord(record: TransferRecordEntity, deleteFile: Boolean) {
        viewModelScope.launch {
            repository.deleteTransfer(record, deleteFile)
            _toastMessages.tryEmit("Removed ${record.fileName}")
        }
    }

    fun clearCompletedTransfers() {
        viewModelScope.launch {
            repository.clearCompleted()
            _toastMessages.tryEmit("Cleared completed transfer history")
        }
    }

    fun selectVaultCategory(category: FileCategory?) {
        _vaultUiState.update { it.copy(selectedCategory = category) }
    }

    fun updateVaultSearch(query: String) {
        _vaultUiState.update { it.copy(searchQuery = query) }
    }

    fun toggleVaultSort() {
        _vaultUiState.update { it.copy(sortBySizeDesc = !it.sortBySizeDesc) }
    }

    fun triggerAdImpression(
        placement: AdPlacement,
        showInterstitial: Boolean = false,
        contextLabel: String = ""
    ) {
        viewModelScope.launch { preferences.incrementAdImpressions() }
        if (showInterstitial) {
            _activeInterstitialAd.value = ActiveInterstitialAd(
                placement = placement,
                triggeredForLabel = contextLabel
            )
        }
    }

    fun dismissInterstitialAd() {
        _activeInterstitialAd.value = null
    }

    fun completeOnboarding() {
        viewModelScope.launch { preferences.setOnboardingCompleted(true) }
    }

    fun removeTrustedPeer(id: String) {
        viewModelScope.launch {
            repository.removeTrustedPeer(id)
            _toastMessages.tryEmit("Removed trusted peer")
        }
    }

    fun pairWithTrustedPeer(trusted: TrustedPeerEntity) {
        val peer = DiscoveredPeer(
            id = trusted.id,
            name = trusted.displayName,
            subtitle = "Trusted • ${trusted.lastIp}:${trusted.lastPort}",
            address = trusted.lastIp,
            ipAddress = trusted.lastIp,
            port = trusted.lastPort,
            transport = PeerTransport.QR_PAIRED,
            fingerprint = trusted.fingerprint.takeIf { it.isNotBlank() },
            isConnected = true
        )
        _selectedPeer.value = peer
        _toastMessages.tryEmit("Selected trusted peer ${trusted.displayName}")
    }

    fun showMessage(msg: String) {
        _toastMessages.tryEmit(msg)
    }

    private suspend fun queryOutgoingItem(uri: Uri, batchId: String): OutgoingFileItem? =
        withContext(Dispatchers.IO) {
            if (uri.scheme == "file") {
                val file = uri.path?.let { File(it) } ?: return@withContext null
                val name = E2eeEngine.sanitizeFileName(file.name)
                return@withContext OutgoingFileItem(
                    batchId = batchId,
                    uri = uri,
                    displayName = name,
                    mimeType = "application/octet-stream",
                    sizeBytes = file.length(),
                    category = FileCategorizer.categorize(name, null)
                )
            }
            var displayName = "shared_file"
            var sizeBytes = 0L
            runCatching {
                appContext.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
            val mimeType = appContext.contentResolver.getType(uri) ?: "application/octet-stream"
            val safeName = E2eeEngine.sanitizeFileName(displayName)
            OutgoingFileItem(
                batchId = batchId,
                uri = uri,
                displayName = safeName,
                mimeType = mimeType,
                sizeBytes = sizeBytes.coerceAtLeast(0L),
                category = FileCategorizer.categorize(safeName, mimeType)
            )
        }

    private fun generatePin(): String {
        val num = java.security.SecureRandom().nextInt(900_000) + 100_000
        return num.toString()
    }
}
