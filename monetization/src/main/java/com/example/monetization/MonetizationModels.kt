package com.example.monetization

enum class EntitlementState(val label: String) {
  FREE("Free"),
  PREMIUM_TEMPORARY("24h Trial Pass"),
  PREMIUM_LIFETIME("Lifetime Pro"),
  PREMIUM_SUBSCRIPTION("Pro Subscription"),
  BILLING_PENDING("Purchase Pending"),
  BILLING_ERROR("Billing Unavailable"),
}

enum class FeatureId(
  val title: String,
  val description: String,
) {
  FULL_SOUND_LIBRARY(
    title = "Complete Ambient Library",
    description = "Monsoon, ocean surf, alpine wind, cabin sanctuary, mountain stream, and focus tones.",
  ),
  UNLIMITED_MIXER_LAYERS(
    title = "Multi-Layer Custom Mixer",
    description = "Blend up to 6 simultaneous acoustic layers with solo, mute, and fine level sculpting.",
  ),
  CUSTOM_MIXER_PRESETS(
    title = "Saved Custom Mix Presets",
    description = "Save and recall unlimited custom acoustic mixes locally.",
  ),
  PREMIUM_SOUND_PROFILES(
    title = "Specialized Sound Profiles",
    description = "Commute Shield, Tinnitus Ease, and Storm Sanctuary acoustic presets.",
  ),
  EXPERIMENTAL_ANC_MODES(
    title = "Experimental ANC & FxLMS Workbench",
    description = "Narrowband tonal cancellation controller and gated FxLMS secondary-path tools.",
  ),
  ADVANCED_EQ_AND_ANALYSIS(
    title = "Advanced Spectral Inspection",
    description = "Full 5-band spectral energy breakdown, waveform scope, and peak-hold telemetry.",
  ),
  CALIBRATION_SUITE(
    title = "Acoustic Path Calibration",
    description = "Electrical loopback probe timing and per-headphone calibration profile storage.",
  ),
  AD_FREE_EXPERIENCE(
    title = "Zero Ads Forever",
    description = "Permanent ad removal across the entire application.",
  ),
}

enum class SubscriptionLifecycleState(val label: String) {
  NOT_LAUNCHED("Future Roadmap"),
  ACTIVE("Active"),
  GRACE_PERIOD("Grace Period"),
  ON_HOLD("Account Hold"),
  EXPIRED("Expired"),
}

data class SubscriptionPlanSlot(
  val lifecycleState: SubscriptionLifecycleState = SubscriptionLifecycleState.NOT_LAUNCHED,
  val productId: String = "sonicshield_pro_subscription",
  val statusMessage: String = "Monthly/annual plans are planned for a future cloud-calibration release.",
)

data class BillingProductInfo(
  val productId: String,
  val title: String,
  val formattedPrice: String?,
  val offerToken: String?,
  val isAvailableFromStore: Boolean,
)

data class EntitlementSnapshot(
  val state: EntitlementState = EntitlementState.FREE,
  val hasPremiumAccess: Boolean = false,
  val adsRemoved: Boolean = false,
  val temporaryUnlockExpiresAtMillis: Long? = null,
  val temporaryRemainingMillis: Long = 0L,
  val lifetimeProductInfo: BillingProductInfo? = null,
  val lifetimePurchaseTokenPresent: Boolean = false,
  val pendingPurchaseMessage: String? = null,
  val errorMessage: String? = null,
  val verificationModeLabel: String = "Client-side Play Billing check (local test ready)",
  val futureSubscriptionSlot: SubscriptionPlanSlot = SubscriptionPlanSlot(),
) {
  fun isFeatureUnlocked(featureId: FeatureId): Boolean =
    when (featureId) {
      FeatureId.AD_FREE_EXPERIENCE -> state == EntitlementState.PREMIUM_LIFETIME || state == EntitlementState.PREMIUM_SUBSCRIPTION
      else -> hasPremiumAccess
    }

  val shouldShowRewardedAdOption: Boolean
    get() = state != EntitlementState.PREMIUM_LIFETIME && state != EntitlementState.PREMIUM_SUBSCRIPTION
}

enum class AdLoadStatus {
  IDLE,
  LOADING,
  READY,
  UNAVAILABLE,
  SHOWING,
}

data class RewardedAdUiState(
  val status: AdLoadStatus = AdLoadStatus.IDLE,
  val statusMessage: String? = null,
)
