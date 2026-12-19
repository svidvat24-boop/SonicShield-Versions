package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.audioengine.AudioEngineState
import com.example.audioengine.AudioEngineTelemetry
import com.example.calibration.SonicShieldSettings
import com.example.devicemanager.AncFeasibilityStatus
import com.example.devicemanager.AudioHardwareSnapshot
import com.example.devicemanager.AudioMicrophoneRouteInfo
import com.example.devicemanager.DuplexCapabilityAssessment
import com.example.devicemanager.HardwareCapabilityTier
import com.example.dspengine.DspRuntimeReport
import com.example.dspengine.OperatingMode
import com.example.noiseanalyzer.SpectrumSnapshot
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.SonicShieldTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `app name matches SonicShield`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("SonicShield", context.getString(R.string.app_name))
  }

  @Test
  fun `dashboard screen shows permission prompt and triggers play pause`() {
    var toggled = false
    val spectrumFlow = MutableStateFlow(SpectrumSnapshot())
    val state =
      SonicShieldUiState(
        hardware =
          AudioHardwareSnapshot(
            outputs = emptyList(),
            inputs = emptyList(),
            primaryOutput = null,
            primaryInput = null,
            microphoneRoute =
              AudioMicrophoneRouteInfo(
                isUsingExternalHeadsetMic = false,
                isUsingPhoneInternalMic = true,
                activeInputDevice = null,
                routeVerificationNote = "Using built-in mic",
                physicalMicCount = 1,
              ),
            hardwareOptimalSampleRateHz = 48000,
            hardwareOptimalFramesPerBuffer = 256,
            supportsUnprocessedSource = false,
            duplexAssessment =
              DuplexCapabilityAssessment(
                canRunSimultaneousInputOutput = false,
                simultaneousModeNote = "Speaker muted",
                estimatedBasePipelineLatencyMs = 13.7f,
                ancFeasibility = AncFeasibilityStatus.NOT_FEASIBLE_SPEAKER_FEEDBACK,
                capabilityTier = HardwareCapabilityTier.AUDIO_ANALYSIS_SUPPORTED,
                supportsNarrowbandAnc = false,
                supportsFxLmsResearch = false,
                limitations = listOf("No headphones connected"),
              ),
            audioMode = 0,
            isBluetoothScoOn = false,
            lastUpdatedMillis = 0L,
          ),
        telemetry = AudioEngineTelemetry(state = AudioEngineState.IDLE),
        dspReport = DspRuntimeReport(),
        settings = SonicShieldSettings(),
        calibrationProfiles = emptyList(),
        operatingMode = OperatingMode.NOISE_ANALYZER,
        hasRecordPermission = false,
        hasBluetoothPermission = true,
        isCalibrating = false,
        calibrationStatusMessage = null,
      )

    composeTestRule.setContent {
      SonicShieldTheme {
        DashboardScreen(
          uiState = state,
          spectrumFlow = spectrumFlow,
          onRequestPermissions = {},
          onTogglePlayPause = { toggled = true },
          onStop = {},
          onSelectMode = {},
          onUpdateSettings = {},
          onRunCalibration = {},
          onRunLatencyProbe = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("grant_permissions_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("play_pause_button").performClick()
    assertTrue(toggled)
  }
}
