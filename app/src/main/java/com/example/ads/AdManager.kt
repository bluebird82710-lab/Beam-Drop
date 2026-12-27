package com.example.ads

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Live Google AdMob App ID and Ad Unit IDs for BeamDrop.
 */
object AdMobIds {
    const val APP_ID = "ca-app-pub-2463317071688739~6003327520"
    const val BANNER_TRANSFER = "ca-app-pub-2463317071688739/5314071548"
    const val BANNER_RECEIVE = "ca-app-pub-2463317071688739/6835550120"
    const val INTERSTITIAL_APP_SELECTED = "ca-app-pub-2463317071688739/4108801084"
    const val INTERSTITIAL_TRANSFER = "ca-app-pub-2463317071688739/4847167686"
    const val INTERSTITIAL_RECEIVE = "ca-app-pub-2463317071688739/3889309233"
}

enum class AdPlacement(
    val id: String,
    val label: String,
    val formatLabel: String,
    val adUnitId: String,
    val interstitialUnitId: String,
    val headline: String,
    val body: String,
    val advertiser: String,
    val ctaText: String
) {
    TRANSFER_OPEN(
        id = "transfer_open",
        label = "Transfer Section Ad",
        formatLabel = "Banner + Interstitial",
        adUnitId = AdMobIds.BANNER_TRANSFER,
        interstitialUnitId = AdMobIds.INTERSTITIAL_TRANSFER,
        headline = "Encrypted Cloud Backup Pro",
        body = "Keep zero-knowledge off-site copies of large media libraries alongside local Wi-Fi Direct transfers.",
        advertiser = "VaultCloud Sponsor",
        ctaText = "Learn More"
    ),
    APP_SELECTED(
        id = "app_selected",
        label = "App Selected Interstitial",
        formatLabel = "Interstitial Ad",
        adUnitId = AdMobIds.INTERSTITIAL_APP_SELECTED,
        interstitialUnitId = AdMobIds.INTERSTITIAL_APP_SELECTED,
        headline = "Turbo Wi-Fi 7 Mesh Router",
        body = "Unlock sustained multi-gigabit local speeds for batch APK & 4K video sharing across every room.",
        advertiser = "AeroMesh Hardware",
        ctaText = "Explore Specs"
    ),
    RECEIVE_OPEN(
        id = "receive_open",
        label = "Receive Section Ad",
        formatLabel = "Banner + Interstitial",
        adUnitId = AdMobIds.BANNER_RECEIVE,
        interstitialUnitId = AdMobIds.INTERSTITIAL_RECEIVE,
        headline = "CleanSpace File Organizer",
        body = "Auto-compress duplicate raw photos and archive large APKs directly inside your device storage.",
        advertiser = "CleanSpace Labs",
        ctaText = "Preview"
    )
}

data class ActiveInterstitialAd(
    val placement: AdPlacement,
    val triggeredForLabel: String,
    val shownAtMs: Long = System.currentTimeMillis()
)

data class AdMobStatus(
    val sdkInitialized: Boolean = false,
    val statusText: String = "Initializing AdMob SDK...",
    val interstitialLoadedCount: Int = 0
)

/**
 * Manages real Google Mobile Ads (AdMob) initialization, interstitial preloading,
 * and displaying ads for the Transfer, App Selected, and Receive placements.
 */
object AdMobController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val interstitials = mutableMapOf<AdPlacement, InterstitialAd?>()
    private val loadingPlacements = mutableSetOf<AdPlacement>()
    private var lastShownMs = 0L
    private const val MIN_INTERSTITIAL_INTERVAL_MS = 10_000L

    private val _status = MutableStateFlow(AdMobStatus())
    val status: StateFlow<AdMobStatus> = _status.asStateFlow()

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (_status.value.sdkInitialized) {
            preloadAll(appContext)
            return
        }
        scope.launch {
            runCatching {
                MobileAds.initialize(appContext) {
                    scope.launch(Dispatchers.Main) {
                        _status.value = _status.value.copy(
                            sdkInitialized = true,
                            statusText = "AdMob SDK Ready (Live IDs)"
                        )
                        preloadAll(appContext)
                    }
                }
            }.onFailure { err ->
                _status.value = AdMobStatus(
                    sdkInitialized = false,
                    statusText = "Offline / fallback ads active (${err.message ?: "unavailable"})",
                    interstitialLoadedCount = 0
                )
            }
        }
    }

    fun preloadAll(context: Context) {
        val appContext = context.applicationContext
        AdPlacement.entries.forEach { placement ->
            preloadInterstitial(appContext, placement)
        }
    }

    fun preloadInterstitial(context: Context, placement: AdPlacement) {
        val appContext = context.applicationContext
        scope.launch(Dispatchers.Main) {
            if (interstitials[placement] != null || loadingPlacements.contains(placement)) return@launch
            loadingPlacements.add(placement)
            runCatching {
                val request = AdRequest.Builder().build()
                InterstitialAd.load(
                    appContext,
                    placement.interstitialUnitId,
                    request,
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            loadingPlacements.remove(placement)
                            interstitials[placement] = ad
                            _status.value = _status.value.copy(
                                sdkInitialized = true,
                                statusText = "AdMob Live • Ads Ready",
                                interstitialLoadedCount = interstitials.values.count { it != null }
                            )
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            loadingPlacements.remove(placement)
                            interstitials[placement] = null
                            _status.value = _status.value.copy(
                                statusText = "AdMob Fallback (${error.code}: no fill)",
                                interstitialLoadedCount = interstitials.values.count { it != null }
                            )
                        }
                    }
                )
            }.onFailure {
                loadingPlacements.remove(placement)
            }
        }
    }

    /**
     * Attempts to show a real loaded AdMob [InterstitialAd].
     * Returns `true` if the native AdMob interstitial is being shown, or `false` if callers
     * should display the graceful fallback sponsored interstitial overlay instead.
     */
    fun showInterstitial(
        activity: Activity?,
        placement: AdPlacement,
        forceShow: Boolean = false,
        onDismissed: () -> Unit = {}
    ): Boolean {
        val now = System.currentTimeMillis()
        if (!forceShow && now - lastShownMs < MIN_INTERSTITIAL_INTERVAL_MS) {
            return false
        }
        val ad = interstitials[placement]
        if (activity == null || ad == null) {
            activity?.let { preloadInterstitial(it, placement) }
            return false
        }
        interstitials[placement] = null
        _status.value = _status.value.copy(
            interstitialLoadedCount = interstitials.values.count { it != null }
        )
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                lastShownMs = System.currentTimeMillis()
                preloadInterstitial(activity, placement)
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                preloadInterstitial(activity, placement)
                onDismissed()
            }
        }
        lastShownMs = now
        ad.show(activity)
        return true
    }
}
