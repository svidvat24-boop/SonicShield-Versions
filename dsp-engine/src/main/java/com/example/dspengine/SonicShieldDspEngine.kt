package com.example.dspengine

import com.example.audioengine.AudioBufferProcessor
import com.example.audioengine.NativeDspSyncState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.math.tanh

enum class OperatingMode(val label: String, val shortLabel: String, val summary: String) {
  NOISE_ANALYZER(
    label = "Noise Analyzer",
    shortLabel = "Analyzer",
    summary = "Live FFT spectrum, tonal prominence & dBFS noise floor (silent output).",
  ),
  EXPERIMENTAL_ANC(
    label = "Experimental ANC",
    shortLabel = "Exp. ANC",
    summary = "Narrowband tonal canceller (50–450 Hz stationary tones) + gated FxLMS research.",
  ),
  ADAPTIVE_AUDIO(
    label = "Adaptive Audio",
    shortLabel = "Adaptive",
    summary = "Real-time ambient rumble cut & speech clarity filtering routed to headphones.",
  ),
  STANDARD(
    label = "Standard Mode",
    shortLabel = "Standard",
    summary = "Bypasses experimental DSP and preserves normal headphone audio behavior.",
  ),
  CALIBRATION(
    label = "Calibration Mode",
    shortLabel = "Calibrate",
    summary = "Measures acoustic floor, AAudio latency & chirp loopback timing locally.",
  ),
}

data class AdaptiveAudioConfig(
  val rumbleCutEnabled: Boolean = true,
  val speechClarityEnabled: Boolean = true,
  val ambientAwarenessMixEnabled: Boolean = true,
  val outputCeiling: Float = 0.25f,
)

data class DspRuntimeReport(
  val mode: OperatingMode = OperatingMode.NOISE_ANALYZER,
  val isCapturing: Boolean = false,
  val isAnalyzingSpectrum: Boolean = false,
  val isDspProcessingActive: Boolean = false,
  val isAudioOutputActive: Boolean = false,
  val experimentalAncGateOpen: Boolean = false,
  val acousticCancellationVerified: Boolean = false,
  val adaptiveFilterStable: Boolean = true,
  val calibrationNoiseFloorDbfs: Float = -96f,
  val narrowbandStatus: NarrowbandAncStatus = NarrowbandAncStatus(),
  val fxLmsStatus: FxLmsStatus = FxLmsStatus(),
  val gateNote: String = "Noise Analyzer active (output silent).",
)

fun interface AudioSampleSink {
  fun onAudioSamples(samples: FloatArray, count: Int, sampleRateHz: Int)
}

/**
 * Modular real-time DSP engine integrating:
 * 1) Real-time FFT noise spectrum sink,
 * 2) Adaptive Audio biquad chain,
 * 3) NarrowbandAncController (frequency-tracked stationary tone suppression),
 * 4) Gated FxLmsResearchEngine (disabled unless dual Ref + Error mics are physically connected).
 */
class SonicShieldDspEngine(
  private val sampleSink: AudioSampleSink,
) : AudioBufferProcessor {

  private val currentMode = AtomicReference(OperatingMode.NOISE_ANALYZER)
  private val adaptiveConfig = AtomicReference(AdaptiveAudioConfig())
  private val narrowbandAncPermitted = AtomicBoolean(false)
  private val dualMicFxLmsPermitted = AtomicBoolean(false)
  private val acousticCancellationVerifiedFlag = AtomicBoolean(false)

  private val dcBlocker = BiquadFilter()
  private val rumbleCutHpf = BiquadFilter()
  private val speechClarityEq = BiquadFilter()

  val narrowbandController = NarrowbandAncController()
  val fxLmsEngine = FxLmsResearchEngine()

  @Volatile private var configuredSampleRate = 0
  @Volatile private var gateNote = "Noise Analyzer active (output silent)."
  @Volatile private var lastOutputActive = false
  @Volatile private var lastProcessingActive = false
  @Volatile private var lastCalibrationRmsDbfs = -96f

  fun setOperatingMode(mode: OperatingMode) {
    val previous = currentMode.getAndSet(mode)
    if (previous != mode) {
      dcBlocker.reset()
      rumbleCutHpf.reset()
      speechClarityEq.reset()
      narrowbandController.reset()
      fxLmsEngine.resetControlWeights()
    }
  }

  fun setAdaptiveConfig(config: AdaptiveAudioConfig) {
    adaptiveConfig.set(config.copy(outputCeiling = config.outputCeiling.coerceIn(0.05f, 0.35f)))
  }

  fun setHardwarePermissions(
    narrowbandPermitted: Boolean,
    dualMicFxLmsPermitted: Boolean,
    reason: String,
  ) {
    this.narrowbandAncPermitted.set(narrowbandPermitted)
    this.dualMicFxLmsPermitted.set(dualMicFxLmsPermitted)
    fxLmsEngine.setHardwareGate(dualMicFxLmsPermitted)
    if (!narrowbandPermitted && currentMode.get() == OperatingMode.EXPERIMENTAL_ANC) {
      gateNote = reason
    }
  }

  fun setExperimentalAncHardwarePermitted(permitted: Boolean, reason: String) {
    setHardwarePermissions(
      narrowbandPermitted = permitted,
      dualMicFxLmsPermitted = false,
      reason = reason,
    )
  }

  fun setAcousticCancellationVerified(verified: Boolean) {
    acousticCancellationVerifiedFlag.set(verified)
  }

  fun buildNativeSyncState(): NativeDspSyncState {
    val mode = currentMode.get()
    val cfg = adaptiveConfig.get()
    val nbStatus = narrowbandController.status
    val nativeCode =
      when (mode) {
        OperatingMode.ADAPTIVE_AUDIO -> 2
        OperatingMode.EXPERIMENTAL_ANC ->
          if (narrowbandAncPermitted.get() && nbStatus.tonalLockActive) 3 else 0
        else -> 0
      }
    return NativeDspSyncState(
      nativeModeCode = nativeCode,
      rumbleCutEnabled = cfg.rumbleCutEnabled,
      speechClarityEnabled = cfg.speechClarityEnabled,
      ambientMixEnabled = cfg.ambientAwarenessMixEnabled,
      outputCeiling = cfg.outputCeiling,
      narrowbandTargetHz = nbStatus.detectedFundamentalHz,
      narrowbandEnabled =
        mode == OperatingMode.EXPERIMENTAL_ANC &&
          narrowbandAncPermitted.get() &&
          nbStatus.tonalLockActive,
    )
  }

  fun buildRuntimeReport(isEngineRunning: Boolean): DspRuntimeReport {
    val mode = currentMode.get()
    val nbStatus = narrowbandController.status
    val fxStatus = fxLmsEngine.buildStatus()
    val ancGateOpen =
      isEngineRunning &&
        mode == OperatingMode.EXPERIMENTAL_ANC &&
        narrowbandAncPermitted.get()

    val note =
      when {
        !isEngineRunning -> "Audio engine idle."
        mode == OperatingMode.NOISE_ANALYZER ->
          "Capturing & computing live FFT spectrum; headphone output intentionally muted."
        mode == OperatingMode.STANDARD ->
          "Standard bypass active: experimental processing disabled."
        mode == OperatingMode.CALIBRATION ->
          "Calibration sampling ambient acoustic floor & AAudio round-trip timing."
        mode == OperatingMode.ADAPTIVE_AUDIO ->
          "Adaptive biquad chain active (rumble cut / speech clarity) with safety ceiling."
        mode == OperatingMode.EXPERIMENTAL_ANC && !ancGateOpen ->
          "Experimental Narrowband ANC gated OFF: connect wired headphones (BT/speaker blocked)."
        nbStatus.broadbandNoiseGuardTripped ->
          "Narrowband ANC Standby: broadband noise detected — refusing anti-noise emission."
        nbStatus.tonalLockActive ->
          "Narrowband I/Q LMS locked at ${String.format("%.1f", nbStatus.detectedFundamentalHz)} Hz; acoustic cancellation NOT verified without earcup error mic."
        else ->
          "Scanning 50–450 Hz for stationary tonal noise; FxLMS remains gated OFF without dual mics."
      }
    gateNote = note

    return DspRuntimeReport(
      mode = mode,
      isCapturing = isEngineRunning,
      isAnalyzingSpectrum = isEngineRunning && mode != OperatingMode.STANDARD,
      isDspProcessingActive = isEngineRunning && lastProcessingActive,
      isAudioOutputActive = isEngineRunning && lastOutputActive,
      experimentalAncGateOpen = ancGateOpen,
      acousticCancellationVerified =
        ancGateOpen && dualMicFxLmsPermitted.get() && acousticCancellationVerifiedFlag.get(),
      adaptiveFilterStable = fxStatus.isStable,
      calibrationNoiseFloorDbfs = lastCalibrationRmsDbfs,
      narrowbandStatus = nbStatus,
      fxLmsStatus = fxStatus,
      gateNote = note,
    )
  }

  override fun processBuffer(
    input: FloatArray,
    output: FloatArray,
    frameCount: Int,
    sampleRateHz: Int,
  ) {
    ensureFiltersConfigured(sampleRateHz)

    val mode = currentMode.get()
    if (mode != OperatingMode.STANDARD) {
      sampleSink.onAudioSamples(input, frameCount, sampleRateHz)
    }

    when (mode) {
      OperatingMode.NOISE_ANALYZER,
      OperatingMode.STANDARD -> {
        output.fill(0f, 0, frameCount)
        lastProcessingActive = false
        lastOutputActive = false
      }

      OperatingMode.CALIBRATION -> {
        var sumSq = 0.0
        for (i in 0 until frameCount) {
          val s = input[i]
          sumSq += s * s
          output[i] = 0f
        }
        val rms = sqrt(sumSq / frameCount.coerceAtLeast(1)).toFloat()
        lastCalibrationRmsDbfs =
          if (rms > 1e-5f) (20f * log10(rms)).coerceAtLeast(-96f) else -96f
        lastProcessingActive = true
        lastOutputActive = false
      }

      OperatingMode.ADAPTIVE_AUDIO -> {
        val cfg = adaptiveConfig.get()
        if (!cfg.ambientAwarenessMixEnabled) {
          output.fill(0f, 0, frameCount)
          lastProcessingActive = true
          lastOutputActive = false
          return
        }
        val ceiling = cfg.outputCeiling
        for (i in 0 until frameCount) {
          var s = dcBlocker.processSample(input[i])
          if (cfg.rumbleCutEnabled) {
            s = rumbleCutHpf.processSample(s)
          }
          if (cfg.speechClarityEnabled) {
            s = speechClarityEq.processSample(s)
          }
          output[i] = (tanh((s * ceiling).toDouble()) * ceiling).toFloat().coerceIn(-ceiling, ceiling)
        }
        lastProcessingActive = true
        lastOutputActive = true
      }

      OperatingMode.EXPERIMENTAL_ANC -> {
        val permitted = narrowbandAncPermitted.get()
        val ceiling = adaptiveConfig.get().outputCeiling.coerceAtMost(0.20f)
        narrowbandController.processBuffer(
          input = input,
          output = output,
          frameCount = frameCount,
          sampleRateHz = sampleRateHz,
          ceiling = ceiling,
          emitAntiNoise = permitted,
        )
        lastProcessingActive = permitted
        lastOutputActive = permitted && narrowbandController.status.tonalLockActive
      }
    }
  }

  private fun ensureFiltersConfigured(sampleRateHz: Int) {
    if (configuredSampleRate == sampleRateHz) return
    configuredSampleRate = sampleRateHz
    dcBlocker.configureHighPass(sampleRateHz, cutoffHz = 24f, q = 0.707f)
    rumbleCutHpf.configureHighPass(sampleRateHz, cutoffHz = 120f, q = 0.707f)
    speechClarityEq.configurePeakingEq(sampleRateHz, centerHz = 2200f, q = 1.1f, gainDb = 4.5f)
  }
}
