package com.example.noiseanalyzer

enum class NoiseEnvironmentClass(val label: String) {
  QUIET_STUDIO("Quiet Environment"),
  LOW_FREQ_RUMBLE("Low-Frequency Rumble / HVAC"),
  SPEECH_PRESENCE("Voice / Mid-Band Dominant"),
  HIGH_FREQ_HISS("High-Frequency / Sibilant"),
  BROADBAND_AMBIENT("Broadband Ambient Noise"),
}

data class BandEnergySummary(
  val subBassDb: Float = -96f,
  val bassDb: Float = -96f,
  val lowMidDb: Float = -96f,
  val presenceDb: Float = -96f,
  val brillianceDb: Float = -96f,
)

data class SpectrumSnapshot(
  val fftBinsDb: FloatArray = FloatArray(64) { -96f },
  val peakHoldDb: FloatArray = FloatArray(64) { -96f },
  val waveformSamples: FloatArray = FloatArray(128) { 0f },
  val dominantFrequencyHz: Float = 0f,
  val dominantMagnitudeDbfs: Float = -96f,
  val spectralCentroidHz: Float = 0f,
  val overallRmsDbfs: Float = -96f,
  val peakDbfs: Float = -96f,
  val noiseClass: NoiseEnvironmentClass = NoiseEnvironmentClass.QUIET_STUDIO,
  val bandEnergies: BandEnergySummary = BandEnergySummary(),
  val sampleRateHz: Int = 48000,
  val isActive: Boolean = false,
) {
  override fun equals(other: Any?): Boolean =
    this === other || (other is SpectrumSnapshot && other.isActive == isActive && other.overallRmsDbfs == overallRmsDbfs && other.dominantFrequencyHz == dominantFrequencyHz)

  override fun hashCode(): Int = dominantFrequencyHz.hashCode() * 31 + overallRmsDbfs.hashCode()
}
