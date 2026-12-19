package com.example.noiseanalyzer

import com.example.dspengine.AudioSampleSink
import com.example.dspengine.Radix2Fft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Real-time logarithmic 64-band FFT spectrum & oscilloscope analyzer consuming live
 * AudioRecord buffers via [AudioSampleSink]. Pre-allocates FFT and staging buffers.
 */
class RealTimeNoiseAnalyzer(
  private val fftSize: Int = 1024,
  private val displayBandCount: Int = 64,
  private val waveformPoints: Int = 128,
) : AudioSampleSink {

  private val fft = Radix2Fft(fftSize)
  private val sampleRing = FloatArray(fftSize)
  private var ringCursor = 0

  private val orderedFrame = FloatArray(fftSize)
  private val scratchReal = FloatArray(fftSize)
  private val scratchImag = FloatArray(fftSize)
  private val rawMagDb = FloatArray(fftSize / 2)

  private val smoothedBands = FloatArray(displayBandCount) { -96f }
  private val peakHoldBands = FloatArray(displayBandCount) { -96f }
  private val waveformOut = FloatArray(waveformPoints)

  @Volatile var smoothingFactor: Float = 0.55f
  @Volatile var peakHoldEnabled: Boolean = true
  @Volatile var logScaleEnabled: Boolean = true
  @Volatile private var lastPublishTimeMs: Long = 0L

  private val _snapshot = MutableStateFlow(SpectrumSnapshot())
  val snapshot: StateFlow<SpectrumSnapshot> = _snapshot.asStateFlow()

  fun reset() {
    ringCursor = 0
    sampleRing.fill(0f)
    smoothedBands.fill(-96f)
    peakHoldBands.fill(-96f)
    waveformOut.fill(0f)
    _snapshot.value = SpectrumSnapshot()
  }

  override fun onAudioSamples(samples: FloatArray, count: Int, sampleRateHz: Int) {
    val safeCount = count.coerceIn(0, samples.size)
    for (i in 0 until safeCount) {
      sampleRing[ringCursor] = samples[i]
      ringCursor = (ringCursor + 1) % fftSize
    }

    val now = System.currentTimeMillis()
    if (now - lastPublishTimeMs < 40L) return // ~25 FPS UI telemetry budget
    lastPublishTimeMs = now

    analyzeFrame(sampleRateHz)
  }

  fun analyzeFrame(sampleRateHz: Int): SpectrumSnapshot {
    // Unroll circular ring into contiguous orderedFrame
    var sumSq = 0.0
    var peak = 0f
    for (i in 0 until fftSize) {
      val s = sampleRing[(ringCursor + i) % fftSize]
      orderedFrame[i] = s
      sumSq += s * s
      val absS = abs(s)
      if (absS > peak) peak = absS
    }

    val rms = sqrt(sumSq / fftSize.toDouble()).toFloat()
    val rmsDbfs = if (rms > 1e-5f) (20f * log10(rms)).coerceIn(-96f, 0f) else -96f
    val peakDbfs = if (peak > 1e-5f) (20f * log10(peak)).coerceIn(-96f, 0f) else -96f

    // Downsample waveform points from most recent frames
    val stride = fftSize / waveformPoints
    for (w in 0 until waveformPoints) {
      waveformOut[w] = orderedFrame[(w * stride).coerceIn(0, fftSize - 1)]
    }

    fft.computeMagnitudeDbfs(orderedFrame, scratchReal, scratchImag, rawMagDb)

    val nyquist = sampleRateHz / 2f
    val binHz = sampleRateHz.toFloat() / fftSize.toFloat()
    val halfBins = fftSize / 2

    var dominantBin = 1
    var dominantDb = -96f
    var weightedFreqSum = 0.0
    var linearMagSum = 0.0

    for (b in 1 until halfBins) {
      val db = rawMagDb[b]
      if (db > dominantDb) {
        dominantDb = db
        dominantBin = b
      }
      val lin = 10.0.pow((db / 20f).toDouble())
      weightedFreqSum += (b * binHz) * lin
      linearMagSum += lin
    }

    val dominantFreqHz = dominantBin * binHz
    val centroidHz =
      if (linearMagSum > 1e-9) (weightedFreqSum / linearMagSum).toFloat().coerceIn(0f, nyquist)
      else 0f

    val alpha = smoothingFactor.coerceIn(0.1f, 0.9f)
    val fMin = 20f
    val fMax = nyquist.coerceAtLeast(1000f)

    for (band in 0 until displayBandCount) {
      val t0 = band.toFloat() / displayBandCount.toFloat()
      val t1 = (band + 1).toFloat() / displayBandCount.toFloat()

      val lowFreq =
        if (logScaleEnabled) fMin * exp(ln((fMax / fMin).toDouble()) * t0).toFloat()
        else fMin + (fMax - fMin) * t0
      val highFreq =
        if (logScaleEnabled) fMin * exp(ln((fMax / fMin).toDouble()) * t1).toFloat()
        else fMin + (fMax - fMin) * t1

      val binStart = max(1, (lowFreq / binHz).roundToInt()).coerceAtMost(halfBins - 1)
      val binEnd = max(binStart, (highFreq / binHz).roundToInt()).coerceAtMost(halfBins - 1)

      var maxInBand = -96f
      for (bin in binStart..binEnd) {
        if (rawMagDb[bin] > maxInBand) maxInBand = rawMagDb[bin]
      }

      val prev = smoothedBands[band]
      val smoothed = prev * alpha + maxInBand * (1f - alpha)
      smoothedBands[band] = smoothed

      if (peakHoldEnabled) {
        peakHoldBands[band] = max(smoothed, (peakHoldBands[band] - 0.65f).coerceAtLeast(-96f))
      } else {
        peakHoldBands[band] = smoothed
      }
    }

    val bands =
      BandEnergySummary(
        subBassDb = averageBandDb(rawMagDb, binHz, 20f, 60f),
        bassDb = averageBandDb(rawMagDb, binHz, 60f, 250f),
        lowMidDb = averageBandDb(rawMagDb, binHz, 250f, 1000f),
        presenceDb = averageBandDb(rawMagDb, binHz, 1000f, 4000f),
        brillianceDb = averageBandDb(rawMagDb, binHz, 4000f, 16000f),
      )

    val envClass = classifyEnvironment(rmsDbfs, bands)

    val next =
      SpectrumSnapshot(
        fftBinsDb = smoothedBands.copyOf(),
        peakHoldDb = peakHoldBands.copyOf(),
        waveformSamples = waveformOut.copyOf(),
        dominantFrequencyHz = dominantFreqHz,
        dominantMagnitudeDbfs = dominantDb,
        spectralCentroidHz = centroidHz,
        overallRmsDbfs = rmsDbfs,
        peakDbfs = peakDbfs,
        noiseClass = envClass,
        bandEnergies = bands,
        sampleRateHz = sampleRateHz,
        isActive = true,
      )
    _snapshot.value = next
    return next
  }

  private fun averageBandDb(
    rawDb: FloatArray,
    binHz: Float,
    fLow: Float,
    fHigh: Float,
  ): Float {
    val start = max(1, (fLow / binHz).roundToInt()).coerceAtMost(rawDb.size - 1)
    val end = max(start, (fHigh / binHz).roundToInt()).coerceAtMost(rawDb.size - 1)
    var sum = 0f
    for (i in start..end) sum += rawDb[i]
    return sum / (end - start + 1).toFloat()
  }

  private fun classifyEnvironment(
    rmsDbfs: Float,
    bands: BandEnergySummary,
  ): NoiseEnvironmentClass {
    if (rmsDbfs < -58f) return NoiseEnvironmentClass.QUIET_STUDIO
    val maxLow = max(bands.subBassDb, bands.bassDb)
    return when {
      maxLow > bands.presenceDb + 5f && maxLow > bands.brillianceDb + 6f ->
        NoiseEnvironmentClass.LOW_FREQ_RUMBLE
      bands.presenceDb > maxLow + 3f && bands.presenceDb > bands.brillianceDb + 4f ->
        NoiseEnvironmentClass.SPEECH_PRESENCE
      bands.brillianceDb > bands.lowMidDb + 4f ->
        NoiseEnvironmentClass.HIGH_FREQ_HISS
      else -> NoiseEnvironmentClass.BROADBAND_AMBIENT
    }
  }
}
