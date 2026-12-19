package com.example.soundengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProceduralSoundSynthesizerTest {

  @Test
  fun allCatalogTracksProduceBoundedNonZeroAudio() {
    val synth = ProceduralSoundSynthesizer(sampleRateHz = 44100)
    val buf = ShortArray(2048)

    SoundCatalog.tracks.forEach { track ->
      // Warm up smoothing ramp across 3 blocks
      repeat(3) {
        synth.mixIntoBuffer(
          outputPcm16 = buf,
          frameCount = buf.size,
          activeLayers = listOf(MixerLayerState(soundId = track.id, volume = 0.8f)),
          masterGain = 0.9f,
        )
      }
      val peak = buf.maxOf { abs(it.toInt()) }
      assertTrue("Track ${track.id} produced silence", peak > 120)
      assertTrue("Track ${track.id} exceeded PCM16 bounds: $peak", peak <= 32767)
    }
  }

  @Test
  fun soloAndMuteFlagsFilterActiveLayersCorrectly() {
    val synth = ProceduralSoundSynthesizer(sampleRateHz = 44100)
    val buf = ShortArray(1024)

    repeat(4) {
      synth.mixIntoBuffer(
        outputPcm16 = buf,
        frameCount = buf.size,
        activeLayers = listOf(MixerLayerState(soundId = "white_noise", volume = 0.8f, muted = true)),
        masterGain = 0.8f,
      )
    }
    assertEquals(0, buf.maxOf { abs(it.toInt()) })
  }
}
