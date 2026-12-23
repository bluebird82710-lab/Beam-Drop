package com.example.transfer

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address

enum class PeerTransport {
    WIFI_DIRECT,
    LOCAL_NSD,
    QR_PAIRED
}

data class DiscoveredPeer(
    val id: String,
    val name: String,
    val subtitle: String,
    val address: String,
    val ipAddress: String? = null,
    val port: Int = TransferProtocol.DEFAULT_PORT,
    val transport: PeerTransport,
    val publicKeyBase64: String? = null,
    val fingerprint: String? = null,
    val isConnected: Boolean = false
)

/**
 * Manages real Android Wi-Fi Direct (WifiP2pManager) discovery, group creation, and
 * companion LAN NSD (_beamdrop._tcp.) discovery for zero-config peer finding.
 */
class WifiDirectManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val p2pManager: WifiP2pManager? =
        appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val nsdManager: NsdManager? =
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _isWifiP2pEnabled = MutableStateFlow(false)
    val isWifiP2pEnabled: StateFlow<Boolean> = _isWifiP2pEnabled.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _connectionInfo = MutableStateFlow<WifiP2pInfo?>(null)
    val connectionInfo: StateFlow<WifiP2pInfo?> = _connectionInfo.asStateFlow()

    private val _statusMessage = MutableStateFlow("Ready to scan nearby devices")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private var receiverRegistered = false
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var isAdvertisingNsd = false

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    _isWifiP2pEnabled.value = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    requestPeersSafely()
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val mgr = p2pManager ?: return
                    val ch = channel ?: return
                    runCatching {
                        mgr.requestConnectionInfo(ch) { info ->
                            _connectionInfo.value = info
                            if (info != null && info.groupFormed) {
                                val role = if (info.isGroupOwner) "Group Owner" else "Peer Connected"
                                val ownerIp = info.groupOwnerAddress?.hostAddress
                                _statusMessage.value = "Wi-Fi Direct: $role${ownerIp?.let { " ($it)" } ?: ""}"
                                if (!info.isGroupOwner && ownerIp != null) {
                                    upsertPeer(
                                        DiscoveredPeer(
                                            id = "p2p_go_$ownerIp",
                                            name = "Connected Wi-Fi Direct Host",
                                            subtitle = "Direct P2P • $ownerIp",
                                            address = ownerIp,
                                            ipAddress = ownerIp,
                                            port = TransferProtocol.DEFAULT_PORT,
                                            transport = PeerTransport.WIFI_DIRECT,
                                            isConnected = true
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun start() {
        val mgr = p2pManager
        if (mgr != null && channel == null) {
            channel = runCatching {
                mgr.initialize(appContext, Looper.getMainLooper(), null)
            }.getOrNull()
        }
        if (!receiverRegistered) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.registerReceiver(p2pReceiver, intentFilter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    appContext.registerReceiver(p2pReceiver, intentFilter)
                }
                receiverRegistered = true
            }
        }
    }

    fun stop() {
        stopDiscovery()
        stopAdvertising()
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(p2pReceiver) }
            receiverRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(localServiceName: String) {
        start()
        _isDiscovering.value = true
        _statusMessage.value = "Scanning Wi-Fi Direct & local Wi-Fi..."

        // 1. Wi-Fi Direct P2P peer discovery
        val mgr = p2pManager
        val ch = channel
        if (mgr != null && ch != null) {
            runCatching {
                mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _statusMessage.value = "Wi-Fi Direct radar active"
                        requestPeersSafely()
                    }

                    override fun onFailure(reason: Int) {
                        val reasonText = when (reason) {
                            WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct unavailable on this radio; using LAN scan"
                            WifiP2pManager.BUSY -> "Wi-Fi Direct busy; listening on LAN"
                            else -> "Scanning local Wi-Fi subnet..."
                        }
                        _statusMessage.value = reasonText
                    }
                })
            }.onFailure {
                _statusMessage.value = "Grant Nearby Wi-Fi permission for Direct radar"
            }
        }

        // 2. Companion NSD discovery over same Wi-Fi network
        startNsdDiscovery(localServiceName)
    }

    fun stopDiscovery() {
        _isDiscovering.value = false
        val mgr = p2pManager
        val ch = channel
        if (mgr != null && ch != null) {
            runCatching { mgr.stopPeerDiscovery(ch, null) }
        }
        nsdDiscoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        nsdDiscoveryListener = null
    }

    @SuppressLint("MissingPermission")
    fun createWifiDirectGroup() {
        start()
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _statusMessage.value = "Wi-Fi Direct receiver group created"
                }

                override fun onFailure(reason: Int) {
                    _statusMessage.value = "Listening on local Wi-Fi (${QrPairingManager.getLocalWifiIpAddress()})"
                }
            })
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(peer: DiscoveredPeer, onResult: (Boolean, String) -> Unit) {
        if (peer.ipAddress != null && QrPairingManager.isAllowedLocalIpv4(peer.ipAddress)) {
            _statusMessage.value = "Paired with ${peer.name}"
            onResult(true, "Ready to stream encrypted files to ${peer.ipAddress}")
            return
        }
        val mgr = p2pManager
        val ch = channel
        if (mgr == null || ch == null) {
            onResult(false, "Wi-Fi Direct service unavailable on this device")
            return
        }
        val config = WifiP2pConfig().apply {
            deviceAddress = peer.address
            wps.setup = WpsInfo.PBC
        }
        runCatching {
            mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _statusMessage.value = "Connecting to ${peer.name} via Wi-Fi Direct..."
                    onResult(true, "Wi-Fi Direct handshake initiated with ${peer.name}")
                }

                override fun onFailure(reason: Int) {
                    onResult(false, "Could not connect (code $reason). Try QR pairing instead.")
                }
            })
        }.onFailure {
            onResult(false, "Nearby Wi-Fi permission required to connect")
        }
    }

    fun registerQrPairedPeer(payload: PairingPayload): DiscoveredPeer {
        val peer = DiscoveredPeer(
            id = "qr_${payload.ip}_${payload.port}",
            name = payload.deviceName,
            subtitle = "QR Verified • ${payload.ip}:${payload.port}",
            address = payload.ip,
            ipAddress = payload.ip,
            port = payload.port,
            transport = PeerTransport.QR_PAIRED,
            publicKeyBase64 = payload.publicKeyBase64,
            fingerprint = payload.fingerprint,
            isConnected = true
        )
        upsertPeer(peer)
        _statusMessage.value = "QR paired with ${payload.deviceName}"
        return peer
    }

    fun startAdvertising(deviceName: String, port: Int) {
        if (isAdvertisingNsd) return
        val mgr = nsdManager ?: return
        val safeName = "BeamDrop-${deviceName.replace(Regex("[^A-Za-z0-9-]"), "").take(18)}"
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = safeName
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                isAdvertisingNsd = true
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                isAdvertisingNsd = false
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                isAdvertisingNsd = false
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdRegistrationListener = listener
        runCatching { mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stopAdvertising() {
        val listener = nsdRegistrationListener ?: return
        runCatching { nsdManager?.unregisterService(listener) }
        nsdRegistrationListener = null
        isAdvertisingNsd = false
    }

    @SuppressLint("MissingPermission")
    private fun requestPeersSafely() {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.requestPeers(ch) { peerList ->
                val mapped = peerList.deviceList.map { device ->
                    DiscoveredPeer(
                        id = "p2p_${device.deviceAddress}",
                        name = device.deviceName.ifBlank { "Nearby Android" },
                        subtitle = "Wi-Fi Direct • ${p2pStatusLabel(device.status)}",
                        address = device.deviceAddress,
                        transport = PeerTransport.WIFI_DIRECT,
                        isConnected = device.status == WifiP2pDevice.CONNECTED
                    )
                }
                _peers.update { existing ->
                    val nonP2p = existing.filter { it.transport != PeerTransport.WIFI_DIRECT }
                    (mapped + nonP2p).distinctBy { it.id }
                }
            }
        }
    }

    private fun startNsdDiscovery(localServiceName: String) {
        val mgr = nsdManager ?: return
        nsdDiscoveryListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        val selfPrefix = "BeamDrop-${localServiceName.replace(Regex("[^A-Za-z0-9-]"), "").take(18)}"
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("beamdrop")) return
                if (serviceInfo.serviceName == selfPrefix) return
                runCatching {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = info.host
                            if (host is Inet4Address) {
                                val ip = host.hostAddress ?: return
                                if (!QrPairingManager.isAllowedLocalIpv4(ip)) return
                                upsertPeer(
                                    DiscoveredPeer(
                                        id = "nsd_${info.serviceName}_$ip",
                                        name = info.serviceName.removePrefix("BeamDrop-").ifBlank { "Local Peer" },
                                        subtitle = "Local Wi-Fi • $ip:${info.port}",
                                        address = ip,
                                        ipAddress = ip,
                                        port = info.port,
                                        transport = PeerTransport.LOCAL_NSD
                                    )
                                )
                            }
                        }
                    })
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _peers.update { list -> list.filterNot { it.id.startsWith("nsd_${serviceInfo.serviceName}_") } }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { mgr.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { mgr.stopServiceDiscovery(this) }
            }
        }
        nsdDiscoveryListener = listener
        runCatching { mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun upsertPeer(peer: DiscoveredPeer) {
        _peers.update { list ->
            val filtered = list.filterNot { it.id == peer.id }
            listOf(peer) + filtered
        }
    }

    private fun p2pStatusLabel(status: Int): String = when (status) {
        WifiP2pDevice.CONNECTED -> "Connected"
        WifiP2pDevice.INVITED -> "Invited"
        WifiP2pDevice.AVAILABLE -> "Available"
        WifiP2pDevice.FAILED -> "Failed"
        else -> "Nearby"
    }

    companion object {
        const val SERVICE_TYPE = "_beamdrop._tcp."
    }
}
