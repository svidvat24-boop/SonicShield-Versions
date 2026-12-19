package com.example.dspengine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

data class NarrowbandAncStatus(
  val tonalLockActive: Boolean = false,
  val detectedFundamentalHz: Float = 0f,
  val detectedHarmonicHz: Float = 0f,
  val tonalityProminenceDb: Float = 0f,
  val trackingStabilityPercent: Int = 0,
  val broadbandNoiseGuardTripped: Boolean = false,
  val calibratedPhaseOffsetDeg: Float = 0f,
  val statusSummary: String = "Standby: awaiting stationary tonal input (50–450 Hz).",
)

/**
 * Objective 4: Experimental Narrowband ANC Controller.
 *
 * Detects stationary low-frequency tonal peaks (e.g., HVAC hum, fan blade pass, 60/120 Hz
 * transformer buzz) via zero-allocation Radix-2 FFT + local floor prominence gating, then drives
 * a quadrature I/Q LMS sinusoidal canceller locked to [detectedFundamentalHz] + 2nd harmonic.
 *
 * Explicitly refuses to generate anti-noise on non-tonal broadband noise so unpredictable
 * transients or wideband hiss are never amplified out-of-phase.
 */
class NarrowbandAncController(
  private val fftSize: Int = 1024,
  private val minProminenceDb: Float = 8.0f,
  private val maxFrequencyDriftHz: Float = 14.0f,
) {
  private val fft = Radix2Fft(fftSize)
  private val sampleRing = FloatArray(fftSize)
  private val orderedFrame = FloatArray(fftSize)
  private val scratchReal = FloatArray(fftSize)
  private val scratchImag = FloatArray(fftSize)
  private val magDb = FloatArray(fftSize / 2)

  private var ringCursor = 0
  private var samplesSinceAnalysis = 0

  // Quadrature I/Q LMS weights for f0 and 2*f0
  private var wCos1 = 0f
  private var wSin1 = 0f
  private var phase1 = 0.0

  private var wCos2 = 0f
  private var wSin2 = 0f
  private var phase2 = 0.0

  @Volatile var calibratedPhaseOffsetRad: Float = 0f
  @Volatile var calibratedAmplitudeScale: Float = 1f

  @Volatile var status: NarrowbandAncStatus = NarrowbandAncStatus()
    private set

  private var lastCandidateHz = 0f
  private var consecutiveStableFrames = 0

  fun reset() {
    ringCursor = 0
    samplesSinceAnalysis = 0
    sampleRing.fill(0f)
    wCos1 = 0f
    wSin1 = 0f
    phase1 = 0.0
    wCos2 = 0f
    wSin2 = 0f
    phase2 = 0.0
    lastCandidateHz = 0f
    consecutiveStableFrames = 0
    status = NarrowbandAncStatus()
  }

  /**
   * Feeds a block of microphone samples through the narrowband FFT peak tracker & I/Q LMS
   * canceller. Zero heap allocations per audio frame (only creates a lightweight status value
   * once per 1024-sample analysis hop outside per-sample inner loop).
   */
  fun processBuffer(
    input: FloatArray,
    output: FloatArray,
    frameCount: Int,
    sampleRateHz: Int,
    ceiling: Float,
    emitAntiNoise: Boolean,
  ) {
    val safeCeiling = ceiling.coerceIn(0f, 0.25f)
    val sr = sampleRateHz.coerceAtLeast(8000)

    for (i in 0 until frameCount) {
      val s = input[i]
      sampleRing[ringCursor] = s
      ringCursor = (ringCursor + 1) % fftSize
      samplesSinceAnalysis++

      if (samplesSinceAnalysis >= 512) {
        samplesSinceAnalysis = 0
        analyzeTonalStationarity(sr)
      }

      val snap = status
      if (!emitAntiNoise || !snap.tonalLockActive || snap.detectedFundamentalHz < 45f) {
        output[i] = 0f
        // Slowly decay weights when idle
        wCos1 *= 0.995f
        wSin1 *= 0.995f
        wCos2 *= 0.995f
        wSin2 *= 0.995f
      } else {
        val f0 = snap.detectedFundamentalHz.toDouble()
        val f2 = snap.detectedHarmonicHz.toDouble()

        val dPhase1 = (2.0 * PI * f0) / sr
        val c1 = cos(phase1).toFloat()
        val s1 = sin(phase1).toFloat()
        phase1 += dPhase1
        if (phase1 >= 2.0 * PI) phase1 -= 2.0 * PI

        val est1 = wCos1 * c1 + wSin1 * s1
        val err1 = s - est1
        val mu1 = 0.008f
        val leak = 0.9997f
        wCos1 = (wCos1 * leak + mu1 * err1 * c1).coerceIn(-0.45f, 0.45f)
        wSin1 = (wSin1 * leak + mu1 * err1 * s1).coerceIn(-0.45f, 0.45f)

        var est2 = 0f
        if (f2 in 90.0..950.0) {
          val dPhase2 = (2.0 * PI * f2) / sr
          val c2 = cos(phase2).toFloat()
          val s2 = sin(phase2).toFloat()
          phase2 += dPhase2
          if (phase2 >= 2.0 * PI) phase2 -= 2.0 * PI
          est2 = wCos2 * c2 + wSin2 * s2
          val err2 = err1 - est2
          wCos2 = (wCos2 * leak + 0.004f * err2 * c2).coerceIn(-0.25f, 0.25f)
          wSin2 = (wSin2 * leak + 0.004f * err2 * s2).coerceIn(-0.25f, 0.25f)
        }

        // Apply calibrated phase offset synthesis for anti-noise output
        val pOff = calibratedPhaseOffsetRad.toDouble()
        val synth1 = wCos1 * cos(phase1 + pOff).toFloat() + wSin1 * sin(phase1 + pOff).toFloat()
        val anti = -(synth1 + 0.6f * est2) * calibratedAmplitudeScale
        output[i] = (tanh((anti * safeCeiling).toDouble()) * safeCeiling).toFloat().coerceIn(-safeCeiling, safeCeiling)
      }
    }
  }

  private fun analyzeTonalStationarity(sampleRateHz: Int) {
    for (i in 0 until fftSize) {
      orderedFrame[i] = sampleRing[(ringCursor + i) % fftSize]
    }
    fft.computeMagnitudeDbfs(orderedFrame, scratchReal, scratchImag, magDb)

    val binHz = sampleRateHz.toFloat() / fftSize.toFloat()
    val minBin = (45f / binHz).toInt().coerceIn(2, magDb.size - 10)
    val maxBin = (460f / binHz).toInt().coerceIn(minBin + 2, magDb.size - 6)

    var peakBin = minBin
    var peakDb = -96f
    for (b in minBin..maxBin) {
      if (magDb[b] > peakDb) {
        peakDb = magDb[b]
        peakBin = b
      }
    }

    // Compute local noise floor excluding immediate peak +/- 2 bins
    var neighborSum = 0f
    var neighborCount = 0
    val winLow = (peakBin - 8).coerceAtLeast(1)
    val winHigh = (peakBin + 8).coerceAtMost(magDb.size - 1)
    for (b in winLow..winHigh) {
      if (abs(b - peakBin) > 2) {
        neighborSum += magDb[b]
        neighborCount++
      }
    }
    val localFloorDb = if (neighborCount > 0) neighborSum / neighborCount else -96f
    val prominenceDb = (peakDb - localFloorDb).coerceAtLeast(0f)

    // Parabolic bin interpolation for sharper sub-bin tonal tracking
    val left = magDb[(peakBin - 1).coerceAtLeast(0)]
    val center = magDb[peakBin]
    val right = magDb[(peakBin + 1).coerceAtMost(magDb.size - 1)]
    val denom = (left - 2f * center + right)
    val offset = if (abs(denom) > 1e-4f) (0.5f * (left - right) / denom).coerceIn(-0.5f, 0.5f) else 0f
    val refinedHz = (peakBin + offset) * binHz

    // Reject ultra-quiet signal or non-tonal broadband noise
    if (peakDb < -62f || prominenceDb < minProminenceDb) {
      consecutiveStableFrames = 0
      lastCandidateHz = 0f
      status =
        NarrowbandAncStatus(
          tonalLockActive = false,
          detectedFundamentalHz = refinedHz,
          detectedHarmonicHz = refinedHz * 2f,
          tonalityProminenceDb = prominenceDb,
          trackingStabilityPercent = 0,
          broadbandNoiseGuardTripped = peakDb >= -58f && prominenceDb < minProminenceDb,
          calibratedPhaseOffsetDeg = Math.toDegrees(calibratedPhaseOffsetRad.toDouble()).toFloat(),
          statusSummary =
            if (peakDb < -62f) {
              "Quiet signal (${peakDb.toInt()} dBFS): awaiting audible tone."
            } else {
              "Broadband guard active (prominence ${String.format("%.1f", prominenceDb)} dB < ${minProminenceDb.toInt()} dB): refusing non-tonal noise."
            },
        )
      return
    }

    if (lastCandidateHz > 0f && abs(refinedHz - lastCandidateHz) <= maxFrequencyDriftHz) {
      consecutiveStableFrames = (consecutiveStableFrames + 1).coerceAtMost(12)
    } else {
      consecutiveStableFrames = 1
    }
    lastCandidateHz = refinedHz

    val stabilityPct = ((consecutiveStableFrames / 6f) * 100f).toInt().coerceIn(0, 100)
    val locked = consecutiveStableFrames >= 3

    // Measure 2nd harmonic bin prominence
    val harmBin = ((refinedHz * 2f) / binHz).toInt().coerceIn(1, magDb.size - 2)
    val harmDb = magDb[harmBin]
    val harmActive = harmDb > localFloorDb + 5f

    status =
      NarrowbandAncStatus(
        tonalLockActive = locked,
        detectedFundamentalHz = refinedHz,
        detectedHarmonicHz = if (harmActive) refinedHz * 2f else 0f,
        tonalityProminenceDb = prominenceDb,
        trackingStabilityPercent = stabilityPct,
        broadbandNoiseGuardTripped = false,
        calibratedPhaseOffsetDeg = Math.toDegrees(calibratedPhaseOffsetRad.toDouble()).toFloat(),
        statusSummary =
          if (locked) {
            "Tonal lock at ${String.format("%.1f", refinedHz)} Hz (+${String.format("%.1f", prominenceDb)} dB above floor)."
          } else {
            "Tracking candidate tone at ${String.format("%.1f", refinedHz)} Hz ($stabilityPct% stable)..."
          },
      )
  }
}
