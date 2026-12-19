package com.example.monetization

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface EntitlementTimeProvider {
  fun currentTimeMillis(): Long
}

object SystemEntitlementTimeProvider : EntitlementTimeProvider {
  override fun currentTimeMillis(): Long = System.currentTimeMillis()
}

data class PersistedEntitlementRecord(
  val tempUnlockExpiresAtMillis: Long = 0L,
  val hasCachedLifetimePro: Boolean = false,
  val lifetimePurchaseToken: String? = null,
  val lifetimeOrderId: String? = null,
  val lastStoreVerifiedAtMillis: Long = 0L,
  val subscriptionLifecycleState: SubscriptionLifecycleState = SubscriptionLifecycleState.NOT_LAUNCHED,
)

interface EntitlementStore {
  fun read(): PersistedEntitlementRecord
  fun write(record: PersistedEntitlementRecord)
}

class SharedPreferencesEntitlementStore(context: Context) : EntitlementStore {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override fun read(): PersistedEntitlementRecord {
    val subStateName =
      prefs.getString(KEY_SUB_STATE, SubscriptionLifecycleState.NOT_LAUNCHED.name)
    val subState =
      runCatching {
          SubscriptionLifecycleState.valueOf(
            subStateName ?: SubscriptionLifecycleState.NOT_LAUNCHED.name,
          )
        }
        .getOrDefault(SubscriptionLifecycleState.NOT_LAUNCHED)

    return PersistedEntitlementRecord(
      tempUnlockExpiresAtMillis = prefs.getLong(KEY_TEMP_EXPIRES_AT, 0L),
      hasCachedLifetimePro = prefs.getBoolean(KEY_LIFETIME_CACHED, false),
      lifetimePurchaseToken = prefs.getString(KEY_LIFETIME_TOKEN, null),
      lifetimeOrderId = prefs.getString(KEY_LIFETIME_ORDER_ID, null),
      lastStoreVerifiedAtMillis = prefs.getLong(KEY_LAST_VERIFIED_AT, 0L),
      subscriptionLifecycleState = subState,
    )
  }

  override fun write(record: PersistedEntitlementRecord) {
    prefs
      .edit()
      .putLong(KEY_TEMP_EXPIRES_AT, record.tempUnlockExpiresAtMillis)
      .putBoolean(KEY_LIFETIME_CACHED, record.hasCachedLifetimePro)
      .putString(KEY_LIFETIME_TOKEN, record.lifetimePurchaseToken)
      .putString(KEY_LIFETIME_ORDER_ID, record.lifetimeOrderId)
      .putLong(KEY_LAST_VERIFIED_AT, record.lastStoreVerifiedAtMillis)
      .putString(KEY_SUB_STATE, record.subscriptionLifecycleState.name)
      .apply()
  }

  companion object {
    private const val PREFS_NAME = "sonicshield_entitlements"
    private const val KEY_TEMP_EXPIRES_AT = "temp_expires_at_ms"
    private const val KEY_LIFETIME_CACHED = "lifetime_cached"
    private const val KEY_LIFETIME_TOKEN = "lifetime_token"
    private const val KEY_LIFETIME_ORDER_ID = "lifetime_order_id"
    private const val KEY_LAST_VERIFIED_AT = "last_verified_at_ms"
    private const val KEY_SUB_STATE = "subscription_lifecycle_state"
  }
}

/**
 * Single source of truth for SonicShield entitlements and feature gating.
 * Enforces:
 * - Free tier remains genuinely useful indefinitely.
 * - Temporary 24-hour unlock persists across restarts and expires cleanly.
 * - Lifetime Pro persists offline via local cache & restores reliably via Play Store.
 * - Billing pending/error states never silently grant unpaid entitlements or lock out Lifetime owners.
 */
class EntitlementManager(
  private val store: EntitlementStore,
  private val timeProvider: EntitlementTimeProvider = SystemEntitlementTimeProvider,
) {

  private var record: PersistedEntitlementRecord = store.read()
  private var latestProductInfo: BillingProductInfo? = null
  private var isPendingPurchase: Boolean = false
  private var pendingNote: String? = null
  private var billingErrorNote: String? = null

  private val _snapshot = MutableStateFlow(computeSnapshot())
  val snapshot: StateFlow<EntitlementSnapshot> = _snapshot.asStateFlow()

  fun canAccess(featureId: FeatureId): Boolean = computeAndPublish().isFeatureUnlocked(featureId)

  fun refreshExpiration() {
    computeAndPublish()
  }

  fun updateStoreProductInfo(info: BillingProductInfo?) {
    latestProductInfo = info
    computeAndPublish()
  }

  fun grantTemporaryUnlockFromReward(durationMillis: Long = TRIAL_DURATION_24H_MS) {
    if (record.hasCachedLifetimePro) return
    val now = timeProvider.currentTimeMillis()
    val base = maxOf(now, record.tempUnlockExpiresAtMillis)
    record = record.copy(tempUnlockExpiresAtMillis = base + durationMillis)
    isPendingPurchase = false
    pendingNote = null
    billingErrorNote = null
    store.write(record)
    computeAndPublish()
  }

  fun onPurchasePending(message: String = "Payment is pending confirmation from Google Play.") {
    isPendingPurchase = true
    pendingNote = message
    billingErrorNote = null
    computeAndPublish()
  }

  fun onLifetimePurchaseVerified(
    purchaseToken: String,
    orderId: String?,
  ) {
    record =
      record.copy(
        hasCachedLifetimePro = true,
        lifetimePurchaseToken = purchaseToken,
        lifetimeOrderId = orderId,
        lastStoreVerifiedAtMillis = timeProvider.currentTimeMillis(),
      )
    isPendingPurchase = false
    pendingNote = null
    billingErrorNote = null
    store.write(record)
    computeAndPublish()
  }

  fun onSubscriptionLifecycleUpdated(lifecycleState: SubscriptionLifecycleState) {
    record = record.copy(subscriptionLifecycleState = lifecycleState)
    store.write(record)
    computeAndPublish()
  }

  fun onBillingError(message: String) {
    isPendingPurchase = false
    pendingNote = null
    billingErrorNote = message
    computeAndPublish()
  }

  fun clearTransientBillingState() {
    isPendingPurchase = false
    pendingNote = null
    billingErrorNote = null
    computeAndPublish()
  }

  /**
   * Synchronizes Play Store purchase query results.
   * When [storeQuerySucceeded] is false (e.g., offline), existing cached Lifetime entitlement
   * is preserved so paying users are never locked out offline.
   */
  fun syncRestoredPurchases(
    storeQuerySucceeded: Boolean,
    hasActiveLifetimeInStore: Boolean,
    lifetimeToken: String?,
    lifetimeOrderId: String?,
    hasActivePendingInStore: Boolean,
  ) {
    if (!storeQuerySucceeded) {
      // Offline-safe: preserve existing cached lifetime Pro without breaking user access.
      computeAndPublish()
      return
    }
    if (hasActiveLifetimeInStore && !lifetimeToken.isNullOrBlank()) {
      onLifetimePurchaseVerified(lifetimeToken, lifetimeOrderId)
      return
    }
    if (hasActivePendingInStore) {
      onPurchasePending("Your Google Play purchase is pending completion.")
      return
    }
    // Online query confirmed zero owned lifetime products (e.g., refund/revocation)
    if (record.hasCachedLifetimePro) {
      record =
        record.copy(
          hasCachedLifetimePro = false,
          lifetimePurchaseToken = null,
          lifetimeOrderId = null,
          lastStoreVerifiedAtMillis = timeProvider.currentTimeMillis(),
        )
      store.write(record)
    }
    isPendingPurchase = false
    pendingNote = null
    billingErrorNote = null
    computeAndPublish()
  }

  private fun computeAndPublish(): EntitlementSnapshot {
    val next = computeSnapshot()
    _snapshot.value = next
    return next
  }

  private fun computeSnapshot(): EntitlementSnapshot {
    val now = timeProvider.currentTimeMillis()
    val hasLifetime = record.hasCachedLifetimePro
    val hasActiveSub =
      record.subscriptionLifecycleState == SubscriptionLifecycleState.ACTIVE ||
        record.subscriptionLifecycleState == SubscriptionLifecycleState.GRACE_PERIOD

    val tempRemaining = (record.tempUnlockExpiresAtMillis - now).coerceAtLeast(0L)
    val hasTemp = !hasLifetime && !hasActiveSub && tempRemaining > 0L

    // Expire stale temporary record cleanly
    if (!hasTemp && record.tempUnlockExpiresAtMillis > 0L && tempRemaining == 0L) {
      record = record.copy(tempUnlockExpiresAtMillis = 0L)
      store.write(record)
    }

    val state =
      when {
        hasLifetime -> EntitlementState.PREMIUM_LIFETIME
        hasActiveSub -> EntitlementState.PREMIUM_SUBSCRIPTION
        isPendingPurchase -> EntitlementState.BILLING_PENDING
        hasTemp -> EntitlementState.PREMIUM_TEMPORARY
        billingErrorNote != null -> EntitlementState.BILLING_ERROR
        else -> EntitlementState.FREE
      }

    val verificationLabel =
      if (BuildConfig.USE_BILLING_TEST_ENVIRONMENT) {
        "Local Play test mode (client verification only — server verification required in prod)"
      } else {
        "Play Billing verification (backend verification recommended before Play production scale)"
      }

    return EntitlementSnapshot(
      state = state,
      hasPremiumAccess = hasLifetime || hasActiveSub || hasTemp,
      adsRemoved = hasLifetime || hasActiveSub,
      temporaryUnlockExpiresAtMillis = if (hasTemp) record.tempUnlockExpiresAtMillis else null,
      temporaryRemainingMillis = tempRemaining,
      lifetimeProductInfo = latestProductInfo,
      lifetimePurchaseTokenPresent = !record.lifetimePurchaseToken.isNullOrBlank(),
      pendingPurchaseMessage = pendingNote,
      errorMessage = billingErrorNote,
      verificationModeLabel = verificationLabel,
      futureSubscriptionSlot =
        SubscriptionPlanSlot(lifecycleState = record.subscriptionLifecycleState),
    )
  }

  companion object {
    const val PRODUCT_LIFETIME_PRO = "sonicshield_lifetime_pro"
    const val PRODUCT_SUBSCRIPTION_PRO = "sonicshield_pro_subscription"
    const val TRIAL_DURATION_24H_MS = 24L * 60L * 60L * 1000L
  }
}
