package com.example.monetization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeClock(var nowMs: Long) : EntitlementTimeProvider {
  override fun currentTimeMillis(): Long = nowMs
}

private class InMemoryEntitlementStore(
  initial: PersistedEntitlementRecord = PersistedEntitlementRecord(),
) : EntitlementStore {
  var current: PersistedEntitlementRecord = initial
  override fun read(): PersistedEntitlementRecord = current
  override fun write(record: PersistedEntitlementRecord) {
    current = record
  }
}

class EntitlementManagerTest {

  @Test
  fun defaultFreeStateUnlocksOnlyFreeAndRestrictsPremiumFeatures() {
    val store = InMemoryEntitlementStore()
    val manager = EntitlementManager(store, FakeClock(1_000_000L))

    val snap = manager.snapshot.value
    assertEquals(EntitlementState.FREE, snap.state)
    assertFalse(snap.hasPremiumAccess)
    assertFalse(snap.adsRemoved)
    assertFalse(snap.isFeatureUnlocked(FeatureId.FULL_SOUND_LIBRARY))
    assertFalse(snap.isFeatureUnlocked(FeatureId.EXPERIMENTAL_ANC_MODES))
    assertTrue(snap.shouldShowRewardedAdOption)
  }

  @Test
  fun rewardedAdGrantTemporaryUnlockPersistsAndExpiresCleanlyAfter24Hours() {
    val clock = FakeClock(10_000_000L)
    val store = InMemoryEntitlementStore()
    val manager = EntitlementManager(store, clock)

    manager.grantTemporaryUnlockFromReward()
    assertEquals(EntitlementState.PREMIUM_TEMPORARY, manager.snapshot.value.state)
    assertTrue(manager.canAccess(FeatureId.FULL_SOUND_LIBRARY))
    assertFalse(manager.canAccess(FeatureId.AD_FREE_EXPERIENCE))

    // Simulate process restart 12h later
    clock.nowMs += 12L * 60L * 60L * 1000L
    val restarted = EntitlementManager(store, clock)
    assertEquals(EntitlementState.PREMIUM_TEMPORARY, restarted.snapshot.value.state)
    assertTrue(restarted.canAccess(FeatureId.UNLIMITED_MIXER_LAYERS))

    // Advance past 24h boundary -> cleanly returns to FREE
    clock.nowMs += 12L * 60L * 60L * 1000L + 1L
    restarted.refreshExpiration()
    assertEquals(EntitlementState.FREE, restarted.snapshot.value.state)
    assertFalse(restarted.canAccess(FeatureId.FULL_SOUND_LIBRARY))
  }

  @Test
  fun billingPendingDoesNotGrantEntitlementUntilPurchased() {
    val manager = EntitlementManager(InMemoryEntitlementStore(), FakeClock(1000L))

    manager.onPurchasePending("Cash payment pending")
    assertEquals(EntitlementState.BILLING_PENDING, manager.snapshot.value.state)
    assertFalse(manager.snapshot.value.hasPremiumAccess)

    manager.onLifetimePurchaseVerified(purchaseToken = "tok_123", orderId = "ord_123")
    assertEquals(EntitlementState.PREMIUM_LIFETIME, manager.snapshot.value.state)
    assertTrue(manager.snapshot.value.hasPremiumAccess)
    assertTrue(manager.snapshot.value.adsRemoved)
    assertFalse(manager.snapshot.value.shouldShowRewardedAdOption)
  }

  @Test
  fun lifetimeOwnerSurvivesOfflineBillingDisconnectAndError() {
    val clock = FakeClock(5000L)
    val store = InMemoryEntitlementStore()
    val manager = EntitlementManager(store, clock)
    manager.onLifetimePurchaseVerified("tok_live", "ord_live")

    // Offline store query failure must NEVER lock out lifetime owner
    manager.syncRestoredPurchases(
      storeQuerySucceeded = false,
      hasActiveLifetimeInStore = false,
      lifetimeToken = null,
      lifetimeOrderId = null,
      hasActivePendingInStore = false,
    )
    assertEquals(EntitlementState.PREMIUM_LIFETIME, manager.snapshot.value.state)
    assertTrue(manager.canAccess(FeatureId.EXPERIMENTAL_ANC_MODES))

    // Even billing error retains lifetime state
    manager.onBillingError("Service disconnected")
    assertEquals(EntitlementState.PREMIUM_LIFETIME, manager.snapshot.value.state)
  }

  @Test
  fun onlineRestoreRevokesIfStoreConfirmsRefundOrNoOwnership() {
    val store = InMemoryEntitlementStore()
    val manager = EntitlementManager(store, FakeClock(5000L))
    manager.onLifetimePurchaseVerified("tok_refunded", "ord_refunded")

    manager.syncRestoredPurchases(
      storeQuerySucceeded = true,
      hasActiveLifetimeInStore = false,
      lifetimeToken = null,
      lifetimeOrderId = null,
      hasActivePendingInStore = false,
    )
    assertEquals(EntitlementState.FREE, manager.snapshot.value.state)
    assertFalse(manager.snapshot.value.hasPremiumAccess)
  }

  @Test
  fun futureSubscriptionLifecycleTransitionsSupportedCleanly() {
    val manager = EntitlementManager(InMemoryEntitlementStore(), FakeClock(1000L))
    manager.onSubscriptionLifecycleUpdated(SubscriptionLifecycleState.ACTIVE)
    assertEquals(EntitlementState.PREMIUM_SUBSCRIPTION, manager.snapshot.value.state)
    assertTrue(manager.snapshot.value.adsRemoved)

    manager.onSubscriptionLifecycleUpdated(SubscriptionLifecycleState.EXPIRED)
    assertEquals(EntitlementState.FREE, manager.snapshot.value.state)
  }
}
