package com.example.dspengine

import kotlin.math.abs

/**
 * Pre-allocated Leaky Normalized Least Mean Squares (NLMS) adaptive filter.
 * Used for experimental adaptive noise estimation and feedback-guarded cancellation research.
 * Never allocates on the audio thread.
 */
class NlmsAdaptiveFilter(
  val tapCount: Int = 64,
  private val stepSizeMu: Float = 0.08f,
  private val leakage: Float = 0.9995f,
  private val regularizationEps: Float = 1e-4f,
) {
  private val delayLine = FloatArray(tapCount)
  private val weights = FloatArray(tapCount)
  private var headIndex = 0

  @Volatile var isStable: Boolean = true
    private set

  @Volatile var lastWeightNorm: Float = 0f
    private set

  fun reset() {
    delayLine.fill(0f)
    weights.fill(0f)
    headIndex = 0
    isStable = true
    lastWeightNorm = 0f
  }

  /**
   * Predicts correlated signal component from [referenceSample] and adapts weights
   * using [errorSample] (residual between target and prediction).
   */
  fun processSample(referenceSample: Float, errorSample: Float): Float {
    delayLine[headIndex] = referenceSample

    var prediction = 0f
    var normEnergy = regularizationEps
    var idx = headIndex
    for (k in 0 until tapCount) {
      val x = delayLine[idx]
      prediction += weights[k] * x
      normEnergy += x * x
      idx = if (idx == 0) tapCount - 1 else idx - 1
    }

    // Stability guard against feedback blow-up
    if (!prediction.isFinite() || abs(prediction) > 1.5f) {
      reset()
      isStable = false
      return 0f
    }

    val adaptGain = (stepSizeMu * errorSample) / normEnergy
    var weightSumSq = 0f
    idx = headIndex
    for (k in 0 until tapCount) {
      val updated = (weights[k] * leakage) + (adaptGain * delayLine[idx])
      weights[k] = updated.coerceIn(-2.0f, 2.0f)
      weightSumSq += weights[k] * weights[k]
      idx = if (idx == 0) tapCount - 1 else idx - 1
    }

    lastWeightNorm = weightSumSq
    isStable = weightSumSq < 12f
    if (!isStable) {
      for (k in 0 until tapCount) weights[k] *= 0.5f
    }

    headIndex = (headIndex + 1) % tapCount
    return prediction.coerceIn(-0.95f, 0.95f)
  }
}
