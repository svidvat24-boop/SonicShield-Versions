package com.example.ui.screens

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.SonicShieldUiState
import com.example.monetization.AdLoadStatus
import com.example.monetization.EntitlementState
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.PaperWhiteBadge
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonetizationPaywallSheet(
  uiState: SonicShieldUiState,
  activity: Activity?,
  onDismiss: () -> Unit,
  onPurchaseLifetime: (Activity) -> Unit,
  onWatchRewardedAd: (Activity) -> Unit,
  onRestorePurchases: () -> Unit,
  onPauseActiveAudio: () -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val entitlement = uiState.entitlement
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val priceText =
    entitlement.lifetimeProductInfo?.formattedPrice
      ?: if (entitlement.lifetimeProductInfo?.isAvailableFromStore == false) {
        "Play Store listing pending"
      } else {
        "$9.00 target • Live price via Play"
      }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = tokens.surfaceCard,
    contentColor = tokens.textPrimary,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "SONICSHIELD PRO",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Text(
            text = "ONE-TIME UPGRADE OR OPTIONAL 24H TRIAL",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textMuted,
          )
        }
        PaperWhiteBadge(
          text = entitlement.state.label.uppercase(),
          inverted = entitlement.hasPremiumAccess,
        )
      }

      uiState.paywallTargetFeature?.let { feature ->
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          color = tokens.surfaceElevated,
          border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text(
              text = "LOCKED FEATURE: ${feature.title.uppercase()}",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = feature.description,
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textMuted,
            )
          }
        }
      }

      if (entitlement.state == EntitlementState.PREMIUM_TEMPORARY && entitlement.temporaryRemainingMillis > 0L) {
        val hours = TimeUnit.MILLISECONDS.toHours(entitlement.temporaryRemainingMillis)
        val mins = TimeUnit.MILLISECONDS.toMinutes(entitlement.temporaryRemainingMillis) % 60
        Text(
          text = "24-hour Rewarded Pass active: ${hours}h ${mins}m remaining.",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.statusVerified,
        )
      }

      entitlement.pendingPurchaseMessage?.let { msg ->
        Text(
          text = msg,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.statusWarning,
        )
      }

      entitlement.errorMessage?.let { err ->
        Text(
          text = err,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.statusBlocked,
        )
      }

      // Clear Free vs Lifetime Pro Comparison
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = tokens.surfaceElevated,
        border = BorderStroke(1.dp, tokens.hairlineBorder),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "LIFETIME PRO",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )
            PaperWhiteBadge(text = priceText, inverted = true)
          }
          ProBenefitRow("Full 13-sound offline ambient & noise masking library")
          ProBenefitRow("Up to 6 simultaneous custom mixer layers & unlimited presets")
          ProBenefitRow("Commute Shield, Tinnitus Ease & Storm Sanctuary profiles")
          ProBenefitRow("Experimental narrowband ANC, FxLMS & acoustic calibration")
          ProBenefitRow("Permanent ad removal — works 100% offline forever")
        }
      }

      if (entitlement.state != EntitlementState.PREMIUM_LIFETIME) {
        Button(
          onClick = { activity?.let(onPurchaseLifetime) },
          enabled = activity != null && entitlement.state != EntitlementState.BILLING_PENDING,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = tokens.accentPrimary,
              contentColor = tokens.onAccentPrimary,
            ),
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 50.dp)
              .testTag("paywall_buy_lifetime_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.VerifiedUser,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(8.dp))
          Text(
            text =
              if (entitlement.state == EntitlementState.BILLING_PENDING) "Purchase Pending..."
              else "Unlock Lifetime Pro",
            fontWeight = FontWeight.Bold,
          )
        }
      }

      // Optional 24h Rewarded Ad unlock — completely hidden when Lifetime/Sub is active
      if (entitlement.shouldShowRewardedAdOption) {
        if (uiState.isAnyAudioActive) {
          OutlinedButton(
            onClick = onPauseActiveAudio,
            border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text(
              text = "Pause Audio to Enable 24h Rewarded Video Unlock",
              color = tokens.textPrimary,
            )
          }
        } else {
          OutlinedButton(
            onClick = { activity?.let(onWatchRewardedAd) },
            enabled = activity != null && uiState.adUiState.status != AdLoadStatus.LOADING,
            border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
            modifier =
              Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("paywall_watch_rewarded_ad_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayCircleOutline,
              contentDescription = null,
              tint = tokens.textPrimary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
              text =
                when (uiState.adUiState.status) {
                  AdLoadStatus.LOADING -> "Preparing 24h Trial Video..."
                  AdLoadStatus.UNAVAILABLE -> "Retry 24h Trial Video (Ad Unavailable)"
                  else -> "Watch Short Video for 24h Full Access"
                },
              color = tokens.textPrimary,
            )
          }
        }
        uiState.adUiState.statusMessage?.let { adMsg ->
          Text(
            text = adMsg,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
        }
      }

      HorizontalDivider(color = tokens.hairlineBorder)

      // Transparent Future Subscription Slot (No fake pricing / fake server claims)
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "FUTURE SUBSCRIPTIONS (${entitlement.futureSubscriptionSlot.lifecycleState.label.uppercase()})",
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textMuted,
        )
        Text(
          text = entitlement.futureSubscriptionSlot.statusMessage,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textMuted,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(
          onClick = onRestorePurchases,
          modifier = Modifier.heightIn(min = 48.dp).testTag("paywall_restore_button"),
        ) {
          Text("Restore Purchases", color = tokens.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.heightIn(min = 48.dp).testTag("paywall_close_button"),
        ) {
          Text("Continue Free", color = tokens.textMuted)
        }
      }
    }
  }
}

@Composable
private fun ProBenefitRow(text: String) {
  val tokens = LocalSonicShieldTokens.current
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
      imageVector = Icons.Rounded.Check,
      contentDescription = null,
      tint = tokens.statusVerified,
      modifier = Modifier.size(16.dp),
    )
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = tokens.textSecondary,
    )
  }
}
