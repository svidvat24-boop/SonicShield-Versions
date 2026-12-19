package com.example.noiseanalyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RealTimeNoiseAnalyzerTest {

  @Test
  fun `analyzer identifies low frequency rumble and dominant frequency from real PCM`() {
    val analyzer = RealTimeNoiseAnalyzer(fftSize = 1024, displayBandCount = 64)
    val sampleRate = 48000
    val samples =
      FloatArray(1024) { n ->
        (0.45 * sin(2.0 * PI * 95.0 * n / sampleRate)).toFloat()
      }

    analyzer.onAudioSamples(samples, samples.size, sampleRate)
    val snapshot = analyzer.analyzeFrame(sampleRate)

    assertTrue(snapshot.isActive)
    assertEquals(95f, snapshot.dominantFrequencyHz, 50f)
    assertEquals(NoiseEnvironmentClass.LOW_FREQ_RUMBLE, snapshot.noiseClass)
    assertTrue(snapshot.overallRmsDbfs > -20f)
    assertEquals(64, snapshot.fftBinsDb.size)
    assertEquals(128, snapshot.waveformSamples.size)
  }

  @Test
  fun `analyzer classifies speech presence when 2kHz mid band dominates`() {
    val analyzer = RealTimeNoiseAnalyzer(fftSize = 1024, displayBandCount = 64)
    val sampleRate = 48000
    val samples =
      FloatArray(1024) { n ->
        (0.35 * sin(2.0 * PI * 2100.0 * n / sampleRate)).toFloat()
      }

    analyzer.onAudioSamples(samples, samples.size, sampleRate)
    val snapshot = analyzer.analyzeFrame(sampleRate)

    assertEquals(NoiseEnvironmentClass.SPEECH_PRESENCE, snapshot.noiseClass)
    assertEquals(2100f, snapshot.dominantFrequencyHz, 60f)
  }
}
