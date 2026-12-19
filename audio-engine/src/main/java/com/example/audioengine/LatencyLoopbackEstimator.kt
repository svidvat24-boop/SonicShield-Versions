package com.example.audioengine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates a deterministic low-level logarithmic/linear sine chirp and estimates
 * actual acoustic/electrical round-trip latency via normalized cross-correlation.
 * No external allocations happen during correlation once buffers are prepared.
 */
object LatencyLoopbackEstimator {

  fun generateChirp(sampleRateHz: Int, durationMs: Int = 24, amplitude: Float = 0.14f): FloatArray {
    val length = ((sampleRateHz * durationMs) / 1000).coerceAtLeast(64)
    val chirp = FloatArray(length)
    val f0 = 900.0
    val f1 = 3600.0
    val totalTime = length.toDouble() / sampleRateHz.toDouble()
    val k = (f1 - f0) / totalTime

    for (n in 0 until length) {
      val t = n.toDouble() / sampleRateHz.toDouble()
      val phase = 2.0 * PI * (f0 * t + 0.5 * k * t * t)
      // Hann window edges to prevent speaker click
      val window = 0.5 * (1.0 - cos((2.0 * PI * n) / (length - 1)))
      chirp[n] = (sin(phase) * window * amplitude).toFloat()
    }
    return chirp
  }

  data class CorrelationResult(
    val lagSamples: Int,
    val latencyMs: Float,
    val confidence: Float,
  )

  fun estimateLag(
    referenceChirp: FloatArray,
    recordedWindow: FloatArray,
    sampleRateHz: Int,
    minLagSamples: Int = 16,
  ): CorrelationResult? {
    if (referenceChirp.isEmpty() || recordedWindow.size <= referenceChirp.size + minLagSamples) {
      return null
    }

    var refEnergy = 0.0
    for (v in referenceChirp) {
      refEnergy += v * v
    }
    if (refEnergy <= 1e-9) return null

    var bestLag = -1
    var bestScore = 0.0
    val maxLag = recordedWindow.size - referenceChirp.size

    for (lag in minLagSamples until maxLag) {
      var dot = 0.0
      var segEnergy = 0.0
      for (i in referenceChirp.indices) {
        val sample = recordedWindow[lag + i].toDouble()
        dot += referenceChirp[i] * sample
        segEnergy += sample * sample
      }
      val denom = sqrt(refEnergy * segEnergy)
      if (denom > 1e-9) {
        val normalized = kotlin.math.abs(dot) / denom
        if (normalized > bestScore) {
          bestScore = normalized
          bestLag = lag
        }
      }
    }

    if (bestLag < 0 || bestScore < 0.35) {
      return null
    }

    val latencyMs = (bestLag.toFloat() / sampleRateHz.toFloat()) * 1000f
    return CorrelationResult(
      lagSamples = bestLag,
      latencyMs = latencyMs,
      confidence = bestScore.toFloat().coerceIn(0f, 1f),
    )
  }
}
