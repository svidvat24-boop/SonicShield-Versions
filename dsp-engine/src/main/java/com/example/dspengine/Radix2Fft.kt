package com.example.dspengine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation in-place Cooley-Tukey Radix-2 FFT with pre-computed twiddle factors
 * and Hann window coefficients.
 */
class Radix2Fft(val size: Int = 1024) {
  init {
    require(size > 0 && (size and (size - 1)) == 0) { "FFT size must be a power of 2" }
  }

  private val logN: Int = Integer.numberOfTrailingZeros(size)
  private val bitRev = IntArray(size)
  private val cosTable = FloatArray(size / 2)
  private val sinTable = FloatArray(size / 2)
  private val hannWindow = FloatArray(size)
  private val windowNormFactor: Float

  init {
    for (i in 0 until size) {
      var rev = 0
      var x = i
      for (b in 0 until logN) {
        rev = (rev shl 1) or (x and 1)
        x = x ushr 1
      }
      bitRev[i] = rev
    }

    for (k in 0 until size / 2) {
      val angle = -2.0 * PI * k / size
      cosTable[k] = cos(angle).toFloat()
      sinTable[k] = sin(angle).toFloat()
    }

    var windowSum = 0.0
    for (n in 0 until size) {
      val w = 0.5 * (1.0 - cos((2.0 * PI * n) / (size - 1)))
      hannWindow[n] = w.toFloat()
      windowSum += w
    }
    windowNormFactor = (2.0 / windowSum.coerceAtLeast(1.0)).toFloat()
  }

  /**
   * Computes single-sided magnitude spectrum in dBFS into [magDbOut] (size >= size / 2).
   * [scratchReal] and [scratchImag] must have length >= [size]. Zero allocations.
   */
  fun computeMagnitudeDbfs(
    timeSamples: FloatArray,
    scratchReal: FloatArray,
    scratchImag: FloatArray,
    magDbOut: FloatArray,
  ) {
    for (i in 0 until size) {
      val j = bitRev[i]
      scratchReal[j] = timeSamples[i] * hannWindow[i]
      scratchImag[j] = 0f
    }

    var halfStep = 1
    while (halfStep < size) {
      val step = halfStep shl 1
      val tableStep = size / step
      for (group in 0 until size step step) {
        var twiddleIdx = 0
        for (pair in 0 until halfStep) {
          val i1 = group + pair
          val i2 = i1 + halfStep
          val wr = cosTable[twiddleIdx]
          val wi = sinTable[twiddleIdx]

          val tr = wr * scratchReal[i2] - wi * scratchImag[i2]
          val ti = wr * scratchImag[i2] + wi * scratchReal[i2]

          scratchReal[i2] = scratchReal[i1] - tr
          scratchImag[i2] = scratchImag[i1] - ti
          scratchReal[i1] = scratchReal[i1] + tr
          scratchImag[i1] = scratchImag[i1] + ti

          twiddleIdx += tableStep
        }
      }
      halfStep = step
    }

    val halfSize = size / 2
    for (bin in 0 until halfSize) {
      val re = scratchReal[bin]
      val im = scratchImag[bin]
      val mag = sqrt(re * re + im * im) * windowNormFactor
      magDbOut[bin] = if (mag > 1e-6f) (20f * log10(mag)).coerceIn(-96f, 0f) else -96f
    }
  }
}
