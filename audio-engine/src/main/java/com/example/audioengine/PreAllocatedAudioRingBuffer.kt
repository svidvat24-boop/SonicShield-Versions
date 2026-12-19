package com.example.audioengine

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free single-producer / single-consumer float ring buffer.
 * Allocates all storage upfront so real-time audio threads perform zero heap allocations.
 */
class PreAllocatedAudioRingBuffer(requestedCapacity: Int) {

  val capacity: Int = nextPowerOfTwo(requestedCapacity.coerceAtLeast(256))
  private val mask: Int = capacity - 1
  private val buffer = FloatArray(capacity)

  private val writeIndex = AtomicInteger(0)
  private val readIndex = AtomicInteger(0)

  private val _overruns = AtomicLong(0L)
  private val _underruns = AtomicLong(0L)

  val overruns: Long
    get() = _overruns.get()

  val underruns: Long
    get() = _underruns.get()

  fun availableToRead(): Int = writeIndex.get() - readIndex.get()

  fun availableToWrite(): Int = capacity - availableToRead()

  fun write(source: FloatArray, count: Int): Int {
    val safeCount = count.coerceIn(0, source.size)
    if (safeCount == 0) return 0

    val currentWrite = writeIndex.get()
    val currentRead = readIndex.get()
    val free = capacity - (currentWrite - currentRead)

    if (safeCount > free) {
      _overruns.incrementAndGet()
    }

    val toWrite = minOf(safeCount, free)
    for (i in 0 until toWrite) {
      buffer[(currentWrite + i) and mask] = source[i]
    }
    writeIndex.lazySet(currentWrite + toWrite)
    return toWrite
  }

  fun read(destination: FloatArray, count: Int): Int {
    val safeCount = count.coerceIn(0, destination.size)
    if (safeCount == 0) return 0

    val currentWrite = writeIndex.get()
    val currentRead = readIndex.get()
    val available = currentWrite - currentRead

    if (safeCount > available) {
      _underruns.incrementAndGet()
    }

    val toRead = minOf(safeCount, available)
    for (i in 0 until toRead) {
      destination[i] = buffer[(currentRead + i) and mask]
    }
    if (toRead < safeCount) {
      for (i in toRead until safeCount) {
        destination[i] = 0f
      }
    }
    readIndex.lazySet(currentRead + toRead)
    return toRead
  }

  fun clear() {
    readIndex.set(0)
    writeIndex.set(0)
    _overruns.set(0L)
    _underruns.set(0L)
    buffer.fill(0f)
  }

  private fun nextPowerOfTwo(value: Int): Int {
    var v = value - 1
    v = v or (v ushr 1)
    v = v or (v ushr 2)
    v = v or (v ushr 4)
    v = v or (v ushr 8)
    v = v or (v ushr 16)
    return v + 1
  }
}
