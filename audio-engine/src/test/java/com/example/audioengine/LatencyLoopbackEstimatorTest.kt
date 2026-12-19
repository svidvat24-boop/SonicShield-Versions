package com.example.audioengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyLoopbackEstimatorTest {

  @Test
  fun `estimateLag recovers exact round trip delay from delayed chirp`() {
    val sampleRate = 48000
    val chirp = LatencyLoopbackEstimator.generateChirp(sampleRate, durationMs = 24, amplitude = 0.2f)
    val expectedLag = 720 // 15.0 ms at 48 kHz
    val recorded = FloatArray(sampleRate / 4) // 250 ms

    for (i in chirp.indices) {
      recorded[expectedLag + i] = chirp[i] * 0.5f
    }

    val result = LatencyLoopbackEstimator.estimateLag(chirp, recorded, sampleRate)
    assertNotNull(result)
    assertEquals(expectedLag, result!!.lagSamples)
    assertEquals(15.0f, result.latencyMs, 0.1f)
    assertTrue(result.confidence > 0.9f)
  }

  @Test
  fun `estimateLag returns null for silent buffer`() {
    val sampleRate = 48000
    val chirp = LatencyLoopbackEstimator.generateChirp(sampleRate)
    val silent = FloatArray(sampleRate / 4)

    val result = LatencyLoopbackEstimator.estimateLag(chirp, silent, sampleRate)
    assertNull(result)
  }
}
