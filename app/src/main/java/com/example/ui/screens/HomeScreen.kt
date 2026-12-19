package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.SonicShieldUiState
import com.example.audioengine.AudioEngineState
import com.example.audioengine.StreamStabilityStatus
import com.example.calibration.SonicShieldSettings
import com.example.devicemanager.HardwareCapabilityTier
import com.example.dspengine.OperatingMode
import com.example.monetization.EntitlementState
import com.example.monetization.FeatureId
import com.example.noiseanalyzer.SpectrumSnapshot
import com.example.soundengine.SoundCatalog
import com.example.soundengine.SoundProfileDefinition
import com.example.uicomponents.BasaltPanel
import com.example.uicomponents.LiveMicIndicatorPill
import com.example.uicomponents.LiveSpectrumCanvas
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.MonospaceTelemetryRow
import com.example.uicomponents.PaperWhiteBadge
import com.example.uicomponents.PipelineVerificationStrip
import com.example.uicomponents.TactileTransportDeck
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
  uiState: SonicShieldUiState,
  spectrumFlow: StateFlow<SpectrumSnapshot>,
  onRequestPermissions: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onStop: () -> Unit,
  onSelectMode: (OperatingMode) -> Unit,
  onUpdateSettings: ((SonicShieldSettings) -> SonicShieldSettings) -> Unit,
  onRunCalibration: () -> Unit,
  onRunLatencyProbe: () -> Unit,
  onToggleMaskingPlayPause: () -> Unit,
  onApplyProfile: (SoundProfileDefinition) -> Unit,
  onOpenPaywall: (FeatureId?) -> Unit,
  onOpenQuickControls: () -> Unit,
  onNavigateToSounds: () -> Unit,
  onNavigateToAnalyzer: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val tel = uiState.telemetry
  val hw = uiState.hardware
  val dsp = uiState.dspReport
  val tier = hw.duplexAssessment.capabilityTier

  val isRunning = tel.state == AudioEngineState.RUNNING
  val isPaused = tel.state == AudioEngineState.PAUSED
  val canStop = tel.state != AudioEngineState.IDLE
  val rmsNormalized = ((tel.inputRmsDbfs + 72f) / 72f).coerceIn(0f, 1f)
  val activeLatencyMs =
    tel.latency.measuredLoopbackProbeMs
      ?: tel.latency.measuredTimestampOffsetMs
      ?: hw.duplexAssessment.estimatedBasePipelineLatencyMs

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isTwoPane = maxWidth >= 780.dp

    if (isTwoPane) {
      Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        LazyColumn(
          modifier = Modifier.weight(0.54f),
          contentPadding = PaddingValues(bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          item(key = "header") {
            HomeHeader(
              uiState = uiState,
              isRunning = isRunning,
              onOpenPaywall = onOpenPaywall,
            )
          }
          if (!uiState.hasRecordPermission || !uiState.hasBluetoothPermission) {
            item(key = "permissions") {
              PermissionsNoticePanel(onRequestPermissions = onRequestPermissions)
            }
          }
          item(key = "transport") {
            HeroTransportCard(
              uiState = uiState,
              isRunning = isRunning,
              isPaused = isPaused,
              canStop = canStop,
              rmsNormalized = rmsNormalized,
              activeLatencyMs = activeLatencyMs,
              onTogglePlayPause = onTogglePlayPause,
              onStop = onStop,
              onOpenAnalyzer = onNavigateToAnalyzer,
            )
          }
          item(key = "sound_profiles") {
            SoundMaskingQuickCard(
              uiState = uiState,
              onToggleMaskingPlayPause = onToggleMaskingPlayPause,
              onApplyProfile = onApplyProfile,
              onOpenQuickControls = onOpenQuickControls,
              onNavigateToSounds = onNavigateToSounds,
            )
          }
        }

        LazyColumn(
          modifier = Modifier.weight(0.46f),
          contentPadding = PaddingValues(bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          item(key = "modes") {
            OperatingModeStrip(
              uiState = uiState,
              onSelectMode = onSelectMode,
            )
          }
          item(key = "mode_panel") {
            ModeEngineeringCard(
              uiState = uiState,
              isRunning = isRunning,
              tierNumber = tier.tierNumber,
              onUpdateSettings = onUpdateSettings,
              onRunCalibration = onRunCalibration,
              onRunLatencyProbe = onRunLatencyProbe,
            )
          }
          item(key = "live_spectrum") {
            LiveDashboardSpectrumCard(
              spectrumFlow = spectrumFlow,
              showPeakHold = uiState.settings.showPeakHold,
              onOpenAnalyzer = onNavigateToAnalyzer,
            )
          }
        }
      }
    } else {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
      ) {
        LazyColumn(
          modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          item(key = "header") {
            HomeHeader(
              uiState = uiState,
              isRunning = isRunning,
              onOpenPaywall = onOpenPaywall,
            )
          }
          if (!uiState.hasRecordPermission || !uiState.hasBluetoothPermission) {
            item(key = "permissions") {
              PermissionsNoticePanel(onRequestPermissions = onRequestPermissions)
            }
          }
          item(key = "transport") {
            HeroTransportCard(
              uiState = uiState,
              isRunning = isRunning,
              isPaused = isPaused,
              canStop = canStop,
              rmsNormalized = rmsNormalized,
              activeLatencyMs = activeLatencyMs,
              onTogglePlayPause = onTogglePlayPause,
              onStop = onStop,
              onOpenAnalyzer = onNavigateToAnalyzer,
            )
          }
          item(key = "sound_profiles") {
            SoundMaskingQuickCard(
              uiState = uiState,
              onToggleMaskingPlayPause = onToggleMaskingPlayPause,
              onApplyProfile = onApplyProfile,
              onOpenQuickControls = onOpenQuickControls,
              onNavigateToSounds = onNavigateToSounds,
            )
          }
          item(key = "modes") {
            OperatingModeStrip(
              uiState = uiState,
              onSelectMode = onSelectMode,
            )
          }
          item(key = "mode_panel") {
            ModeEngineeringCard(
              uiState = uiState,
              isRunning = isRunning,
              tierNumber = tier.tierNumber,
              onUpdateSettings = onUpdateSettings,
              onRunCalibration = onRunCalibration,
              onRunLatencyProbe = onRunLatencyProbe,
            )
          }
          item(key = "live_spectrum") {
            LiveDashboardSpectrumCard(
              spectrumFlow = spectrumFlow,
              showPeakHold = uiState.settings.showPeakHold,
              onOpenAnalyzer = onNavigateToAnalyzer,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HomeHeader(
  uiState: SonicShieldUiState,
  isRunning: Boolean,
  onOpenPaywall: (FeatureId?) -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val entitlement = uiState.entitlement
  val hw = uiState.hardware
  val tier = hw.duplexAssessment.capabilityTier

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        text = "SONICSHIELD",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = tokens.textPrimary,
      )
      Text(
        text = "OFFLINE AUDIO WORKBENCH • TIER ${tier.tierNumber}/6",
        style = MaterialTheme.typography.labelSmall,
        color = tokens.textMuted,
      )
    }
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        modifier =
          Modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable { onOpenPaywall(null) }
            .testTag("home_entitlement_chip"),
        shape = RoundedCornerShape(999.dp),
        color = if (entitlement.hasPremiumAccess) tokens.accentPrimary else tokens.surfaceElevated,
        border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
      ) {
        Box(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text =
              when (entitlement.state) {
                EntitlementState.PREMIUM_LIFETIME -> "PRO"
                EntitlementState.PREMIUM_TEMPORARY -> "24H PASS"
                EntitlementState.PREMIUM_SUBSCRIPTION -> "PRO SUB"
                else -> "UPGRADE"
              },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (entitlement.hasPremiumAccess) tokens.onAccentPrimary else tokens.textPrimary,
          )
        }
      }

      LiveMicIndicatorPill(
        isMicActive = isRunning,
        isMaskingActive = uiState.soundStatus.isPlaying,
        routeLabel = if (hw.microphoneRoute.isUsingExternalHeadsetMic) "HEADSET" else "DEVICE",
      )
    }
  }
}

@Composable
private fun PermissionsNoticePanel(onRequestPermissions: () -> Unit) {
  val tokens = LocalSonicShieldTokens.current
  BasaltPanel(highlighted = true) {
    Text(
      text = "MICROPHONE & HEADPHONE ROUTING ACCESS",
      style = MaterialTheme.typography.labelMedium,
      color = tokens.textPrimary,
      fontWeight = FontWeight.Bold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text =
        "Sound Masking plays anytime with zero permissions. Grant Mic & Bluetooth access to enable live FFT analysis, latency probes, and adaptive listening strictly on-device.",
      style = MaterialTheme.typography.bodySmall,
      color = tokens.textMuted,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Button(
      onClick = onRequestPermissions,
      colors =
        ButtonDefaults.buttonColors(
          containerColor = tokens.accentPrimary,
          contentColor = tokens.onAccentPrimary,
        ),
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("grant_permissions_button"),
    ) {
      Text("Enable Live Mic & Headphone Detection", fontWeight = FontWeight.SemiBold)
    }
  }
}

@Composable
private fun HeroTransportCard(
  uiState: SonicShieldUiState,
  isRunning: Boolean,
  isPaused: Boolean,
  canStop: Boolean,
  rmsNormalized: Float,
  activeLatencyMs: Float,
  onTogglePlayPause: () -> Unit,
  onStop: () -> Unit,
  onOpenAnalyzer: () -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val hw = uiState.hardware
  val tel = uiState.telemetry
  val dsp = uiState.dspReport

  BasaltPanel {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .clickable(onClick = onOpenAnalyzer)
          .padding(vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Headphones,
          contentDescription = null,
          tint = tokens.textPrimary,
          modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = hw.primaryOutput?.productName ?: "No Headphones Connected",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              "${hw.primaryOutput?.transport?.label ?: "Built-in Speaker"} • ${
                hw.primaryInput?.deviceTypeName ?: "No Mic"
              }",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Spacer(modifier = Modifier.width(8.dp))
      PaperWhiteBadge(
        text = String.format(Locale.US, "%.1f ms", activeLatencyMs),
        inverted = isRunning,
      )
    }

    Spacer(modifier = Modifier.height(16.dp))

    TactileTransportDeck(
      isRunning = isRunning,
      isPaused = isPaused,
      canStop = canStop,
      rmsNormalized = rmsNormalized,
      onPlayPauseClick = onTogglePlayPause,
      onStopClick = onStop,
    )

    Spacer(modifier = Modifier.height(14.dp))

    Text(
      text = tel.errorMessage ?: dsp.gateNote,
      style = MaterialTheme.typography.bodySmall,
      color =
        when {
          tel.errorMessage != null -> tokens.statusBlocked
          tel.speakerFeedbackGuardActive -> tokens.statusWarning
          isRunning -> tokens.textSecondary
          else -> tokens.textMuted
        },
      modifier = Modifier.testTag("engine_status_text"),
    )

    Spacer(modifier = Modifier.height(12.dp))

    PipelineVerificationStrip(
      captured = dsp.isCapturing,
      analyzed = dsp.isAnalyzingSpectrum,
      processed = dsp.isDspProcessingActive,
      outputActive = dsp.isAudioOutputActive,
      ancVerified = dsp.acousticCancellationVerified,
    )
  }
}

@Composable
private fun SoundMaskingQuickCard(
  uiState: SonicShieldUiState,
  onToggleMaskingPlayPause: () -> Unit,
  onApplyProfile: (SoundProfileDefinition) -> Unit,
  onOpenQuickControls: () -> Unit,
  onNavigateToSounds: () -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val sound = uiState.soundStatus
  val unlockedProfiles = uiState.entitlement.isFeatureUnlocked(FeatureId.PREMIUM_SOUND_PROFILES)

  BasaltPanel {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "SOUND SHIELD & PROFILES",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
        Text(
          text =
            if (sound.isPlaying) {
              "Playing ${sound.activeLayers.size} acoustic layer(s) • ${(sound.masterVolume * 100).roundToInt()}%"
            } else {
              "Offline White, Pink, Brown & ambient sound masking"
            },
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textMuted,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = onOpenQuickControls,
          border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
          modifier = Modifier.heightIn(min = 48.dp).testTag("home_timer_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Timer,
            contentDescription = "Sleep timer and volume",
            tint = tokens.textPrimary,
            modifier = Modifier.size(18.dp),
          )
        }
        Button(
          onClick = onToggleMaskingPlayPause,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (sound.isPlaying) tokens.accentPrimary else tokens.surfaceElevated,
              contentColor = if (sound.isPlaying) tokens.onAccentPrimary else tokens.textPrimary,
            ),
          border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
          modifier = Modifier.heightIn(min = 48.dp).testTag("home_masking_toggle"),
        ) {
          Icon(
            imageVector = if (sound.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (sound.isPlaying) "Pause sound shield" else "Play sound shield",
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(if (sound.isPlaying) "Masking" else "Mask")
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SoundCatalog.profiles.forEach { profile ->
        val selected = sound.activeProfileId == profile.id
        val locked = profile.isPremium && !unlockedProfiles
        Surface(
          modifier =
            Modifier.heightIn(min = 48.dp)
              .clip(RoundedCornerShape(12.dp))
              .clickable { onApplyProfile(profile) }
              .testTag("profile_chip_${profile.id}"),
          shape = RoundedCornerShape(12.dp),
          color = if (selected) tokens.accentPrimary else tokens.surfaceElevated,
          border =
            BorderStroke(
              1.dp,
              if (selected) tokens.accentPrimary else tokens.hairlineBorder,
            ),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (locked) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Pro profile",
                tint = if (selected) tokens.onAccentPrimary else tokens.textMuted,
                modifier = Modifier.size(14.dp),
              )
            }
            Text(
              text = profile.title,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = if (selected) tokens.onAccentPrimary else tokens.textPrimary,
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(8.dp))
    OutlinedButton(
      onClick = onNavigateToSounds,
      border = BorderStroke(1.dp, tokens.hairlineBorder),
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("home_open_sounds_button"),
    ) {
      Text("Open Sound Library & Custom Mixer", color = tokens.textPrimary)
    }
  }
}

@Composable
private fun OperatingModeStrip(
  uiState: SonicShieldUiState,
  onSelectMode: (OperatingMode) -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val ancUnlocked = uiState.entitlement.isFeatureUnlocked(FeatureId.EXPERIMENTAL_ANC_MODES)

  Column {
    Text(
      text = "DSP OPERATING MODE",
      style = MaterialTheme.typography.labelMedium,
      color = tokens.textMuted,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OperatingMode.entries.forEach { mode ->
        val selected = uiState.operatingMode == mode
        val locked = mode == OperatingMode.EXPERIMENTAL_ANC && !ancUnlocked
        Surface(
          modifier =
            Modifier.height(48.dp)
              .clip(RoundedCornerShape(12.dp))
              .clickable { onSelectMode(mode) }
              .testTag("mode_${mode.name}"),
          shape = RoundedCornerShape(12.dp),
          color = if (selected) tokens.accentPrimary else tokens.surfaceCard,
          border =
            BorderStroke(
              1.dp,
              if (selected) tokens.accentPrimary else tokens.hairlineBorder,
            ),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (locked) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Pro feature",
                tint = if (selected) tokens.onAccentPrimary else tokens.textMuted,
                modifier = Modifier.size(13.dp),
              )
            }
            Text(
              text = mode.shortLabel.uppercase(Locale.US),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = if (selected) tokens.onAccentPrimary else tokens.textMuted,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ModeEngineeringCard(
  uiState: SonicShieldUiState,
  isRunning: Boolean,
  tierNumber: Int,
  onUpdateSettings: ((SonicShieldSettings) -> SonicShieldSettings) -> Unit,
  onRunCalibration: () -> Unit,
  onRunLatencyProbe: () -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val tel = uiState.telemetry
  val dsp = uiState.dspReport
  val diag = tel.diagnostics
  val tier = uiState.hardware.duplexAssessment.capabilityTier

  BasaltPanel(highlighted = uiState.operatingMode == OperatingMode.EXPERIMENTAL_ANC) {
    AnimatedContent(
      targetState = uiState.operatingMode,
      transitionSpec = { fadeIn() togetherWith fadeOut() },
      label = "mode_panel_transition",
    ) { activeMode ->
      Column {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = activeMode.label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          PaperWhiteBadge(
            text = "${diag.backend.label.uppercase(Locale.US)} • T$tierNumber",
            inverted = false,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = activeMode.summary,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textMuted,
        )
        Spacer(modifier = Modifier.height(10.dp))

        when (activeMode) {
          OperatingMode.EXPERIMENTAL_ANC -> {
            val nb = dsp.narrowbandStatus
            val fx = dsp.fxLmsStatus
            MonospaceTelemetryRow(
              "6-Tier Gate",
              tier.title,
              accentColor =
                if (tier == HardwareCapabilityTier.EXPERIMENTALLY_VALIDATED_ANC) {
                  tokens.statusVerified
                } else {
                  tokens.statusWarning
                },
            )
            MonospaceTelemetryRow(
              "Tonal Tracker",
              when {
                nb.tonalLockActive ->
                  String.format(
                    Locale.US,
                    "LOCK %.1f Hz (+%.1f dB)",
                    nb.detectedFundamentalHz,
                    nb.tonalityProminenceDb,
                  )
                nb.broadbandNoiseGuardTripped -> "STANDBY (BROADBAND)"
                else -> "SCANNING (50–450 Hz)"
              },
              accentColor = if (nb.tonalLockActive) tokens.statusVerified else tokens.textMuted,
            )
            MonospaceTelemetryRow(
              "FxLMS Research Path",
              if (fx.hardwareGateOpen) {
                if (fx.secondaryPathIdentified) "ACTIVE (S_hat OK)" else "READY FOR S(z) ID"
              } else {
                "GATED OFF (NO EARCUP MIC)"
              },
              accentColor = if (fx.hardwareGateOpen) tokens.statusVerified else tokens.statusWarning,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = onRunLatencyProbe,
              enabled = isRunning,
              border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("latency_probe_button"),
            ) {
              Text("Measure Loopback Latency (24ms Chirp)", color = tokens.textPrimary)
            }
          }

          OperatingMode.ADAPTIVE_AUDIO -> {
            ModeSwitchRow(
              label = "Sub-Bass Rumble Cut (120 Hz HPF)",
              checked = uiState.settings.adaptiveRumbleCutEnabled,
              testTag = "toggle_rumble_cut",
              onCheckedChange = { enabled ->
                onUpdateSettings { it.copy(adaptiveRumbleCutEnabled = enabled) }
              },
            )
            ModeSwitchRow(
              label = "Speech Presence Clarity (+4.5 dB @ 2.2 kHz)",
              checked = uiState.settings.adaptiveSpeechBoostEnabled,
              testTag = "toggle_speech_boost",
              onCheckedChange = { enabled ->
                onUpdateSettings { it.copy(adaptiveSpeechBoostEnabled = enabled) }
              },
            )
            ModeSwitchRow(
              label = "Route Processed Audio to Headphones",
              checked = uiState.settings.adaptiveAmbientMixEnabled,
              testTag = "toggle_ambient_mix",
              onCheckedChange = { enabled ->
                onUpdateSettings { it.copy(adaptiveAmbientMixEnabled = enabled) }
              },
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text =
                "Safety Output Ceiling: ${(uiState.settings.outputSafetyCeiling * 100).roundToInt()}%",
              style = MaterialTheme.typography.labelMedium,
              color = tokens.textMuted,
            )
            Slider(
              value = uiState.settings.outputSafetyCeiling,
              onValueChange = { v -> onUpdateSettings { it.copy(outputSafetyCeiling = v) } },
              valueRange = 0.05f..0.35f,
              colors =
                SliderDefaults.colors(
                  thumbColor = tokens.accentPrimary,
                  activeTrackColor = tokens.accentPrimary,
                  inactiveTrackColor = tokens.hairlineBorder,
                ),
            )
          }

          OperatingMode.CALIBRATION -> {
            Button(
              onClick = onRunCalibration,
              enabled = !uiState.isCalibrating,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = tokens.accentPrimary,
                  contentColor = tokens.onAccentPrimary,
                ),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("run_calibration_button"),
            ) {
              Text(
                if (uiState.isCalibrating) "Calibrating Acoustic Path..."
                else "Run Calibration & Save Locally",
                fontWeight = FontWeight.SemiBold,
              )
            }
            uiState.calibrationStatusMessage?.let { msg ->
              Spacer(modifier = Modifier.height(8.dp))
              Text(text = msg, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
            }
          }

          OperatingMode.NOISE_ANALYZER,
          OperatingMode.STANDARD -> {
            MonospaceTelemetryRow(
              "Engine Format",
              "${tel.sampleRateHz} Hz • ${diag.framesPerBurst} / ${diag.activeBufferSizeFrames} fr",
            )
            MonospaceTelemetryRow(
              "Stream Stability / XRuns",
              "${diag.streamStability.label} (In ${diag.inputXRuns} • Out ${diag.outputXRuns})",
              accentColor =
                when (diag.streamStability) {
                  StreamStabilityStatus.STABLE -> tokens.statusVerified
                  StreamStabilityStatus.MINOR_JITTER -> tokens.statusWarning
                  StreamStabilityStatus.DEGRADED -> tokens.statusBlocked
                },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun LiveDashboardSpectrumCard(
  spectrumFlow: StateFlow<SpectrumSnapshot>,
  showPeakHold: Boolean,
  onOpenAnalyzer: () -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val spectrum by spectrumFlow.collectAsStateWithLifecycle()

  BasaltPanel {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.GraphicEq,
          contentDescription = null,
          tint = tokens.textPrimary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "LIVE SPECTRUM",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
      }
      Text(
        text =
          if (spectrum.isActive) {
            String.format(
              Locale.US,
              "PEAK %.0f Hz • %.1f dBFS",
              spectrum.dominantFrequencyHz,
              spectrum.dominantMagnitudeDbfs,
            )
          } else {
            "OPEN ANALYZER"
          },
        style = MaterialTheme.typography.labelMedium,
        color = tokens.textMuted,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onOpenAnalyzer).padding(4.dp),
      )
    }
    Spacer(modifier = Modifier.height(10.dp))
    LiveSpectrumCanvas(
      fftBinsDb = spectrum.fftBinsDb,
      peakHoldDb = spectrum.peakHoldDb,
      showPeakHold = showPeakHold,
      isActive = spectrum.isActive,
    )
  }
}

@Composable
private fun ModeSwitchRow(
  label: String,
  checked: Boolean,
  testTag: String,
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
      modifier = Modifier.testTag(testTag),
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
