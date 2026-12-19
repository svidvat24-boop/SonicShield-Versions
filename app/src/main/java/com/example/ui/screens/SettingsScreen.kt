package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.SonicShieldUiState
import com.example.calibration.SonicShieldSettings
import com.example.calibration.ThemePreference
import com.example.monetization.EntitlementState
import com.example.uicomponents.BasaltPanel
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.MonospaceTelemetryRow
import com.example.uicomponents.PaperWhiteBadge
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class LegalDocumentType(val title: String) {
  TERMS("Terms & Conditions"),
  PRIVACY("Privacy Policy"),
}

@Composable
fun SettingsScreen(
  uiState: SonicShieldUiState,
  activity: Activity?,
  onUpdateSettings: ((SonicShieldSettings) -> SonicShieldSettings) -> Unit,
  onRunCalibration: () -> Unit,
  onDeleteProfile: (String) -> Unit,
  onClearCalibrations: () -> Unit,
  onRequestPermissions: () -> Unit,
  onOpenPaywall: () -> Unit,
  onRestorePurchases: () -> Unit,
  onShareAppSummary: () -> Intent,
  onShareApk: ((Result<Intent>) -> Unit) -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val context = LocalContext.current
  val settings = uiState.settings
  val entitlement = uiState.entitlement
  var openLegalDoc by remember { mutableStateOf<LegalDocumentType?>(null) }

  val supportedRates =
    buildList {
        add(0)
        val hwRates = uiState.hardware.primaryOutput?.sampleRatesHz.orEmpty()
        listOf(44100, 48000, 96000).forEach { r ->
          if (hwRates.isEmpty() || hwRates.contains(r)) add(r)
        }
      }
      .distinct()

  openLegalDoc?.let { docType ->
    AlertDialog(
      onDismissRequest = { openLegalDoc = null },
      containerColor = tokens.surfaceCard,
      titleContentColor = tokens.textPrimary,
      textContentColor = tokens.textSecondary,
      title = {
        Text(
          text = docType.title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          Text(
            text =
              if (docType == LegalDocumentType.TERMS) TERMS_AND_CONDITIONS_TEXT
              else PRIVACY_POLICY_TEXT,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = { openLegalDoc = null },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text("Close", color = tokens.textPrimary, fontWeight = FontWeight.Bold)
        }
      },
    )
  }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item(key = "header") {
        Column {
          Text(
            text = "SETTINGS & PRO ACCOUNT",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Text(
            text = "THEME, AUDIO ENGINE, SUBSCRIPTIONS & OFFLINE PRIVACY",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textMuted,
          )
        }
      }

      // Theme Appearance (System / Dark / Light)
      item(key = "appearance") {
        BasaltPanel {
          Text(
            text = "APPEARANCE & TEXTURE",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "Switch between Volcanic Rock Dark and Paper-White Light surfaces.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ThemePreference.entries.forEach { theme ->
              OptionPill(
                label = theme.label.uppercase(Locale.US),
                selected = settings.themePreference == theme,
                onClick = { onUpdateSettings { it.copy(themePreference = theme) } },
                modifier = Modifier.weight(1f).testTag("theme_${theme.name}"),
              )
            }
          }
        }
      }

      // Subscription & Purchase Management
      item(key = "monetization") {
        BasaltPanel(highlighted = entitlement.hasPremiumAccess) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "PLAN & PURCHASES",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )
            PaperWhiteBadge(
              text = entitlement.state.label.uppercase(Locale.US),
              inverted = entitlement.hasPremiumAccess,
            )
          }
          Spacer(modifier = Modifier.height(8.dp))
          MonospaceTelemetryRow("Current Tier", entitlement.state.label)
          MonospaceTelemetryRow(
            "Ads Status",
            if (entitlement.adsRemoved) "PERMANENTLY DISABLED" else "REWARDED OPT-IN ONLY",
            accentColor = if (entitlement.adsRemoved) tokens.statusVerified else tokens.textMuted,
          )
          MonospaceTelemetryRow("Store Price", entitlement.lifetimeProductInfo?.formattedPrice ?: "Play Store Sync")
          MonospaceTelemetryRow("Verification", entitlement.verificationModeLabel)

          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onOpenPaywall,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = tokens.accentPrimary,
                  contentColor = tokens.onAccentPrimary,
                ),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_upgrade_button"),
            ) {
              Text(
                text =
                  if (entitlement.state == EntitlementState.PREMIUM_LIFETIME) "Manage Pro"
                  else "Upgrade / Trial",
                fontWeight = FontWeight.Bold,
              )
            }
            OutlinedButton(
              onClick = onRestorePurchases,
              border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_restore_button"),
            ) {
              Text("Restore Purchases", color = tokens.textPrimary)
            }
          }
        }
      }

      item(key = "audio_config") {
        BasaltPanel {
          Text(
            text = "AUDIO PIPELINE CONFIGURATION",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "Sample Rate (Supported by Active Endpoint)",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            supportedRates.forEach { rate ->
              OptionPill(
                label = if (rate == 0) "AUTO" else "${rate / 1000}k",
                selected = settings.preferredSampleRateHz == rate,
                onClick = { onUpdateSettings { it.copy(preferredSampleRateHz = rate) } },
                modifier = Modifier.weight(1f).testTag("rate_$rate"),
              )
            }
          }

          Spacer(modifier = Modifier.height(14.dp))
          Text(
            text = "Processing Buffer Size (Frames)",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(128, 256, 512, 1024).forEach { frames ->
              OptionPill(
                label = "$frames",
                selected = settings.framesPerBuffer == frames,
                onClick = { onUpdateSettings { it.copy(framesPerBuffer = frames) } },
                modifier = Modifier.weight(1f).testTag("buffer_$frames"),
              )
            }
          }
        }
      }

      item(key = "visualization") {
        BasaltPanel {
          Text(
            text = "VISUALIZATION PREFERENCES",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = "FFT Temporal Smoothing: ${(settings.fftSmoothing * 100).roundToInt()}%",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
          Slider(
            value = settings.fftSmoothing,
            onValueChange = { v -> onUpdateSettings { it.copy(fftSmoothing = v) } },
            valueRange = 0.15f..0.85f,
            colors =
              SliderDefaults.colors(
                thumbColor = tokens.accentPrimary,
                activeTrackColor = tokens.accentPrimary,
                inactiveTrackColor = tokens.hairlineBorder,
              ),
          )
          SettingSwitchRow(
            label = "Show FFT Peak-Hold Hairlines",
            checked = settings.showPeakHold,
            onCheckedChange = { v -> onUpdateSettings { it.copy(showPeakHold = v) } },
          )
          SettingSwitchRow(
            label = "Logarithmic Frequency Axis (20 Hz – 20 kHz)",
            checked = settings.logFrequencyScale,
            onCheckedChange = { v -> onUpdateSettings { it.copy(logFrequencyScale = v) } },
          )
        }
      }

      item(key = "safety") {
        BasaltPanel {
          Text(
            text = "VOLUME & ACOUSTIC SAFETY",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text =
              "Live DSP pass-through gain is hard-capped at 35% (-9 dBFS ceiling) with automatic speaker-feedback muting whenever headphones unplug.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = "DSP Output Ceiling: ${(settings.outputSafetyCeiling * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textPrimary,
          )
          Slider(
            value = settings.outputSafetyCeiling,
            onValueChange = { v -> onUpdateSettings { it.copy(outputSafetyCeiling = v) } },
            valueRange = 0.05f..0.35f,
            colors =
              SliderDefaults.colors(
                thumbColor = tokens.accentPrimary,
                activeTrackColor = tokens.accentPrimary,
                inactiveTrackColor = tokens.hairlineBorder,
              ),
          )
          MonospaceTelemetryRow(
            "Speaker Feedback Guard",
            if (uiState.telemetry.speakerFeedbackGuardActive) "ENGAGED (MUTED)" else "ARMED",
            accentColor = tokens.statusVerified,
          )
        }
      }

      item(key = "calibration_header") {
        BasaltPanel {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "LOCAL CALIBRATION PROFILES",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )
            PaperWhiteBadge(
              text = "${uiState.calibrationProfiles.size} SAVED",
              inverted = false,
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onRunCalibration,
              enabled = !uiState.isCalibrating,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = tokens.accentPrimary,
                  contentColor = tokens.onAccentPrimary,
                ),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_calibrate_button"),
            ) {
              Text(if (uiState.isCalibrating) "Measuring..." else "Calibrate Active Device")
            }
            if (uiState.calibrationProfiles.isNotEmpty()) {
              OutlinedButton(
                onClick = onClearCalibrations,
                border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text("Clear All", color = tokens.textMuted)
              }
            }
          }
        }
      }

      items(items = uiState.calibrationProfiles, key = { it.deviceKey }) { profile ->
        BasaltPanel {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = profile.deviceName,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = tokens.textPrimary,
              modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            OutlinedButton(
              onClick = { onDeleteProfile(profile.deviceKey) },
              border = BorderStroke(1.dp, tokens.hairlineBorder),
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text("Remove", color = tokens.textMuted)
            }
          }
          Spacer(modifier = Modifier.height(4.dp))
          MonospaceTelemetryRow("Transport", profile.transportLabel)
          MonospaceTelemetryRow(
            "Measured Latency",
            String.format(Locale.US, "%.1f ms", profile.measuredLatencyMs),
          )
          MonospaceTelemetryRow(
            "Ambient Noise Floor",
            String.format(Locale.US, "%.1f dBFS", profile.ambientNoiseFloorDbfs),
          )
          MonospaceTelemetryRow(
            "Saved",
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
              .format(Date(profile.calibratedAtMillis)),
          )
        }
      }

      item(key = "share_and_legal") {
        BasaltPanel {
          Text(
            text = "SHARE & LEGAL POLICIES",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Spacer(modifier = Modifier.height(6.dp))
          MonospaceTelemetryRow("Audio Processing", "100% ON-DEVICE (ZERO UPLOADS)")
          MonospaceTelemetryRow("Billing & Ads", "PLAY BILLING + OPTIONAL REWARDED")
          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = { runCatching { context.startActivity(onShareAppSummary()) } },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = tokens.accentPrimary,
                  contentColor = tokens.onAccentPrimary,
                ),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("share_app_button"),
            ) {
              Text("Share App", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
              onClick = {
                onShareApk { result ->
                  result
                    .onSuccess { intent -> runCatching { context.startActivity(intent) } }
                    .onFailure {
                      Toast.makeText(
                        context,
                        "Unable to export APK on this device.",
                        Toast.LENGTH_SHORT,
                      ).show()
                    }
                }
              },
              border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("share_apk_button"),
            ) {
              Text("Share APK", color = tokens.textPrimary)
            }
          }

          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { openLegalDoc = LegalDocumentType.TERMS },
              border = BorderStroke(1.dp, tokens.hairlineBorder),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("terms_button"),
            ) {
              Text("Terms & Conditions", color = tokens.textSecondary)
            }
            OutlinedButton(
              onClick = { openLegalDoc = LegalDocumentType.PRIVACY },
              border = BorderStroke(1.dp, tokens.hairlineBorder),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("privacy_policy_button"),
            ) {
              Text("Privacy Policy", color = tokens.textSecondary)
            }
          }
        }
      }

      item(key = "privacy_permissions") {
        BasaltPanel {
          Text(
            text = "PERMISSIONS & BATTERY",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Spacer(modifier = Modifier.height(6.dp))
          MonospaceTelemetryRow(
            "RECORD_AUDIO",
            if (uiState.hasRecordPermission) "GRANTED" else "DENIED",
            accentColor =
              if (uiState.hasRecordPermission) tokens.statusVerified else tokens.statusBlocked,
          )
          MonospaceTelemetryRow(
            "BLUETOOTH_CONNECT",
            if (uiState.hasBluetoothPermission) "GRANTED" else "DENIED",
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text =
              "For uninterrupted background sound masking and live DSP, allow Unrestricted Battery usage for SonicShield in Android Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onRequestPermissions,
              border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
              Text("Permissions", color = tokens.textPrimary)
            }
            OutlinedButton(
              onClick = {
                val intent =
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                      data = Uri.fromParts("package", context.packageName, null)
                    }
                  } else {
                    Intent(Settings.ACTION_SETTINGS)
                  }
                runCatching { context.startActivity(intent) }
              },
              border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
              Text("Battery Settings", color = tokens.textPrimary)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OptionPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  Surface(
    modifier = modifier.height(48.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    shape = RoundedCornerShape(10.dp),
    color = if (selected) tokens.accentPrimary else tokens.surfaceElevated,
    border =
      BorderStroke(
        1.dp,
        if (selected) tokens.accentPrimary else tokens.hairlineBorder,
      ),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (selected) tokens.onAccentPrimary else tokens.textMuted,
      )
    }
  }
}

@Composable
private fun SettingSwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = tokens.textSecondary,
      modifier = Modifier.weight(1f).padding(end = 12.dp),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = tokens.onAccentPrimary,
          checkedTrackColor = tokens.accentPrimary,
          uncheckedThumbColor = tokens.textMuted,
          uncheckedTrackColor = tokens.surfaceElevated,
          uncheckedBorderColor = tokens.hairlineBorder,
        ),
    )
  }
}

private const val TERMS_AND_CONDITIONS_TEXT =
  """SonicShield 2.2 is an offline audio sound-masking, spectral analysis, and experimental active noise cancellation workbench.

1. Experimental Research Scope
True active noise cancellation requires dedicated ultra-low-latency hardware and earcup reference + error microphones. SonicShield evaluates connected hardware honestly across six compatibility tiers and is not a certified medical device or hearing protector.

2. Hearing & Acoustic Safety
Live DSP pass-through gain is hard-capped in software, and speaker-feedback guarding automatically mutes pass-through when external headphones disconnect. Always verify safe headphone listening levels.

3. Purchases & Trial Unlocks
Optional Lifetime Pro purchases are processed through Google Play Billing. Optional 24-hour trial passes granted via completed rewarded videos expire automatically after 24 hours."""

private const val PRIVACY_POLICY_TEXT =
  """SonicShield 2.2 Privacy Policy

1. Strictly On-Device Audio Processing
All microphone capture, FFT analysis, experimental ANC DSP, and procedural sound synthesis run 100% locally in volatile device memory (RAM). Audio is never recorded to disk, uploaded, transmitted, or analyzed in the cloud.

2. Monetization Services Only
Network permissions are used solely by Google Play Billing (for optional Lifetime Pro purchases and restore queries) and the Google Mobile Ads SDK when an ad-free Lifetime plan is not active and you opt in to watch a rewarded video.

3. Local Preferences Only
Theme preferences, favorite sounds, custom mixer presets, and calibration metrics are stored locally on your device."""
