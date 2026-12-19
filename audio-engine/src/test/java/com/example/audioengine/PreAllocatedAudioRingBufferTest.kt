package com.example.audioengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreAllocatedAudioRingBufferTest {

  @Test
  fun `write and read preserve sample order across wrap around`() {
    val ring = PreAllocatedAudioRingBuffer(256)
    val chunkA = FloatArray(180) { it.toFloat() }
    val outA = FloatArray(150)

    assertEquals(180, ring.write(chunkA, 180))
    assertEquals(150, ring.read(outA, 150))
    for (i in 0 until 150) {
      assertEquals(i.toFloat(), outA[i], 0.0001f)
    }

    val chunkB = FloatArray(200) { (it + 1000).toFloat() }
    assertEquals(200, ring.write(chunkB, 200))
    assertEquals(230, ring.availableToRead())

    val outB = FloatArray(230)
    assertEquals(230, ring.read(outB, 230))
    for (i in 0 until 30) {
      assertEquals((150 + i).toFloat(), outB[i], 0.0001f)
    }
    for (i in 0 until 200) {
      assertEquals((1000 + i).toFloat(), outB[30 + i], 0.0001f)
    }
    assertEquals(0L, ring.overruns)
    assertEquals(0L, ring.underruns)
  }

  @Test
  fun `overrun and underrun counters increment accurately`() {
    val ring = PreAllocatedAudioRingBuffer(256)
    val big = FloatArray(300) { 1f }
    val written = ring.write(big, 300)
    assertEquals(256, written)
    assertEquals(1L, ring.overruns)

    val out = FloatArray(300)
    val read = ring.read(out, 300)
    assertEquals(256, read)
    assertEquals(1L, ring.underruns)
    assertTrue(out.drop(256).all { it == 0f })
  }
}
