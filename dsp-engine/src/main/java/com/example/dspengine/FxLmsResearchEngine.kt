package com.example.dspengine

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class FxLmsStatus(
  val hardwareGateOpen: Boolean = false,
  val secondaryPathIdentified: Boolean = false,
  val secondaryPathTaps: Int = 32,
  val controlFilterTaps: Int = 64,
  val residualDeltaDb: Float = 0f,
  val isStable: Boolean = true,
  val divergenceResets: Int = 0,
  val statusMessage: String =
    "Gated OFF: Requires physical external Reference Mic + Earcup Error Mic.",
)

/**
 * Objective 5: Modular Filtered-x LMS (FxLMS) ANC Research Engine.
 *
 * Implements explicit:
 *  - Reference microphone signal x(n)
 *  - Earcup residual error microphone signal e(n)
 *  - Secondary acoustic path transfer model S_hat(z) (offline & online identification)
 *  - Filtered-x reference signal x'(n) = S_hat(z) * x(n)
 *  - Leaky normalized control filter W(z) updated on (x'(n), e(n))
 *  - Stability watchdog preventing divergent feedback gain
 *
 * Strictly gated OFF on hardware setups that lack both Reference and Error microphones.
 * Never fabricates an error microphone from a single phone mic.
 */
class FxLmsResearchEngine(
  val controlTaps: Int = 64,
  val secondaryPathTaps: Int = 32,
  private val stepSizeMu: Float = 0.04f,
  private val leakage: Float = 0.9996f,
  private val eps: Float = 1e-4f,
) {
  private val wControl = FloatArray(controlTaps)
  private val sHat = FloatArray(secondaryPathTaps).apply {
    // Default unit-delay initialization until offline secondary-path identification completes
    if (size > 2) this[2] = 1.0f else this[0] = 1.0f
  }

  private val refDelayLine = FloatArray(controlTaps)
  private val secDelayLine = FloatArray(secondaryPathTaps)
  private val filteredXDelayLine = FloatArray(controlTaps)

  private var refHead = 0
  private var secHead = 0
  private var fxHead = 0

  @Volatile var hardwareGateOpen: Boolean = false
    private set

  @Volatile var secondaryPathIdentified: Boolean = false
    private set

  @Volatile var isStable: Boolean = true
    private set

  @Volatile var divergenceResets: Int = 0
    private set

  private var baselineErrorEnergy = 0.0
  private var residualErrorEnergy = 0.0
  private var sampleCounter = 0L

  fun setHardwareGate(permitted: Boolean) {
    if (hardwareGateOpen != permitted) {
      hardwareGateOpen = permitted
      if (!permitted) resetControlWeights()
    }
  }

  fun resetAll() {
    resetControlWeights()
    sHat.fill(0f)
    if (sHat.size > 2) sHat[2] = 1.0f else sHat[0] = 1.0f
    secondaryPathIdentified = false
    divergenceResets = 0
  }

  fun resetControlWeights() {
    wControl.fill(0f)
    refDelayLine.fill(0f)
    secDelayLine.fill(0f)
    filteredXDelayLine.fill(0f)
    refHead = 0
    secHead = 0
    fxHead = 0
    isStable = true
    baselineErrorEnergy = 0.0
    residualErrorEnergy = 0.0
    sampleCounter = 0L
  }

  /**
   * Offline secondary-path identification S_hat(z) via probe excitation [probeOut] and
   * measured error microphone response [errorMicMeasured] while primary anti-noise is muted.
   */
  fun identifySecondaryPathOffline(
    probeOut: FloatArray,
    errorMicMeasured: FloatArray,
    iterations: Int = 2,
    muSec: Float = 0.12f,
  ) {
    val count = minOf(probeOut.size, errorMicMeasured.size)
    if (count < secondaryPathTaps) return

    sHat.fill(0f)
    val probeLine = FloatArray(secondaryPathTaps)
    var head = 0

    repeat(iterations.coerceIn(1, 6)) {
      for (n in 0 until count) {
        probeLine[head] = probeOut[n]
        var est = 0f
        var norm = 1e-4f
        var idx = head
        for (k in 0 until secondaryPathTaps) {
          val p = probeLine[idx]
          est += sHat[k] * p
          norm += p * p
          idx = if (idx == 0) secondaryPathTaps - 1 else idx - 1
        }
        val err = errorMicMeasured[n] - est
        val step = (muSec * err) / norm
        idx = head
        for (k in 0 until secondaryPathTaps) {
          sHat[k] = (sHat[k] + step * probeLine[idx]).coerceIn(-2.0f, 2.0f)
          idx = if (idx == 0) secondaryPathTaps - 1 else idx - 1
        }
        head = (head + 1) % secondaryPathTaps
      }
    }
    secondaryPathIdentified = true
  }

  /**
   * Executes one FxLMS sample returning the anti-noise actuator drive y(n).
   * Returns 0f whenever hardware gate is closed (missing Ref+Error microphones).
   */
  fun processSample(referenceX: Float, errorE: Float): Float {
    if (!hardwareGateOpen) return 0f

    // 1. Push reference x(n) into delay line and secondary-path filter
    refDelayLine[refHead] = referenceX
    secDelayLine[secHead] = referenceX

    var controlOutY = 0f
    var idx = refHead
    for (k in 0 until controlTaps) {
      controlOutY += wControl[k] * refDelayLine[idx]
      idx = if (idx == 0) controlTaps - 1 else idx - 1
    }

    // 2. Compute filtered reference x'(n) = sum_m sHat[m] * x(n - m)
    var filteredX = 0f
    var sIdx = secHead
    for (m in 0 until secondaryPathTaps) {
      filteredX += sHat[m] * secDelayLine[sIdx]
      sIdx = if (sIdx == 0) secondaryPathTaps - 1 else sIdx - 1
    }
    filteredXDelayLine[fxHead] = filteredX

    // Watchdog against instability / divergence
    if (!controlOutY.isFinite() || abs(controlOutY) > 1.25f || abs(errorE) > 2.0f) {
      resetControlWeights()
      isStable = false
      divergenceResets++
      return 0f
    }

    // 3. Normalized Filtered-x LMS weight update:
    // Note: in active cancellation where acoustic error is e(n) = d(n) + S(z)*y(n),
    // gradient descent subtracts mu * e(n) * x'(n) / ||x'(n)||^2.
    var fxNorm = eps
    var fIdx = fxHead
    for (k in 0 until controlTaps) {
      val xf = filteredXDelayLine[fIdx]
      fxNorm += xf * xf
      fIdx = if (fIdx == 0) controlTaps - 1 else fIdx - 1
    }

    val gain = (stepSizeMu * errorE) / fxNorm
    fIdx = fxHead
    var wEnergy = 0f
    for (k in 0 until controlTaps) {
      val nextW = (wControl[k] * leakage) - (gain * filteredXDelayLine[fIdx])
      wControl[k] = nextW.coerceIn(-2.0f, 2.0f)
      wEnergy += wControl[k] * wControl[k]
      fIdx = if (fIdx == 0) controlTaps - 1 else fIdx - 1
    }

    if (wEnergy > 24.0f) {
      for (k in 0 until controlTaps) wControl[k] *= 0.5f
      isStable = false
    } else {
      isStable = true
    }

    // Track residual vs baseline error attenuation
    sampleCounter++
    val eSq = (errorE * errorE).toDouble()
    if (sampleCounter <= 64) {
      baselineErrorEnergy = baselineErrorEnergy * 0.9 + eSq * 0.1
    }
    residualErrorEnergy = residualErrorEnergy * 0.99 + eSq * 0.01

    refHead = (refHead + 1) % controlTaps
    secHead = (secHead + 1) % secondaryPathTaps
    fxHead = (fxHead + 1) % controlTaps

    return controlOutY.coerceIn(-0.95f, 0.95f)
  }

  fun residualReductionDb(): Float {
    if (baselineErrorEnergy <= 1e-9 || residualErrorEnergy <= 1e-9) return 0f
    return (10.0 * log10(residualErrorEnergy / baselineErrorEnergy)).toFloat()
  }

  fun currentSecondaryPathWeights(): FloatArray = sHat.copyOf()

  fun buildStatus(): FxLmsStatus {
    val delta = residualReductionDb()
    return FxLmsStatus(
      hardwareGateOpen = hardwareGateOpen,
      secondaryPathIdentified = secondaryPathIdentified,
      secondaryPathTaps = secondaryPathTaps,
      controlFilterTaps = controlTaps,
      residualDeltaDb = delta,
      isStable = isStable,
      divergenceResets = divergenceResets,
      statusMessage =
        when {
          !hardwareGateOpen ->
            "Gated OFF: Current hardware lacks separate Reference Mic + Earcup Error Mic."
          !secondaryPathIdentified ->
            "Dual mics detected: run secondary-path S(z) identification before FxLMS loop."
          else ->
            "FxLMS active (S_hat identified, residual delta ${String.format("%.1f", delta)} dB)."
        },
    )
  }
}
