package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.SonicShieldUiState
import com.example.audioengine.AudioEngineState
import com.example.audioengine.StreamStabilityStatus
import com.example.devicemanager.AudioEndpointInfo
import com.example.devicemanager.HardwareCapabilityTier
import com.example.noiseanalyzer.SpectrumSnapshot
import com.example.uicomponents.BasaltPanel
import com.example.uicomponents.LiveSpectrumCanvas
import com.example.uicomponents.LiveWaveformCanvas
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.MonospaceTelemetryRow
import com.example.uicomponents.PaperWhiteBadge
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

private enum class AnalyzerSubTab(val label: String) {
  SPECTRUM("Spectrum & FFT"),
  HARDWARE("Hardware & Latency"),
}

@Composable
fun AnalyzerScreen(
  uiState: SonicShieldUiState,
  spectrumFlow: StateFlow<SpectrumSnapshot>,
  onRefreshDevices: () -> Unit,
  onRunLatencyProbe: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val spec by spectrumFlow.collectAsStateWithLifecycle()
  var activeSubTab by remember { mutableStateOf(AnalyzerSubTab.SPECTRUM) }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val twoPane = maxWidth >= 820.dp

    if (twoPane) {
      Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        SpectrumPane(
          uiState = uiState,
          spec = spec,
          modifier = Modifier.weight(0.52f),
        )
        HardwareDiagnosticsPane(
          uiState = uiState,
          onRefreshDevices = onRefreshDevices,
          onRunLatencyProbe = onRunLatencyProbe,
          modifier = Modifier.weight(0.48f),
        )
      }
    } else {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AnalyzerSubTab.entries.forEach { tab ->
              val selected = activeSubTab == tab
              Surface(
                modifier =
                  Modifier.weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { activeSubTab = tab }
                    .testTag("analyzer_tab_${tab.name}"),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) tokens.accentPrimary else tokens.surfaceCard,
                border =
                  BorderStroke(
                    1.dp,
                    if (selected) tokens.accentPrimary else tokens.hairlineBorder,
                  ),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) tokens.onAccentPrimary else tokens.textMuted,
                  )
                }
              }
            }
          }

          if (activeSubTab == AnalyzerSubTab.SPECTRUM) {
            SpectrumPane(
              uiState = uiState,
              spec = spec,
              modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
          } else {
            HardwareDiagnosticsPane(
              uiState = uiState,
              onRefreshDevices = onRefreshDevices,
              onRunLatencyProbe = onRunLatencyProbe,
              modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SpectrumPane(
  uiState: SonicShieldUiState,
  spec: SpectrumSnapshot,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "spec_header") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
          Text(
            text = "FREQUENCY ANALYZER",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Text(
            text = "1024-PT HANN RADIX-2 FFT • ${spec.sampleRateHz} Hz",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textMuted,
          )
        }
        PaperWhiteBadge(
          text = spec.noiseClass.label.uppercase(Locale.US),
          inverted = spec.isActive,
        )
      }
    }

    item(key = "metrics") {
      Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MetricBox(
          title = "DOMINANT FREQ",
          value =
            if (spec.isActive) String.format(Locale.US, "%.0f Hz", spec.dominantFrequencyHz)
            else "-- Hz",
          subtitle = String.format(Locale.US, "%.1f dBFS", spec.dominantMagnitudeDbfs),
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        MetricBox(
          title = "AMBIENT RMS",
          value =
            if (spec.isActive) String.format(Locale.US, "%.1f dBFS", spec.overallRmsDbfs)
            else "-96.0 dBFS",
          subtitle = String.format(Locale.US, "Centroid %.0f Hz", spec.spectralCentroidHz),
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
    }

    item(key = "fft") {
      BasaltPanel {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "FFT SPECTRUM (0 TO -90 dBFS)",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textPrimary,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = if (uiState.settings.logFrequencyScale) "LOG SCALE" else "LINEAR",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textMuted,
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        LiveSpectrumCanvas(
          fftBinsDb = spec.fftBinsDb,
          peakHoldDb = spec.peakHoldDb,
          showPeakHold = uiState.settings.showPeakHold,
          isActive = spec.isActive,
        )
      }
    }

    item(key = "waveform") {
      BasaltPanel {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "TIME-DOMAIN WAVEFORM",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textPrimary,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = String.format(Locale.US, "PEAK %.1f dBFS", spec.peakDbfs),
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textMuted,
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        LiveWaveformCanvas(
          samples = spec.waveformSamples,
          isActive = spec.isActive,
        )
      }
    }

    item(key = "bands") {
      BasaltPanel {
        Text(
          text = "SPECTRAL BAND ENERGY",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.textPrimary,
          fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(10.dp))
        BandEnergyBar("Sub-Bass (20–60 Hz)", spec.bandEnergies.subBassDb, spec.isActive)
        BandEnergyBar("Bass (60–250 Hz)", spec.bandEnergies.bassDb, spec.isActive)
        BandEnergyBar("Low-Mid (250–1 kHz)", spec.bandEnergies.lowMidDb, spec.isActive)
        BandEnergyBar("Presence (1–4 kHz)", spec.bandEnergies.presenceDb, spec.isActive)
        BandEnergyBar("Brilliance (4–16 kHz)", spec.bandEnergies.brillianceDb, spec.isActive)
        Spacer(modifier = Modifier.height(6.dp))
        MonospaceTelemetryRow(
          "Source Route",
          uiState.telemetry.routedInputDevice?.deviceName
            ?: uiState.hardware.primaryInput?.productName
            ?: "Inactive",
        )
      }
    }
  }
}

@Composable
private fun HardwareDiagnosticsPane(
  uiState: SonicShieldUiState,
  onRefreshDevices: () -> Unit,
  onRunLatencyProbe: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val hw = uiState.hardware
  val tel = uiState.telemetry
  val diag = tel.diagnostics
  val activeTier = hw.duplexAssessment.capabilityTier

  val orderedTiers =
    listOf(
      HardwareCapabilityTier.AUDIO_ANALYSIS_SUPPORTED,
      HardwareCapabilityTier.EXPERIMENTAL_NARROWBAND_SUPPORTED,
      HardwareCapabilityTier.FULL_DUPLEX_LOW_LATENCY_SUPPORTED,
      HardwareCapabilityTier.DUAL_REF_ERROR_MICS_AVAILABLE,
      HardwareCapabilityTier.EXPERIMENTALLY_VALIDATED_ANC,
      HardwareCapabilityTier.UNSUPPORTED_CONFIGURATION,
    )

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "hw_header") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
          Text(
            text = "HARDWARE & LATENCY",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          Text(
            text = "6-TIER ANC GATE & AAUDIO / OBOE DIAGNOSTICS",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textMuted,
          )
        }
        PaperWhiteBadge(text = "${hw.outputs.size} OUT • ${hw.inputs.size} IN", inverted = false)
      }
    }

    item(key = "verified_route") {
      BasaltPanel(highlighted = true) {
        Text(
          text = "VERIFIED AUDIO ROUTE",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        MonospaceTelemetryRow(
          "Connected Headphones",
          hw.primaryOutput?.productName ?: "None (Built-in Speaker)",
        )
        MonospaceTelemetryRow(
          "Connection Type",
          hw.primaryOutput?.transport?.label ?: "Built-in Hardware",
        )
        MonospaceTelemetryRow(
          "Input Microphone",
          hw.primaryInput?.let { "${it.productName} (${it.deviceTypeName})" } ?: "Unavailable",
        )
        MonospaceTelemetryRow(
          "External Mic Verified",
          if (hw.microphoneRoute.isUsingExternalHeadsetMic) "YES — HEADSET / USB MIC"
          else "NO — BUILT-IN PHONE MIC",
          accentColor =
            if (hw.microphoneRoute.isUsingExternalHeadsetMic) tokens.statusVerified
            else tokens.statusWarning,
        )
        MonospaceTelemetryRow(
          "Dual Ref+Error Mics",
          if (hw.microphoneRoute.hasDualExternalReferenceAndErrorMics) "YES (DUAL/MULTI-CH)"
          else "NO (SINGLE MIC)",
          accentColor =
            if (hw.microphoneRoute.hasDualExternalReferenceAndErrorMics) tokens.statusVerified
            else tokens.statusWarning,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = hw.microphoneRoute.routeVerificationNote,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textMuted,
        )
      }
    }

    item(key = "tier_gate") {
      BasaltPanel {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "6-TIER COMPATIBILITY GATE",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary,
          )
          PaperWhiteBadge(text = "TIER ${activeTier.tierNumber}", inverted = true)
        }
        Spacer(modifier = Modifier.height(8.dp))
        orderedTiers.forEach { tier ->
          val isCurrent = tier == activeTier
          MonospaceTelemetryRow(
            label = tier.title,
            value = if (isCurrent) "ACTIVE" else "—",
            accentColor = if (isCurrent) tokens.statusVerified else tokens.textMuted,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = activeTier.summary,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
      }
    }

    item(key = "latency_diag") {
      BasaltPanel {
        Text(
          text = "LATENCY & STREAM STABILITY",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        MonospaceTelemetryRow("Audio Backend", diag.backend.label)
        MonospaceTelemetryRow(
          "Sharing / Perf Mode",
          "${diag.sharingMode.label} • ${if (diag.lowLatencyPerformanceMode) "LOW_LATENCY" else "NORMAL"}",
        )
        MonospaceTelemetryRow(
          "Burst / Buffer",
          "${diag.framesPerBurst} / ${diag.activeBufferSizeFrames} fr (cap ${diag.bufferCapacityFrames})",
        )
        MonospaceTelemetryRow(
          "Callback (Avg / Max)",
          "${diag.callbackAvgMicros} µs / ${diag.callbackMaxMicros} µs",
        )
        MonospaceTelemetryRow(
          "XRuns (In / Out / Ring)",
          "${diag.inputXRuns} / ${diag.outputXRuns} / ${diag.analyzerRingOverruns}",
          accentColor =
            when (diag.streamStability) {
              StreamStabilityStatus.STABLE -> tokens.statusVerified
              StreamStabilityStatus.MINOR_JITTER -> tokens.statusWarning
              StreamStabilityStatus.DEGRADED -> tokens.statusBlocked
            },
        )
        MonospaceTelemetryRow("Round-Trip Estimate", tel.latency.latencySourceNote)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
          onClick = onRunLatencyProbe,
          enabled = tel.state == AudioEngineState.RUNNING,
          border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
          Text("Trigger 24ms Loopback Chirp Probe", color = tokens.textPrimary)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "Limitation: ${diag.loopbackVsAcousticDisclaimer}",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.statusWarning,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
          onClick = onRefreshDevices,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = tokens.accentPrimary,
              contentColor = tokens.onAccentPrimary,
            ),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("refresh_devices_button"),
        ) {
          Text("Re-Scan Hardware Audio Endpoints", fontWeight = FontWeight.SemiBold)
        }
      }
    }

    items(items = hw.outputs, key = { "out_${it.id}" }) { endpoint ->
      EndpointDetailCard(endpoint = endpoint, isPrimary = endpoint.id == hw.primaryOutput?.id)
    }
    items(items = hw.inputs, key = { "in_${it.id}" }) { endpoint ->
      EndpointDetailCard(endpoint = endpoint, isPrimary = endpoint.id == hw.primaryInput?.id)
    }
  }
}

@Composable
private fun MetricBox(
  title: String,
  value: String,
  subtitle: String,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  BasaltPanel(modifier = modifier) {
    Text(text = title, style = MaterialTheme.typography.labelMedium, color = tokens.textMuted)
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
      color = tokens.textPrimary,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
  }
}

@Composable
private fun BandEnergyBar(
  label: String,
  dbValue: Float,
  isActive: Boolean,
) {
  val tokens = LocalSonicShieldTokens.current
  val norm = ((dbValue + 90f) / 90f).coerceIn(0f, 1f)
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
      Text(
        text = String.format(Locale.US, "%.1f dBFS", dbValue),
        style = MaterialTheme.typography.labelMedium,
        color = tokens.textPrimary,
      )
    }
    Spacer(modifier = Modifier.height(5.dp))
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(6.dp)
          .clip(RoundedCornerShape(3.dp))
          .background(tokens.chartWell)
          .border(0.5.dp, tokens.hairlineBorder, RoundedCornerShape(3.dp)),
    ) {
      Box(
        modifier =
          Modifier.fillMaxWidth(if (isActive) norm else 0f)
            .fillMaxHeight()
            .background(tokens.accentPrimary),
      )
    }
  }
}

@Composable
private fun EndpointDetailCard(
  endpoint: AudioEndpointInfo,
  isPrimary: Boolean,
) {
  val tokens = LocalSonicShieldTokens.current
  BasaltPanel(highlighted = isPrimary) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = endpoint.productName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = tokens.textPrimary,
        modifier = Modifier.weight(1f).padding(end = 8.dp),
      )
      if (isPrimary) PaperWhiteBadge(text = "PRIMARY", inverted = true)
    }
    Spacer(modifier = Modifier.height(6.dp))
    MonospaceTelemetryRow("Type", endpoint.deviceTypeName)
    MonospaceTelemetryRow("Transport", endpoint.transport.label)
    MonospaceTelemetryRow(
      "Sample Rates",
      if (endpoint.sampleRatesHz.isEmpty()) "Dynamic / OS Managed"
      else endpoint.sampleRatesHz.joinToString(", ") { "$it Hz" },
    )
    MonospaceTelemetryRow(
      "Channels",
      if (endpoint.channelCounts.isEmpty()) "Auto"
      else endpoint.channelCounts.joinToString(", "),
    )
  }
}
