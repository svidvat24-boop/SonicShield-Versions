package com.example.dspengine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Direct Form II Transposed 2nd-order IIR biquad filter with zero audio-thread allocations.
 */
class BiquadFilter {
  private var b0 = 1f
  private var b1 = 0f
  private var b2 = 0f
  private var a1 = 0f
  private var a2 = 0f

  private var z1 = 0f
  private var z2 = 0f

  fun reset() {
    z1 = 0f
    z2 = 0f
  }

  fun configureHighPass(sampleRateHz: Int, cutoffHz: Float, q: Float = 0.707f) {
    val w0 = 2.0 * PI * cutoffHz.toDouble() / sampleRateHz.toDouble()
    val cosW0 = cos(w0)
    val alpha = sin(w0) / (2.0 * q.toDouble())
    val a0 = 1.0 + alpha

    b0 = ((1.0 + cosW0) / 2.0 / a0).toFloat()
    b1 = (-(1.0 + cosW0) / a0).toFloat()
    b2 = ((1.0 + cosW0) / 2.0 / a0).toFloat()
    a1 = ((-2.0 * cosW0) / a0).toFloat()
    a2 = ((1.0 - alpha) / a0).toFloat()
  }

  fun configurePeakingEq(sampleRateHz: Int, centerHz: Float, q: Float, gainDb: Float) {
    val a = 10.0.pow(gainDb.toDouble() / 40.0)
    val w0 = 2.0 * PI * centerHz.toDouble() / sampleRateHz.toDouble()
    val cosW0 = cos(w0)
    val alpha = sin(w0) / (2.0 * q.toDouble())
    val a0 = 1.0 + alpha / a

    b0 = ((1.0 + alpha * a) / a0).toFloat()
    b1 = ((-2.0 * cosW0) / a0).toFloat()
    b2 = ((1.0 - alpha * a) / a0).toFloat()
    a1 = ((-2.0 * cosW0) / a0).toFloat()
    a2 = ((1.0 - alpha / a) / a0).toFloat()
  }

  fun configureLowShelf(sampleRateHz: Int, cutoffHz: Float, gainDb: Float) {
    val a = 10.0.pow(gainDb.toDouble() / 40.0)
    val w0 = 2.0 * PI * cutoffHz.toDouble() / sampleRateHz.toDouble()
    val cosW0 = cos(w0)
    val sinW0 = sin(w0)
    val alpha = sinW0 / 2.0 * sqrt(2.0)
    val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
    val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha

    b0 = ((a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0).toFloat()
    b1 = ((2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0).toFloat()
    b2 = ((a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0).toFloat()
    a1 = ((-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0).toFloat()
    a2 = (((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0).toFloat()
  }

  fun processSample(input: Float): Float {
    val out = b0 * input + z1
    z1 = b1 * input - a1 * out + z2
    z2 = b2 * input - a2 * out
    return out
  }
}
