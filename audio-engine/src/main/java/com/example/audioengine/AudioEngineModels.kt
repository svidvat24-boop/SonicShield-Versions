package com.example.audioengine

import com.example.devicemanager.ConnectionTransport

enum class AudioEngineState {
  IDLE,
  STARTING,
  RUNNING,
  PAUSED,
  STOPPING,
  ERROR,
}

enum class AudioEngineBackend(val label: String) {
  AAUDIO_NATIVE("Native C++ AAudio"),
  AUDIORECORD_TRACK_FALLBACK("Java AudioRecord/AudioTrack Fallback"),
}

enum class AudioSharingModeReport(val label: String) {
  EXCLUSIVE("EXCLUSIVE"),
  SHARED("SHARED"),
  UNKNOWN("UNKNOWN"),
}

enum class StreamStabilityStatus(val label: String) {
  STABLE("Stable (Zero XRuns)"),
  MINOR_JITTER("Minor Buffer Adjustments"),
  DEGRADED("Degraded (Frequent XRuns / Dropouts)"),
}

enum class OutputRoutingMode(val label: String) {
  ANALYSIS_ONLY_SILENT_OUTPUT("Capture + Silent Output (Safe Monitor)"),
  SAFE_MONITOR_PASSTHROUGH("Headphone Passthrough (Gain-Limited Test)"),
  PROCESSED_OUTPUT("DSP Processed Output"),
}

data class RoutedDeviceReport(
  val deviceId: Int,
  val deviceName: String,
  val deviceTypeName: String,
  val transport: ConnectionTransport,
  val isExternalHeadphone: Boolean,
)

data class LatencyMeasurement(
  val inputBufferLatencyMs: Float = 0f,
  val outputBufferLatencyMs: Float = 0f,
  val hardwareNominalRoundTripMs: Float = 0f,
  val measuredTimestampOffsetMs: Float? = null,
  val measuredLoopbackProbeMs: Float? = null,
  val probeConfidence: Float = 0f,
  val latencySourceNote: String = "Not measured yet",
)

data class LatencyDiagnosticsReport(
  val backend: AudioEngineBackend = AudioEngineBackend.AAUDIO_NATIVE,
  val sharingMode: AudioSharingModeReport = AudioSharingModeReport.UNKNOWN,
  val lowLatencyPerformanceMode: Boolean = false,
  val framesPerBurst: Int = 256,
  val activeBufferSizeFrames: Int = 512,
  val bufferCapacityFrames: Int = 512,
  val callbackAvgMicros: Long = 0L,
  val callbackMaxMicros: Long = 0L,
  val callbackLastMicros: Long = 0L,
  val inputXRuns: Long = 0L,
  val outputXRuns: Long = 0L,
  val analyzerRingOverruns: Long = 0L,
  val routeChangeCount: Int = 0,
  val streamStability: StreamStabilityStatus = StreamStabilityStatus.STABLE,
  val loopbackVsAcousticDisclaimer: String =
    "Electrical/audio loopback latency excludes acoustic earcup coupling, transducer phase lag, and room transfer paths — never equate loopback ms with true acoustic ANC delay.",
)

data class AudioEngineTelemetry(
  val state: AudioEngineState = AudioEngineState.IDLE,
  val outputMode: OutputRoutingMode = OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT,
  val sampleRateHz: Int = 48000,
  val framesPerBuffer: Int = 256,
  val routedInputDevice: RoutedDeviceReport? = null,
  val routedOutputDevice: RoutedDeviceReport? = null,
  val inputRmsDbfs: Float = -96f,
  val inputPeakDbfs: Float = -96f,
  val outputRmsDbfs: Float = -96f,
  val bufferOverruns: Long = 0L,
  val bufferUnderruns: Long = 0L,
  val framesCaptured: Long = 0L,
  val framesRendered: Long = 0L,
  val callbackAvgMicros: Long = 0L,
  val latency: LatencyMeasurement = LatencyMeasurement(),
  val diagnostics: LatencyDiagnosticsReport = LatencyDiagnosticsReport(),
  val speakerFeedbackGuardActive: Boolean = false,
  val statusMessage: String = "Engine idle. Ready to verify microphone and audio routing.",
  val errorMessage: String? = null,
)

/**
 * Real-time DSP hook executed on the audio/analyzer thread.
 * Implementations MUST NOT allocate objects or perform blocking I/O inside [processBuffer].
 */
fun interface AudioBufferProcessor {
  fun processBuffer(
    input: FloatArray,
    output: FloatArray,
    frameCount: Int,
    sampleRateHz: Int,
  )
}

/**
 * Optional metadata bridge so Kotlin-side DSP mode updates synchronize into the native C++ AAudio engine
 * without blocking or allocating on the real-time callback thread.
 */
data class NativeDspSyncState(
  val nativeModeCode: Int = 0,
  val rumbleCutEnabled: Boolean = true,
  val speechClarityEnabled: Boolean = true,
  val ambientMixEnabled: Boolean = true,
  val outputCeiling: Float = 0.22f,
  val narrowbandTargetHz: Float = 0f,
  val narrowbandEnabled: Boolean = false,
)
