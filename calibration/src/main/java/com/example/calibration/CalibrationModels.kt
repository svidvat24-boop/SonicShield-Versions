package com.example.calibration

enum class ThemePreference(val label: String) {
  SYSTEM("System"),
  DARK("Dark"),
  LIGHT("Light"),
}

data class CustomMixerPreset(
  val id: String,
  val name: String,
  val layers: Map<String, Float>,
  val createdAtMillis: Long,
)

data class DeviceCalibrationProfile(
  val deviceKey: String,
  val deviceName: String,
  val transportLabel: String,
  val measuredLatencyMs: Float,
  val ambientNoiseFloorDbfs: Float,
  val acousticTransferRatio: Float,
  val acousticCancellationVerified: Boolean,
  val calibratedAtMillis: Long,
  val notes: String,
)

data class SonicShieldSettings(
  val themePreference: ThemePreference = ThemePreference.DARK,
  val preferredSampleRateHz: Int = 0, // 0 = Auto hardware optimal
  val framesPerBuffer: Int = 256,
  val fftSmoothing: Float = 0.55f,
  val showPeakHold: Boolean = true,
  val logFrequencyScale: Boolean = true,
  val outputSafetyCeiling: Float = 0.22f,
  val adaptiveRumbleCutEnabled: Boolean = true,
  val adaptiveSpeechBoostEnabled: Boolean = true,
  val adaptiveAmbientMixEnabled: Boolean = true,
  val maskerMasterVolume: Float = 0.65f,
  val favoriteSoundIds: Set<String> = setOf("pink_noise", "soft_rain"),
  val defaultSleepTimerMinutes: Int = 30,
)
