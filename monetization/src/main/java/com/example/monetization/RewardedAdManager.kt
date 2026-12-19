package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.rewarded.OnUserEarnedRewardListener
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardItem
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAd
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAdEventCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Isolated optional Rewarded Ad controller using GMA Next-Gen SDK.
 * Strictly respects:
 * - Zero ads initialized, loaded, or shown when [EntitlementSnapshot.adsRemoved] is true (Lifetime/Sub).
 * - Never interrupts active sound masking or live audio engine playback.
 * - Grants 24h trial entitlement ONLY upon verified [OnUserEarnedRewardListener] callback.
 */
class RewardedAdManager(
  context: Context,
  private val entitlementManager: EntitlementManager,
) {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val _uiState = MutableStateFlow(RewardedAdUiState())
  val uiState: StateFlow<RewardedAdUiState> = _uiState.asStateFlow()

  @Volatile private var sdkInitialized = false
  @Volatile private var sdkInitializing = false
  @Volatile private var rewardedAd: RewardedAd? = null

  fun clearIfAdsRemoved() {
    if (entitlementManager.snapshot.value.adsRemoved) {
      rewardedAd = null
      _uiState.value = RewardedAdUiState(AdLoadStatus.IDLE, null)
    }
  }

  fun initializeIfEligible() {
    if (entitlementManager.snapshot.value.adsRemoved) {
      clearIfAdsRemoved()
      return
    }
    if (sdkInitialized) {
      loadRewardedAd()
      return
    }
    if (sdkInitializing) return
    sdkInitializing = true
    _uiState.value = RewardedAdUiState(AdLoadStatus.LOADING, "Preparing rewarded preview...")
    scope.launch {
      runCatching {
        MobileAds.initialize(
          appContext,
          InitializationConfig.Builder(BuildConfig.ADMOB_APP_ID).build(),
        ) {
          sdkInitializing = false
          sdkInitialized = true
          loadRewardedAd()
        }
      }.onFailure { err ->
        sdkInitializing = false
        Log.w(TAG, "MobileAds initialization skipped/unavailable", err)
        _uiState.value =
          RewardedAdUiState(
            status = AdLoadStatus.UNAVAILABLE,
            statusMessage = "Rewarded video service is offline or unavailable right now.",
          )
      }
    }
  }

  fun loadRewardedAd() {
    if (entitlementManager.snapshot.value.adsRemoved) {
      clearIfAdsRemoved()
      return
    }
    if (!sdkInitialized) {
      initializeIfEligible()
      return
    }
    if (_uiState.value.status == AdLoadStatus.LOADING || rewardedAd != null) return
    _uiState.value = RewardedAdUiState(AdLoadStatus.LOADING, "Preparing rewarded preview...")

    runCatching {
      RewardedAd.load(
        AdRequest.Builder(BuildConfig.ADMOB_REWARDED_UNIT_ID).build(),
        object : AdLoadCallback<RewardedAd> {
          override fun onAdLoaded(ad: RewardedAd) {
            rewardedAd = ad
            _uiState.value = RewardedAdUiState(AdLoadStatus.READY, "24h unlock video ready")
          }

          override fun onAdFailedToLoad(adError: LoadAdError) {
            rewardedAd = null
            _uiState.value =
              RewardedAdUiState(
                status = AdLoadStatus.UNAVAILABLE,
                statusMessage = "Ad unavailable right now (${adError.message}).",
              )
          }
        },
      )
    }.onFailure { err ->
      rewardedAd = null
      _uiState.value =
        RewardedAdUiState(
          status = AdLoadStatus.UNAVAILABLE,
          statusMessage = err.message ?: "Unable to load rewarded ad while offline.",
        )
    }
  }

  fun showRewardedAd(
    activity: Activity,
    isAudioPlaying: Boolean,
    onBlocked: (String) -> Unit,
    onUnlocked: () -> Unit,
  ) {
    if (entitlementManager.snapshot.value.adsRemoved) {
      onBlocked("Lifetime Pro is already active — ads are permanently disabled.")
      return
    }
    if (isAudioPlaying) {
      onBlocked("Pause active audio playback before launching a rewarded video.")
      return
    }
    val ad = rewardedAd
    if (ad == null) {
      loadRewardedAd()
      onBlocked("Rewarded video is still loading or unavailable offline.")
      return
    }

    ad.adEventCallback =
      object : RewardedAdEventCallback {
        override fun onAdShowedFullScreenContent() {
          _uiState.value = RewardedAdUiState(AdLoadStatus.SHOWING, null)
        }

        override fun onAdDismissedFullScreenContent() {
          rewardedAd = null
          _uiState.value = RewardedAdUiState(AdLoadStatus.IDLE, null)
          loadRewardedAd()
        }

        override fun onAdFailedToShowFullScreenContent(
          fullScreenContentError: FullScreenContentError,
        ) {
          rewardedAd = null
          _uiState.value =
            RewardedAdUiState(
              status = AdLoadStatus.UNAVAILABLE,
              statusMessage = fullScreenContentError.message,
            )
        }

        override fun onAdImpression() = Unit

        override fun onAdClicked() = Unit
      }

    ad.show(
      activity,
      object : OnUserEarnedRewardListener {
        override fun onUserEarnedReward(reward: RewardItem) {
          entitlementManager.grantTemporaryUnlockFromReward()
          onUnlocked()
        }
      },
    )
  }

  companion object {
    private const val TAG = "SonicShieldAds"
  }
}
