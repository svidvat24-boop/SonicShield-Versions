package com.example.audioengine

object NativeAAudioBridge {
  val libraryLoaded: Boolean =
    runCatching {
        System.loadLibrary("sonicshield_audio")
        true
      }
      .getOrDefault(false)

  fun isAAudioAvailable(): Boolean = libraryLoaded && runCatching { nativeIsSupported() }.getOrDefault(false)

  external fun nativeIsSupported(): Boolean

  external fun nativeStart(
    preferredSampleRateHz: Int,
    inputDeviceId: Int,
    outputDeviceId: Int,
    preferUnprocessed: Boolean,
    preferExclusive: Boolean,
  ): Long

  external fun nativeStop(handle: Long)

  external fun nativeSetPaused(handle: Long, paused: Boolean)

  external fun nativeConfigureDsp(
    handle: Long,
    mode: Int,
    feedbackGuardMute: Boolean,
    rumbleCut: Boolean,
    speechClarity: Boolean,
    ambientMix: Boolean,
    outputCeiling: Float,
    narrowbandTargetHz: Float,
    narrowbandEnabled: Boolean,
  )

  external fun nativeReadAnalyzerSamples(handle: Long, dest: FloatArray, maxCount: Int): Int

  external fun nativeStartLoopbackProbe(handle: Long, chirp: FloatArray, captureWindowLen: Int)

  external fun nativePollLoopbackCapture(handle: Long, dest: FloatArray): Int

  external fun nativeReadTelemetry(handle: Long, intOut: LongArray, floatOut: FloatArray)
}
