package com.example.dspengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class SonicShieldDspTest {

  @Test
  fun `radix2 fft detects exact 1500 Hz sine wave peak`() {
    val fftSize = 1024
    val sampleRate = 48000
    val fft = Radix2Fft(fftSize)
    val time =
      FloatArray(fftSize) { n ->
        (0.5 * sin(2.0 * PI * 1500.0 * n / sampleRate)).toFloat()
      }
    val real = FloatArray(fftSize)
    val imag = FloatArray(fftSize)
    val magDb = FloatArray(fftSize / 2)

    fft.computeMagnitudeDbfs(time, real, imag, magDb)

    val peakBin = magDb.indices.maxByOrNull { magDb[it] } ?: 0
    val peakHz = peakBin * (sampleRate.toFloat() / fftSize.toFloat())
    assertEquals(1500f, peakHz, 50f)
    assertTrue(magDb[peakBin] > -15f)
  }

  @Test
  fun `narrowband controller locks onto stationary 120 Hz tone and tracks shift to 210 Hz`() {
    val sr = 48000
    val controller = NarrowbandAncController()
    val block = 512
    val out = FloatArray(block)

    // Phase 1: feed 120 Hz stationary tone + 240 Hz harmonic across several FFT hops
    var sampleIdx = 0
    repeat(8) {
      val input =
        FloatArray(block) {
          val t = (sampleIdx++).toDouble() / sr
          (0.35 * sin(2.0 * PI * 120.0 * t) + 0.12 * sin(2.0 * PI * 240.0 * t)).toFloat()
        }
      controller.processBuffer(input, out, block, sr, ceiling = 0.20f, emitAntiNoise = true)
    }

    val status1 = controller.status
    assertTrue(status1.tonalLockActive)
    assertEquals(120f, status1.detectedFundamentalHz, 25f)
    assertTrue(status1.tonalityProminenceDb >= 8f)
    assertTrue(out.any { abs(it) > 1e-4f })

    // Phase 2: shift frequency to 210 Hz and ensure tracker locks onto new frequency
    repeat(8) {
      val input =
        FloatArray(block) {
          val t = (sampleIdx++).toDouble() / sr
          (0.35 * sin(2.0 * PI * 210.0 * t)).toFloat()
        }
      controller.processBuffer(input, out, block, sr, ceiling = 0.20f, emitAntiNoise = true)
    }

    val status2 = controller.status
    assertTrue(status2.tonalLockActive)
    assertEquals(210f, status2.detectedFundamentalHz, 25f)
  }

  @Test
  fun `narrowband controller refuses non-tonal broadband noise`() {
    val sr = 48000
    val controller = NarrowbandAncController()
    val rng = Random(42)
    val block = 512
    val out = FloatArray(block)

    repeat(6) {
      val broadband = FloatArray(block) { (rng.nextFloat() * 2f - 1f) * 0.25f }
      controller.processBuffer(broadband, out, block, sr, ceiling = 0.20f, emitAntiNoise = true)
    }

    val status = controller.status
    assertFalse(status.tonalLockActive)
    assertTrue(status.broadbandNoiseGuardTripped)
    assertTrue(out.all { it == 0f })
  }

  @Test
  fun `fxlms engine identifies secondary path and attenuates synthetic residual error`() {
    val fx = FxLmsResearchEngine(controlTaps = 32, secondaryPathTaps = 16, stepSizeMu = 0.08f)

    // Must remain strictly zero when hardware gate is closed
    assertEquals(0f, fx.processSample(0.4f, 0.4f), 0f)

    // Synthetic physical secondary path S(z): 3-sample delay + 0.7 gain
    val rng = Random(123)
    val probe = FloatArray(1500) { (rng.nextFloat() * 2f - 1f) * 0.3f }
    val errMeasured = FloatArray(1500) { n -> if (n >= 3) probe[n - 3] * 0.7f else 0f }

    fx.identifySecondaryPathOffline(probe, errMeasured, iterations = 3)
    assertTrue(fx.buildStatus().secondaryPathIdentified)
    val weights = fx.currentSecondaryPathWeights()
    assertTrue(weights[3] > 0.4f)

    // Now run closed-loop acoustic simulation with primary path P(z): 2-sample delay + 0.5 gain
    fx.setHardwareGate(true)
    val xHist = FloatArray(4000)
    val yHist = FloatArray(4000)
    for (n in 10 until 3500) {
      val x = (0.3 * sin(2.0 * PI * 140.0 * n / 16000.0)).toFloat()
      xHist[n] = x
      val d = xHist[n - 2] * 0.5f
      val secOut = yHist[n - 3] * 0.7f
      val residual = d + secOut
      yHist[n] = fx.processSample(x, residual)
    }

    assertTrue(fx.isStable)
    assertTrue(fx.residualReductionDb() < -3.0f)
  }

  @Test
  fun `experimental anc never outputs anti-noise when hardware gate is closed`() {
    var sinkCalls = 0
    val dsp =
      SonicShieldDspEngine { _, _, _ ->
        sinkCalls++
      }
    dsp.setOperatingMode(OperatingMode.EXPERIMENTAL_ANC)
    dsp.setHardwarePermissions(
      narrowbandPermitted = false,
      dualMicFxLmsPermitted = false,
      reason = "Bluetooth latency too high",
    )

    val input = FloatArray(256) { 0.4f }
    val output = FloatArray(256) { 0.99f }
    dsp.processBuffer(input, output, 256, 48000)

    assertEquals(1, sinkCalls)
    assertTrue(output.all { it == 0f })
    val report = dsp.buildRuntimeReport(isEngineRunning = true)
    assertFalse(report.experimentalAncGateOpen)
    assertFalse(report.acousticCancellationVerified)
  }

  @Test
  fun `adaptive audio shapes input within safety ceiling`() {
    val dsp = SonicShieldDspEngine { _, _, _ -> }
    dsp.setOperatingMode(OperatingMode.ADAPTIVE_AUDIO)
    dsp.setAdaptiveConfig(
      AdaptiveAudioConfig(
        rumbleCutEnabled = true,
        speechClarityEnabled = true,
        ambientAwarenessMixEnabled = true,
        outputCeiling = 0.20f,
      ),
    )

    val input = FloatArray(256) { n -> sin(2.0 * PI * 2000.0 * n / 48000.0).toFloat() * 0.8f }
    val output = FloatArray(256)
    dsp.processBuffer(input, output, 256, 48000)

    assertTrue(output.any { it != 0f })
    assertTrue(output.all { abs(it) <= 0.20f + 1e-4f })
  }
}
