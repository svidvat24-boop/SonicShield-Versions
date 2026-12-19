package com.example.soundengine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure Kotlin real-time procedural sound synthesizer for SonicShield sound masking and
 * ambient atmospheres. Zero heap allocations inside [mixIntoBuffer] so GC stays completely silent.
 */
class ProceduralSoundSynthesizer(private val sampleRateHz: Int = 44100) {

  private class VoiceState(seed: Int) {
    var rng: Int = if (seed == 0) 0x5A17C391 else seed
    // Paul Kellet 7-stage pink noise filter accumulators
    var b0 = 0f
    var b1 = 0f
    var b2 = 0f
    var b3 = 0f
    var b4 = 0f
    var b5 = 0f
    var b6 = 0f
    // Brown noise integrator + DC blocker
    var brown = 0f
    var prevIn = 0f
    var dcOut = 0f
    // Auxiliary low-pass / band-pass states
    var lp1 = 0f
    var lp2 = 0f
    var lp3 = 0f
    // Droplet / cricket / modulation phases
    var phaseA = 0.0
    var phaseB = 0.0
    var impulseEnv = 0f
    var impulseFreqPhase = 0.0
    var impulseFreqRad = 0.12

    fun nextWhite(): Float {
      var x = rng
      x = x xor (x shl 13)
      x = x xor (x ushr 17)
      x = x xor (x shl 5)
      rng = x
      // Signed float in [-1, 1]
      return (x.toFloat() / Int.MAX_VALUE.toFloat())
    }

    fun nextPink(white: Float): Float {
      b0 = 0.99886f * b0 + white * 0.0555179f
      b1 = 0.99332f * b1 + white * 0.0750759f
      b2 = 0.96900f * b2 + white * 0.1538520f
      b3 = 0.86650f * b3 + white * 0.3104856f
      b4 = 0.55000f * b4 + white * 0.5329522f
      b5 = -0.7616f * b5 - white * 0.0168980f
      val pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362f
      b6 = white * 0.115926f
      return pink * 0.11f
    }

    fun nextBrown(white: Float): Float {
      brown = (brown + 0.024f * white) / 1.024f
      val scaled = brown * 2.4f
      // Gentle 18 Hz DC blocker so sub-bass stays centered
      val hp = scaled - prevIn + 0.997f * dcOut
      prevIn = scaled
      dcOut = hp
      return hp
    }
  }

  private val voices: Map<String, VoiceState> =
    SoundCatalog.tracks.mapIndexed { index, track ->
      track.id to VoiceState(0x1F2E3D4C xor ((index + 1) * 0x45D9F3B))
    }.toMap()

  private var smoothMasterGain = 0f

  fun mixIntoBuffer(
    outputPcm16: ShortArray,
    frameCount: Int,
    activeLayers: List<MixerLayerState>,
    masterGain: Float,
  ) {
    val count = frameCount.coerceAtMost(outputPcm16.size)
    if (count <= 0) return

    val anySolo = activeLayers.any { it.solo && !it.muted }
    val effectiveLayers =
      activeLayers.filter { layer ->
        !layer.muted && (!anySolo || layer.solo) && layer.volume > 0.001f
      }

    val targetMaster = if (effectiveLayers.isEmpty()) 0f else masterGain.coerceIn(0f, 1f)
    val twoPiOverSr = (2.0 * PI) / sampleRateHz.toDouble()

    for (i in 0 until count) {
      smoothMasterGain += (targetMaster - smoothMasterGain) * 0.0025f
      if (smoothMasterGain < 0.0001f && targetMaster == 0f) {
        outputPcm16[i] = 0
        continue
      }

      var sampleSum = 0f
      for (lIdx in effectiveLayers.indices) {
        val layer = effectiveLayers[lIdx]
        val track = SoundCatalog.findTrack(layer.soundId) ?: continue
        val voice = voices[layer.soundId] ?: continue
        val sample = renderVoiceSample(track.synthesisType, voice, twoPiOverSr)
        sampleSum += sample * layer.volume
      }

      // Soft limiting keeps rich multi-layer mixes musical and non-fatiguing
      val limited = tanh((sampleSum * smoothMasterGain * 0.78f).toDouble()).toFloat()
      outputPcm16[i] = (limited * 32767f).toInt().coerceIn(-32767, 32767).toShort()
    }
  }

  private fun renderVoiceSample(
    type: SynthesisType,
    v: VoiceState,
    twoPiOverSr: Double,
  ): Float {
    val white = v.nextWhite()
    return when (type) {
      SynthesisType.WHITE_NOISE -> {
        v.lp1 += (white - v.lp1) * 0.72f // Gentle ultrasonic rolloff for comfort
        v.lp1 * 0.34f
      }

      SynthesisType.PINK_NOISE -> v.nextPink(white) * 0.85f

      SynthesisType.BROWN_NOISE -> v.nextBrown(white) * 0.88f

      SynthesisType.SOFT_RAIN -> {
        val pink = v.nextPink(white)
        v.lp1 += (pink - v.lp1) * 0.24f
        v.lp2 += (white - v.lp2) * 0.65f
        val hiss = (v.lp2 - v.lp1) * 0.16f + v.lp1 * 0.45f
        // Sparse soft droplets
        if (v.impulseEnv < 0.003f && abs(white) > 0.9965f) {
          v.impulseEnv = 0.26f
          v.impulseFreqRad = twoPiOverSr * (900.0 + abs(white) * 1400.0)
        }
        v.impulseFreqPhase += v.impulseFreqRad
        if (v.impulseFreqPhase > 2.0 * PI) v.impulseFreqPhase -= 2.0 * PI
        val drop = sin(v.impulseFreqPhase).toFloat() * v.impulseEnv
        v.impulseEnv *= 0.9945f
        hiss + drop
      }

      SynthesisType.HEAVY_RAIN -> {
        val pink = v.nextPink(white)
        val brown = v.nextBrown(white)
        v.lp1 += (pink - v.lp1) * 0.36f
        if (v.impulseEnv < 0.01f && abs(white) > 0.986f) {
          v.impulseEnv = 0.22f
          v.impulseFreqRad = twoPiOverSr * (650.0 + abs(white) * 1800.0)
        }
        v.impulseFreqPhase += v.impulseFreqRad
        if (v.impulseFreqPhase > 2.0 * PI) v.impulseFreqPhase -= 2.0 * PI
        val drop = sin(v.impulseFreqPhase).toFloat() * v.impulseEnv
        v.impulseEnv *= 0.996f
        v.lp1 * 0.64f + brown * 0.34f + drop * 0.7f
      }

      SynthesisType.OCEAN_SURF -> {
        v.phaseA = (v.phaseA + twoPiOverSr * 0.095) % (2.0 * PI)
        v.phaseB = (v.phaseB + twoPiOverSr * 0.037) % (2.0 * PI)
        val swell = 0.42f + 0.58f * ((0.5 + 0.5 * sin(v.phaseA)) * (0.65 + 0.35 * sin(v.phaseB))).toFloat()
        val pink = v.nextPink(white)
        val brown = v.nextBrown(white)
        val cutoff = 0.06f + swell * 0.38f
        v.lp1 += (pink - v.lp1) * cutoff
        (v.lp1 * swell * 0.95f) + (brown * 0.42f)
      }

      SynthesisType.ALPINE_WIND -> {
        v.phaseA = (v.phaseA + twoPiOverSr * 0.14) % (2.0 * PI)
        v.phaseB = (v.phaseB + twoPiOverSr * 0.053) % (2.0 * PI)
        val pink = v.nextPink(white)
        val mod = (0.5f + 0.5f * sin(v.phaseA).toFloat()) * (0.7f + 0.3f * sin(v.phaseB).toFloat())
        val alpha = 0.05f + mod * 0.22f
        v.lp1 += (pink - v.lp1) * alpha
        v.lp2 += (v.lp1 - v.lp2) * (alpha * 0.65f)
        val formant = (v.lp1 - v.lp2) * 1.45f
        (v.lp2 * 0.55f + formant * (0.35f + 0.65f * mod)) * 0.9f
      }

      SynthesisType.MOUNTAIN_STREAM -> {
        v.phaseA = (v.phaseA + twoPiOverSr * 1.7) % (2.0 * PI)
        val pink = v.nextPink(white)
        v.lp1 += (pink - v.lp1) * 0.42f
        v.lp2 += (v.lp1 - v.lp2) * 0.11f
        val bubble = (v.lp1 - v.lp2) * (0.65f + 0.35f * sin(v.phaseA).toFloat())
        v.lp2 * 0.48f + bubble * 0.72f
      }

      SynthesisType.CABIN_DRONE -> {
        v.phaseA = (v.phaseA + twoPiOverSr * 92.0) % (2.0 * PI)
        v.phaseB = (v.phaseB + twoPiOverSr * 184.0) % (2.0 * PI)
        val tone = sin(v.phaseA).toFloat() * 0.14f + sin(v.phaseB).toFloat() * 0.06f
        val brown = v.nextBrown(white)
        v.lp1 += (brown - v.lp1) * 0.16f
        v.lp1 * 0.85f + tone
      }

      SynthesisType.FAN_AIRFLOW -> {
        v.phaseA = (v.phaseA + twoPiOverSr * 18.5) % (2.0 * PI)
        val pink = v.nextPink(white)
        v.lp1 += (pink - v.lp1) * 0.20f
        v.lp2 += (v.lp1 - v.lp2) * 0.04f
        val body = (v.lp1 - v.lp2 * 0.5f) * (0.86f + 0.14f * sin(v.phaseA).toFloat())
        body * 0.78f
      }

      SynthesisType.WARM_ANALOG_HUM -> {
        v.phaseA = (v.phaseA + twoPiOverSr * 110.0) % (2.0 * PI)
        v.phaseB = (v.phaseB + twoPiOverSr * 165.0) % (2.0 * PI)
        val pink = v.nextPink(white)
        v.lp1 += (pink - v.lp1) * 0.14f
        val harmonic = sin(v.phaseA).toFloat() * 0.15f + sin(v.phaseB).toFloat() * 0.07f
        v.lp1 * 0.52f + harmonic
      }

      SynthesisType.NIGHT_CRICKETS -> {
        val pink = v.nextPink(white)
        v.lp1 += (pink - v.lp1) * 0.12f // Gentle night breeze
        v.phaseA = (v.phaseA + twoPiOverSr * 1.45) % (2.0 * PI)
        val pulseGate = if (sin(v.phaseA) > 0.72) 1f else 0f
        v.phaseB = (v.phaseB + twoPiOverSr * 4250.0) % (2.0 * PI)
        val am = 0.5f + 0.5f * sin(v.phaseA * 18.0).toFloat()
        v.impulseEnv += (pulseGate * am - v.impulseEnv) * 0.015f
        val chirp = sin(v.phaseB).toFloat() * v.impulseEnv * 0.09f
        v.lp1 * 0.45f + chirp
      }

      SynthesisType.FOCUS_40HZ -> {
        val pink = v.nextPink(white)
        v.phaseA = (v.phaseA + twoPiOverSr * 40.0) % (2.0 * PI)
        v.phaseB = (v.phaseB + twoPiOverSr * 160.0) % (2.0 * PI)
        val mod40 = 0.80f + 0.20f * sin(v.phaseA).toFloat()
        val warmCarrier = sin(v.phaseB).toFloat() * 0.05f * mod40
        pink * 0.76f * mod40 + warmCarrier
      }
    }
  }
}
