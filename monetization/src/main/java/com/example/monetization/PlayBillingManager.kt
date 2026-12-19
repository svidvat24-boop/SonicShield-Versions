package com.example.monetization

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class PurchaseVerificationResult {
  data object Verified : PurchaseVerificationResult()
  data class Rejected(val reason: String) : PurchaseVerificationResult()
}

/**
 * Abstracts purchase-token verification so local client testing and future secure backend
 * Google Play Developer API verification share a single seam.
 */
interface PurchaseVerifier {
  suspend fun verifyOneTimePurchase(
    expectedProductId: String,
    purchase: Purchase,
  ): PurchaseVerificationResult
}

/**
 * Honest client-side verifier for local Play Console license-tester / APK testing.
 * Production deployments with server accounts should pair this with Google Play Developer API
 * purchase-token validation on a trusted backend server.
 */
class ClientPlayPurchaseVerifier(
  private val expectedPackageName: String,
) : PurchaseVerifier {
  override suspend fun verifyOneTimePurchase(
    expectedProductId: String,
    purchase: Purchase,
  ): PurchaseVerificationResult {
    val productIds = purchase.productsList.map { it.productId }
    if (!productIds.contains(expectedProductId)) {
      return PurchaseVerificationResult.Rejected("Unexpected product ID in Play purchase.")
    }
    if (purchase.packageName.isNotBlank() && purchase.packageName != expectedPackageName) {
      return PurchaseVerificationResult.Rejected("Purchase package mismatch.")
    }
    if (purchase.purchaseToken.isBlank()) {
      return PurchaseVerificationResult.Rejected("Empty Play purchase token.")
    }
    if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
      return PurchaseVerificationResult.Rejected("Purchase is not in PURCHASED state.")
    }
    return PurchaseVerificationResult.Verified
  }
}

/**
 * Manages Google Play Billing lifecycle for SonicShield:
 * - Connection & automatic reconnection (`enableAutoServiceReconnection`)
 * - Product details queries (`sonicshield_lifetime_pro`)
 * - Purchase launch, pending transaction handling, acknowledgement, and restore purchases
 * - Future subscription (`ProductType.SUBS`) query hook ready without fake pricing
 */
class PlayBillingManager(
  context: Context,
  private val entitlementManager: EntitlementManager,
  private val verifier: PurchaseVerifier = ClientPlayPurchaseVerifier(context.packageName),
) {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _billingNotice = MutableStateFlow<String?>(null)
  val billingNotice: StateFlow<String?> = _billingNotice.asStateFlow()

  private var latestLifetimeProductDetails: ProductDetails? = null
  @Volatile private var isConnected = false

  private val purchasesUpdatedListener =
    PurchasesUpdatedListener { billingResult, purchases ->
      when (billingResult.responseCode) {
        BillingClient.BillingResponseCode.OK -> {
          if (purchases.isNullOrEmpty()) {
            _billingNotice.value = "No purchase records returned by Google Play."
          } else {
            scope.launch { handlePurchases(purchases) }
          }
        }

        BillingClient.BillingResponseCode.USER_CANCELED -> {
          entitlementManager.clearTransientBillingState()
          _billingNotice.value = "Purchase cancelled."
        }

        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
          _billingNotice.value = "Already owned on your Google Play account — restoring..."
          restorePurchases()
        }

        else -> {
          val msg = friendlyError(billingResult)
          entitlementManager.onBillingError(msg)
          _billingNotice.value = msg
        }
      }
    }

  private val billingClient: BillingClient =
    BillingClient.newBuilder(appContext)
      .setListener(purchasesUpdatedListener)
      .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
      .enableAutoServiceReconnection()
      .build()

  fun startConnectionAndSync() {
    if (billingClient.isReady) {
      queryLifetimeProductDetails()
      restorePurchases(silent = true)
      return
    }
    runCatching {
      billingClient.startConnection(
        object : BillingClientStateListener {
          override fun onBillingSetupFinished(billingResult: BillingResult) {
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
              isConnected = true
              queryLifetimeProductDetails()
              restorePurchases(silent = true)
            } else {
              isConnected = false
              Log.w(TAG, "Billing setup unavailable: ${billingResult.debugMessage}")
              entitlementManager.onBillingError(friendlyError(billingResult))
            }
          }

          override fun onBillingServiceDisconnected() {
            isConnected = false
            // Auto-service reconnection is enabled on BillingClient.Builder
          }
        },
      )
    }.onFailure { err ->
      Log.w(TAG, "Unable to initialize BillingClient", err)
      entitlementManager.onBillingError("Google Play Billing is unavailable on this device.")
    }
  }

  fun queryLifetimeProductDetails() {
    val params =
      QueryProductDetailsParams.newBuilder()
        .setProductList(
          listOf(
            QueryProductDetailsParams.Product.newBuilder()
              .setProductId(EntitlementManager.PRODUCT_LIFETIME_PRO)
              .setProductType(BillingClient.ProductType.INAPP)
              .build(),
          ),
        )
        .build()

    billingClient.queryProductDetailsAsync(params) { billingResult, result ->
      if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
        val details = result.productDetailsList.firstOrNull {
          it.productId == EntitlementManager.PRODUCT_LIFETIME_PRO
        }
        latestLifetimeProductDetails = details
        if (details != null) {
          val offer = details.oneTimePurchaseOfferDetailsList?.firstOrNull()
          val formattedPrice =
            offer?.formattedPrice ?: details.oneTimePurchaseOfferDetails?.formattedPrice
          val offerToken = offer?.offerToken ?: details.oneTimePurchaseOfferDetails?.offerToken
          entitlementManager.updateStoreProductInfo(
            BillingProductInfo(
              productId = details.productId,
              title = details.name,
              formattedPrice = formattedPrice,
              offerToken = offerToken,
              isAvailableFromStore = true,
            ),
          )
        } else {
          entitlementManager.updateStoreProductInfo(
            BillingProductInfo(
              productId = EntitlementManager.PRODUCT_LIFETIME_PRO,
              title = "SonicShield Lifetime Pro",
              formattedPrice = null,
              offerToken = null,
              isAvailableFromStore = false,
            ),
          )
        }
      } else {
        Log.w(TAG, "queryProductDetails failed: ${billingResult.debugMessage}")
      }
    }
  }

  fun launchLifetimePurchase(activity: Activity) {
    val details = latestLifetimeProductDetails
    if (details == null) {
      queryLifetimeProductDetails()
      _billingNotice.value =
        "Store product '${EntitlementManager.PRODUCT_LIFETIME_PRO}' is not yet available from Google Play on this build."
      return
    }

    val offerToken =
      details.oneTimePurchaseOfferDetailsList?.firstOrNull()?.offerToken
        ?: details.oneTimePurchaseOfferDetails?.offerToken

    val productParamsBuilder =
      BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
    if (!offerToken.isNullOrBlank()) {
      productParamsBuilder.setOfferToken(offerToken)
    }

    val flowParams =
      BillingFlowParams.newBuilder()
        .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
        .build()

    val launchResult = billingClient.launchBillingFlow(activity, flowParams)
    if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
      val msg = friendlyError(launchResult)
      entitlementManager.onBillingError(msg)
      _billingNotice.value = msg
    }
  }

  fun restorePurchases(silent: Boolean = false) {
    scope.launch {
      if (!billingClient.isReady && !isConnected) {
        if (!silent) {
          _billingNotice.value = "Google Play Store connection unavailable while offline."
        }
        entitlementManager.syncRestoredPurchases(
          storeQuerySucceeded = false,
          hasActiveLifetimeInStore = false,
          lifetimeToken = null,
          lifetimeOrderId = null,
          hasActivePendingInStore = false,
        )
        return@launch
      }

      val inAppParams =
        QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
      val inAppResult = withContext(Dispatchers.IO) { billingClient.queryPurchasesAsync(inAppParams) }

      if (inAppResult.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
        val msg = friendlyError(inAppResult.billingResult)
        if (!silent) _billingNotice.value = msg
        entitlementManager.syncRestoredPurchases(
          storeQuerySucceeded = false,
          hasActiveLifetimeInStore = false,
          lifetimeToken = null,
          lifetimeOrderId = null,
          hasActivePendingInStore = false,
        )
        return@launch
      }

      val lifetimePurchase =
        inAppResult.purchasesList.firstOrNull { p ->
          p.productsList.any { it.productId == EntitlementManager.PRODUCT_LIFETIME_PRO }
        }

      when {
        lifetimePurchase == null -> {
          entitlementManager.syncRestoredPurchases(
            storeQuerySucceeded = true,
            hasActiveLifetimeInStore = false,
            lifetimeToken = null,
            lifetimeOrderId = null,
            hasActivePendingInStore = false,
          )
          if (!silent) {
            _billingNotice.value = "No prior Lifetime Pro purchase found on this Google Play account."
          }
        }

        lifetimePurchase.purchaseState == Purchase.PurchaseState.PENDING -> {
          entitlementManager.syncRestoredPurchases(
            storeQuerySucceeded = true,
            hasActiveLifetimeInStore = false,
            lifetimeToken = null,
            lifetimeOrderId = null,
            hasActivePendingInStore = true,
          )
          if (!silent) _billingNotice.value = "Lifetime Pro purchase is still pending completion."
        }

        else -> {
          handlePurchases(listOf(lifetimePurchase))
          if (!silent) _billingNotice.value = "Lifetime Pro restored."
        }
      }
    }
  }

  fun clearNotice() {
    _billingNotice.value = null
  }

  fun destroy() {
    runCatching { billingClient.endConnection() }
  }

  private suspend fun handlePurchases(purchases: List<Purchase>) {
    for (purchase in purchases) {
      val hasLifetime =
        purchase.productsList.any { it.productId == EntitlementManager.PRODUCT_LIFETIME_PRO }
      if (!hasLifetime) continue

      when (purchase.purchaseState) {
        Purchase.PurchaseState.PENDING -> {
          entitlementManager.onPurchasePending("Purchase pending Google Play payment confirmation.")
          _billingNotice.value = "Purchase pending confirmation."
        }

        Purchase.PurchaseState.PURCHASED -> {
          when (val result = verifier.verifyOneTimePurchase(EntitlementManager.PRODUCT_LIFETIME_PRO, purchase)) {
            is PurchaseVerificationResult.Verified -> {
              entitlementManager.onLifetimePurchaseVerified(
                purchaseToken = purchase.purchaseToken,
                orderId = purchase.orderId,
              )
              if (!purchase.isAcknowledged) {
                val ackParams =
                  AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                val ackResult =
                  withContext(Dispatchers.IO) { billingClient.acknowledgePurchase(ackParams) }
                if (ackResult.responseCode != BillingClient.BillingResponseCode.OK) {
                  Log.w(TAG, "acknowledgePurchase failed: ${ackResult.debugMessage}")
                }
              }
              _billingNotice.value = "Lifetime Pro unlocked. All ads removed."
            }

            is PurchaseVerificationResult.Rejected -> {
              entitlementManager.onBillingError(result.reason)
              _billingNotice.value = result.reason
            }
          }
        }

        else -> Unit
      }
    }
  }

  private fun friendlyError(result: BillingResult): String =
    when (result.responseCode) {
      BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
        "Google Play Billing is unavailable on this device or region."
      BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
      BillingClient.BillingResponseCode.NETWORK_ERROR ->
        "Unable to reach Google Play. Offline Pro entitlements remain active."
      BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
        "Store product unavailable right now."
      else -> "Play Billing status (${result.responseCode}): ${result.debugMessage.ifBlank { "Error" }}"
    }

  companion object {
    private const val TAG = "SonicShieldBilling"
  }
}
