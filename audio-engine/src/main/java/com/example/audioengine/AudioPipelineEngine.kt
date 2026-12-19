package com.example.audioengine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import com.example.devicemanager.AndroidAudioDeviceManager
import com.example.devicemanager.AudioDeviceClassifier
import com.example.devicemanager.ConnectionTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

class AudioPipelineEngine(
  private val context: Context,
  private val deviceManager: AndroidAudioDeviceManager,
) {
  private val appContext = context.applicationContext
  private val audioManager =
    appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  private val _telemetry = MutableStateFlow(AudioEngineTelemetry())
  val telemetry: StateFlow<AudioEngineTelemetry> = _telemetry.asStateFlow()

  private val running = AtomicBoolean(false)
  private val paused = AtomicBoolean(false)
  private val loopbackProbeRequested = AtomicBoolean(false)
  private val requestedOutputMode =
    AtomicReference(OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT)
  private val activeProcessor = AtomicReference<AudioBufferProcessor?>(null)
  private val nativeDspSyncState = AtomicReference(NativeDspSyncState())

  private var workerThread: Thread? = null
  private var nativeObserverThread: Thread? = null
  private var audioFocusRequest: AudioFocusRequest? = null

  private val nativeHandle = AtomicLong(0L)
  private val routeChangeCounter = AtomicInteger(0)
  @Volatile private var lastObservedRouteKey: String = ""

  @Volatile private var monitorGain = 0.22f
  @Volatile private var lastLoopbackLatencyMs: Float? = null
  @Volatile private var lastLoopbackConfidence: Float = 0f

  private val focusListener =
    AudioManager.OnAudioFocusChangeListener { focusChange ->
      when (focusChange) {
        AudioManager.AUDIOFOCUS_LOSS -> stop()
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
          if (running.get()) pause()
        }
        AudioManager.AUDIOFOCUS_GAIN -> {
          if (running.get() && paused.get()) resume()
        }
      }
    }

  fun setProcessor(processor: AudioBufferProcessor?) {
    activeProcessor.set(processor)
  }

  fun syncNativeDspState(state: NativeDspSyncState) {
    nativeDspSyncState.set(state)
    val h = nativeHandle.get()
    if (h != 0L) {
      pushNativeDspConfig(h, state)
    }
  }

  fun setOutputMode(mode: OutputRoutingMode) {
    requestedOutputMode.set(mode)
    _telemetry.value = _telemetry.value.copy(outputMode = mode)
    val h = nativeHandle.get()
    if (h != 0L) {
      pushNativeDspConfig(h, nativeDspSyncState.get())
    }
  }

  fun setMonitorGain(gain: Float) {
    monitorGain = gain.coerceIn(0f, 0.35f)
  }

  fun triggerLatencyLoopbackProbe() {
    if (!running.get() || paused.get()) return
    loopbackProbeRequested.set(true)
  }

  fun hasRecordPermission(): Boolean =
    ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  fun start(
    outputMode: OutputRoutingMode = requestedOutputMode.get(),
    preferredSampleRateHz: Int? = null,
    preferredFramesPerBuffer: Int? = null,
  ): Boolean {
    if (!hasRecordPermission()) {
      _telemetry.value =
        _telemetry.value.copy(
          state = AudioEngineState.ERROR,
          errorMessage = "Microphone permission (RECORD_AUDIO) is required before starting the audio engine.",
          statusMessage = "Blocked: Microphone permission missing.",
        )
      return false
    }

    if (running.get()) {
      if (paused.get()) resume()
      setOutputMode(outputMode)
      return true
    }

    deviceManager.refresh()
    val snapshot = deviceManager.snapshot.value
    val sampleRate =
      (preferredSampleRateHz ?: snapshot.hardwareOptimalSampleRateHz)
        .takeIf { it in 8000..192000 } ?: 48000
    val framesPerBuffer =
      (preferredFramesPerBuffer ?: snapshot.hardwareOptimalFramesPerBuffer)
        .coerceIn(64, 4096)

    requestedOutputMode.set(outputMode)
    paused.set(false)
    running.set(true)
    lastObservedRouteKey = "${snapshot.primaryOutput?.id ?: -1}_${snapshot.primaryInput?.id ?: -1}"

    _telemetry.value =
      AudioEngineTelemetry(
        state = AudioEngineState.STARTING,
        outputMode = outputMode,
        sampleRateHz = sampleRate,
        framesPerBuffer = framesPerBuffer,
        statusMessage = "Initializing low-latency full-duplex audio pipeline...",
      )

    requestAudioFocus()

    // Objective 2: Prefer Native C++ AAudio on API 26+ when shared library loads cleanly
    val aaudioReady =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && NativeAAudioBridge.isAAudioAvailable()
    if (aaudioReady) {
      val preferredInId = snapshot.primaryInput?.id ?: 0
      val preferredOutId = snapshot.primaryOutput?.takeIf { it.isExternalHeadphone }?.id ?: 0
      val preferExclusive =
        snapshot.primaryOutput?.transport != ConnectionTransport.WIRELESS_BLUETOOTH_A2DP &&
          snapshot.primaryOutput?.transport != ConnectionTransport.WIRELESS_BLUETOOTH_SCO

      val handle =
        NativeAAudioBridge.nativeStart(
          preferredSampleRateHz = sampleRate,
          inputDeviceId = preferredInId,
          outputDeviceId = preferredOutId,
          preferUnprocessed = snapshot.supportsUnprocessedSource,
          preferExclusive = preferExclusive,
        )

      if (handle != 0L) {
        nativeHandle.set(handle)
        pushNativeDspConfig(handle, nativeDspSyncState.get())
        val observer =
          Thread(
            { runNativeObserverLoop(handle) },
            "SonicShield-NativeObserver",
          )
        nativeObserverThread = observer
        observer.start()
        return true
      }
    }

    // Fallback: Direct non-copying Kotlin AudioRecord + AudioTrack loop (no redundant ring copy)
    val thread =
      Thread(
        {
          runFallbackAudioLoop(
            requestedSampleRate = sampleRate,
            requestedFramesPerBuffer = framesPerBuffer,
            supportsUnprocessed = snapshot.supportsUnprocessedSource,
          )
        },
        "SonicShield-FallbackAudioThread",
      )
    workerThread = thread
    thread.start()
    return true
  }

  fun pause() {
    if (!running.get()) return
    paused.set(true)
    val h = nativeHandle.get()
    if (h != 0L) {
      NativeAAudioBridge.nativeSetPaused(h, true)
    }
    _telemetry.value =
      _telemetry.value.copy(
        state = AudioEngineState.PAUSED,
        inputRmsDbfs = -96f,
        inputPeakDbfs = -96f,
        outputRmsDbfs = -96f,
        statusMessage = "Processing paused. Audio streams suspended.",
      )
  }

  fun resume() {
    if (!running.get()) return
    paused.set(false)
    val h = nativeHandle.get()
    if (h != 0L) {
      NativeAAudioBridge.nativeSetPaused(h, false)
    }
    _telemetry.value =
      _telemetry.value.copy(
        state = AudioEngineState.RUNNING,
        statusMessage = "Real-time audio pipeline resumed.",
      )
  }

  fun stop() {
    if (!running.get() && workerThread == null && nativeObserverThread == null && nativeHandle.get() == 0L) {
      _telemetry.value =
        _telemetry.value.copy(
          state = AudioEngineState.IDLE,
          inputRmsDbfs = -96f,
          inputPeakDbfs = -96f,
          outputRmsDbfs = -96f,
          statusMessage = "Engine stopped. Microphone and audio resources released.",
          errorMessage = null,
        )
      return
    }
    _telemetry.value =
      _telemetry.value.copy(
        state = AudioEngineState.STOPPING,
        statusMessage = "Stopping audio engine and releasing hardware streams...",
      )
    running.set(false)
    paused.set(false)

    try {
      nativeObserverThread?.join(750L)
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
    } finally {
      nativeObserverThread = null
    }

    val h = nativeHandle.getAndSet(0L)
    if (h != 0L) {
      NativeAAudioBridge.nativeStop(h)
    }

    try {
      workerThread?.join(750L)
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
    } finally {
      workerThread = null
      abandonAudioFocus()
    }

    _telemetry.value =
      _telemetry.value.copy(
        state = AudioEngineState.IDLE,
        routedInputDevice = null,
        routedOutputDevice = null,
        inputRmsDbfs = -96f,
        inputPeakDbfs = -96f,
        outputRmsDbfs = -96f,
        statusMessage = "Engine stopped. Microphone and audio resources released.",
        errorMessage = null,
      )
  }

  private fun runNativeObserverLoop(handle: Long) {
    val intTelemetry = LongArray(16)
    val floatTelemetry = FloatArray(5)
    val analyzerScratch = FloatArray(1024)
    val probeCaptureScratch = FloatArray(24000)
    val silentDummyOut = FloatArray(1024)
    var probeSampleRate = 48000
    var activeChirp: FloatArray? = null
    var lastTelemetryPublishNs = 0L

    while (running.get() && nativeHandle.get() == handle) {
      if (paused.get()) {
        Thread.sleep(25L)
        continue
      }

      // Drain lock-free SPSC ring from native AAudio callback into FFT analyzer & Kotlin mode telemetry
      val read = NativeAAudioBridge.nativeReadAnalyzerSamples(handle, analyzerScratch, analyzerScratch.size)
      if (read > 0) {
        val processor = activeProcessor.get()
        // Keep native C++ as the low-latency output generator; run processor analysis in observer thread
        // without blocking AAudio callback.
        processor?.processBuffer(analyzerScratch, silentDummyOut, read, probeSampleRate)
      }

      // Push any mode / feedback guard updates atomically
      pushNativeDspConfig(handle, nativeDspSyncState.get())

      // Handle deterministic chirp probe trigger & completion
      if (loopbackProbeRequested.compareAndSet(true, false)) {
        val chirp = LatencyLoopbackEstimator.generateChirp(probeSampleRate)
        activeChirp = chirp
        val captureLen = ((probeSampleRate * 320) / 1000).coerceAtMost(probeCaptureScratch.size)
        NativeAAudioBridge.nativeStartLoopbackProbe(handle, chirp, captureLen)
      }

      val capturedLen = NativeAAudioBridge.nativePollLoopbackCapture(handle, probeCaptureScratch)
      if (capturedLen > 0) {
        val ref = activeChirp
        if (ref != null) {
          val corr =
            LatencyLoopbackEstimator.estimateLag(
              referenceChirp = ref,
              recordedWindow = probeCaptureScratch,
              sampleRateHz = probeSampleRate,
            )
          if (corr != null) {
            lastLoopbackLatencyMs = corr.latencyMs
            lastLoopbackConfidence = corr.confidence
          } else {
            lastLoopbackLatencyMs = null
            lastLoopbackConfidence = 0f
          }
        }
      }

      val nowNs = System.nanoTime()
      if (nowNs - lastTelemetryPublishNs >= 90_000_000L) {
        lastTelemetryPublishNs = nowNs
        NativeAAudioBridge.nativeReadTelemetry(handle, intTelemetry, floatTelemetry)

        val sr = intTelemetry[0].toInt().coerceAtLeast(8000)
        probeSampleRate = sr
        val burst = intTelemetry[1].toInt().coerceAtLeast(32)
        val bufFrames = intTelemetry[2].toInt().coerceAtLeast(burst)
        val sharingCode = intTelemetry[3].toInt()
        val perfCode = intTelemetry[4].toInt()
        val inDevId = intTelemetry[5].toInt()
        val outDevId = intTelemetry[6].toInt()
        val inXRuns = intTelemetry[7]
        val outXRuns = intTelemetry[8]
        val ringOverruns = intTelemetry[9]
        val captured = intTelemetry[10]
        val rendered = intTelemetry[11]
        val cbAvgUs = intTelemetry[12]
        val cbMaxUs = intTelemetry[13]
        val bufCap = intTelemetry[14].toInt()
        val disconnected = intTelemetry[15] == 1L

        if (disconnected) {
          deviceManager.refresh()
          routeChangeCounter.incrementAndGet()
          running.set(false)
          _telemetry.value =
            _telemetry.value.copy(
              state = AudioEngineState.ERROR,
              errorMessage = "AAudio stream disconnected due to audio route change. Press Engage to re-open on active endpoint.",
              statusMessage = "Stream disconnected on device change.",
            )
          break
        }

        val liveSnapshot = deviceManager.snapshot.value
        val currentRouteKey = "${liveSnapshot.primaryOutput?.id ?: -1}_${liveSnapshot.primaryInput?.id ?: -1}"
        if (currentRouteKey != lastObservedRouteKey) {
          lastObservedRouteKey = currentRouteKey
          routeChangeCounter.incrementAndGet()
        }

        val routedOut = resolveDeviceById(AudioManager.GET_DEVICES_OUTPUTS, outDevId) ?: liveSnapshot.primaryOutput?.let {
          RoutedDeviceReport(it.id, it.productName, it.deviceTypeName, it.transport, it.isExternalHeadphone)
        }
        val routedIn = resolveDeviceById(AudioManager.GET_DEVICES_INPUTS, inDevId) ?: liveSnapshot.primaryInput?.let {
          RoutedDeviceReport(it.id, it.productName, it.deviceTypeName, it.transport, false)
        }
        val feedbackGuardActive = !(routedOut?.isExternalHeadphone ?: false)

        val burstMs = (burst.toFloat() / sr) * 1000f
        val bufMs = (bufFrames.toFloat() / sr) * 1000f
        val timestampLat = floatTelemetry[3].takeIf { it > 0f }
        val totalXRuns = inXRuns + outXRuns

        val stability =
          when {
            totalXRuns == 0L -> StreamStabilityStatus.STABLE
            totalXRuns < 5L -> StreamStabilityStatus.MINOR_JITTER
            else -> StreamStabilityStatus.DEGRADED
          }

        val sharingReport =
          when (sharingCode) {
            0 -> AudioSharingModeReport.EXCLUSIVE
            1 -> AudioSharingModeReport.SHARED
            else -> AudioSharingModeReport.UNKNOWN
          }

        val nominalRt =
          liveSnapshot.duplexAssessment.estimatedBasePipelineLatencyMs.takeIf { it > 0f }
            ?: (burstMs + bufMs)

        val sourceNote =
          when {
            lastLoopbackLatencyMs != null ->
              String.format(
                Locale.US,
                "Chirp loopback measured (%.1f ms, conf %d%%)",
                lastLoopbackLatencyMs,
                (lastLoopbackConfidence * 100).toInt(),
              )
            timestampLat != null ->
              String.format(Locale.US, "AAudio frame-aligned timestamp delta (%.1f ms)", timestampLat)
            else -> "Derived from AAudio burst & HAL buffer depth"
          }

        val mode = requestedOutputMode.get()
        _telemetry.value =
          AudioEngineTelemetry(
            state = AudioEngineState.RUNNING,
            outputMode = mode,
            sampleRateHz = sr,
            framesPerBuffer = burst,
            routedInputDevice = routedIn,
            routedOutputDevice = routedOut,
            inputRmsDbfs = floatTelemetry[0],
            inputPeakDbfs = floatTelemetry[1],
            outputRmsDbfs = floatTelemetry[2],
            bufferOverruns = ringOverruns + inXRuns,
            bufferUnderruns = outXRuns,
            framesCaptured = captured,
            framesRendered = rendered,
            callbackAvgMicros = cbAvgUs,
            latency =
              LatencyMeasurement(
                inputBufferLatencyMs = burstMs,
                outputBufferLatencyMs = bufMs,
                hardwareNominalRoundTripMs = nominalRt,
                measuredTimestampOffsetMs = timestampLat,
                measuredLoopbackProbeMs = lastLoopbackLatencyMs,
                probeConfidence = lastLoopbackConfidence,
                latencySourceNote = sourceNote,
              ),
            diagnostics =
              LatencyDiagnosticsReport(
                backend = AudioEngineBackend.AAUDIO_NATIVE,
                sharingMode = sharingReport,
                lowLatencyPerformanceMode = perfCode == 12,
                framesPerBurst = burst,
                activeBufferSizeFrames = bufFrames,
                bufferCapacityFrames = bufCap,
                callbackAvgMicros = cbAvgUs,
                callbackMaxMicros = cbMaxUs,
                callbackLastMicros = floatTelemetry[4].toLong(),
                inputXRuns = inXRuns,
                outputXRuns = outXRuns,
                analyzerRingOverruns = ringOverruns,
                routeChangeCount = routeChangeCounter.get(),
                streamStability = stability,
              ),
            speakerFeedbackGuardActive = feedbackGuardActive && mode != OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT,
            statusMessage =
              if (feedbackGuardActive && mode != OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT) {
                "AAudio Native active (Speaker Feedback Guard muted output — connect headphones)."
              } else {
                "Native AAudio (${sharingReport.label}) running at $sr Hz, burst $burst frames."
              },
            errorMessage = null,
          )
      }

      Thread.sleep(15L)
    }
  }

  private fun pushNativeDspConfig(handle: Long, sync: NativeDspSyncState) {
    val mode = requestedOutputMode.get()
    val snap = deviceManager.snapshot.value
    val isExternalOut = snap.primaryOutput?.isExternalHeadphone == true
    val feedbackMute = !isExternalOut || mode == OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT

    val nativeMode =
      when {
        mode == OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT -> 0
        mode == OutputRoutingMode.SAFE_MONITOR_PASSTHROUGH -> 1
        sync.nativeModeCode == 3 -> 3
        sync.nativeModeCode == 2 -> 2
        else -> 0
      }

    NativeAAudioBridge.nativeConfigureDsp(
      handle = handle,
      mode = nativeMode,
      feedbackGuardMute = feedbackMute,
      rumbleCut = sync.rumbleCutEnabled,
      speechClarity = sync.speechClarityEnabled,
      ambientMix = sync.ambientMixEnabled,
      outputCeiling = sync.outputCeiling,
      narrowbandTargetHz = sync.narrowbandTargetHz,
      narrowbandEnabled = sync.narrowbandEnabled,
    )
  }

  private fun resolveDeviceById(flag: Int, deviceId: Int): RoutedDeviceReport? {
    if (deviceId <= 0) return null
    val match = audioManager.getDevices(flag).firstOrNull { it.id == deviceId } ?: return null
    val typeName = AudioDeviceClassifier.deviceTypeName(match.type)
    val rawName = match.productName?.toString()?.trim().orEmpty()
    val name = if (rawName.isNotEmpty()) rawName else typeName
    return RoutedDeviceReport(
      deviceId = match.id,
      deviceName = name,
      deviceTypeName = typeName,
      transport = AudioDeviceClassifier.classifyTransport(match.type),
      isExternalHeadphone = flag == AudioManager.GET_DEVICES_OUTPUTS && AudioDeviceClassifier.isExternalHeadphoneType(match.type),
    )
  }

  @SuppressLint("MissingPermission")
  private fun runFallbackAudioLoop(
    requestedSampleRate: Int,
    requestedFramesPerBuffer: Int,
    supportsUnprocessed: Boolean,
  ) {
    Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

    var audioRecord: AudioRecord? = null
    var audioTrack: AudioTrack? = null

    try {
      val negotiatedRate = negotiateSampleRate(requestedSampleRate)
      val minRecBytes =
        AudioRecord.getMinBufferSize(
          negotiatedRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_FLOAT,
        )
      val minTrackBytes =
        AudioTrack.getMinBufferSize(
          negotiatedRate,
          AudioFormat.CHANNEL_OUT_MONO,
          AudioFormat.ENCODING_PCM_FLOAT,
        )

      if (minRecBytes <= 0 || minTrackBytes <= 0) {
        throw IllegalStateException(
          "Hardware rejected PCM_FLOAT mono parameters at $negotiatedRate Hz (rec=$minRecBytes, track=$minTrackBytes).",
        )
      }

      val minRecFrames = minRecBytes / Float.SIZE_BYTES
      val minTrackFrames = minTrackBytes / Float.SIZE_BYTES
      val frameCount = max(requestedFramesPerBuffer, 128)
      val recordBufferBytes = max(minRecBytes * 2, frameCount * 4 * Float.SIZE_BYTES)
      val trackBufferBytes = max(minTrackBytes, frameCount * 2 * Float.SIZE_BYTES)

      audioRecord = createAudioRecord(negotiatedRate, recordBufferBytes, supportsUnprocessed)
      if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
        throw IllegalStateException("AudioRecord failed to initialize at $negotiatedRate Hz.")
      }

      audioTrack = createAudioTrack(negotiatedRate, trackBufferBytes)
      if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
        throw IllegalStateException("AudioTrack failed to initialize at $negotiatedRate Hz.")
      }

      // Enforce both preferred output and preferred input device routes
      val initialSnapshot = deviceManager.snapshot.value
      initialSnapshot.primaryOutput?.takeIf { it.isExternalHeadphone }?.id?.let { outId ->
        audioManager
          .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
          .firstOrNull { it.id == outId }
          ?.let { audioTrack.setPreferredDevice(it) }
      }
      initialSnapshot.primaryInput?.id?.let { inId ->
        audioManager
          .getDevices(AudioManager.GET_DEVICES_INPUTS)
          .firstOrNull { it.id == inId }
          ?.let { audioRecord.setPreferredDevice(it) }
      }

      val inputBuffer = FloatArray(frameCount)
      val outputBuffer = FloatArray(frameCount)

      val probeChirp = LatencyLoopbackEstimator.generateChirp(negotiatedRate)
      val probeCaptureWindow = FloatArray((negotiatedRate * 320) / 1000)
      var probeActive = false
      var probeOutCursor = 0
      var probeRecCursor = 0

      val recTimestamp = AudioTimestamp()
      val trackTimestamp = AudioTimestamp()

      audioRecord.startRecording()
      audioTrack.play()

      var framesCaptured = 0L
      var framesRendered = 0L
      var callbackTimeAccumNanos = 0L
      var callbackMaxUs = 0L
      var callbackCount = 0L
      var lastTelemetryMs = 0L

      while (running.get()) {
        if (paused.get()) {
          if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) audioRecord.stop()
          if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
            audioTrack.pause()
            audioTrack.flush()
          }
          Thread.sleep(25L)
          continue
        } else {
          if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) audioRecord.startRecording()
          if (audioTrack.playState != AudioTrack.PLAYSTATE_PLAYING) audioTrack.play()
        }

        val loopStartNs = System.nanoTime()

        val readCount = audioRecord.read(inputBuffer, 0, frameCount, AudioRecord.READ_BLOCKING)
        if (readCount < 0) {
          throw IllegalStateException("AudioRecord.read error code: $readCount")
        }
        if (readCount == 0) continue

        framesCaptured += readCount

        val liveSnapshot = deviceManager.snapshot.value
        val routedOut = audioTrack.routedDevice
        val routedIn = audioRecord.routedDevice
        val currentRouteKey = "${routedOut?.id ?: -1}_${routedIn?.id ?: -1}"
        if (currentRouteKey != lastObservedRouteKey) {
          lastObservedRouteKey = currentRouteKey
          routeChangeCounter.incrementAndGet()
        }

        val isExternalOut =
          routedOut?.let { AudioDeviceClassifier.isExternalHeadphoneType(it.type) }
            ?: (liveSnapshot.primaryOutput?.isExternalHeadphone == true)
        val feedbackGuardActive = !isExternalOut

        if (loopbackProbeRequested.compareAndSet(true, false)) {
          probeActive = true
          probeOutCursor = 0
          probeRecCursor = 0
        }

        val mode = requestedOutputMode.get()
        if (probeActive) {
          for (i in 0 until readCount) {
            val outSample =
              if (probeOutCursor < probeChirp.size) probeChirp[probeOutCursor++] else 0f
            outputBuffer[i] = outSample
            if (probeRecCursor < probeCaptureWindow.size) {
              probeCaptureWindow[probeRecCursor++] = inputBuffer[i]
            }
          }
          if (probeRecCursor >= probeCaptureWindow.size) {
            probeActive = false
            val correlation =
              LatencyLoopbackEstimator.estimateLag(
                referenceChirp = probeChirp,
                recordedWindow = probeCaptureWindow,
                sampleRateHz = negotiatedRate,
              )
            if (correlation != null) {
              lastLoopbackLatencyMs = correlation.latencyMs
              lastLoopbackConfidence = correlation.confidence
            } else {
              lastLoopbackLatencyMs = null
              lastLoopbackConfidence = 0f
            }
          }
        } else if (feedbackGuardActive || mode == OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT) {
          outputBuffer.fill(0f, 0, readCount)
        } else if (mode == OutputRoutingMode.SAFE_MONITOR_PASSTHROUGH) {
          val g = monitorGain
          for (i in 0 until readCount) {
            outputBuffer[i] = (inputBuffer[i] * g).coerceIn(-0.6f, 0.6f)
          }
        } else {
          val processor = activeProcessor.get()
          if (processor != null) {
            processor.processBuffer(inputBuffer, outputBuffer, readCount, negotiatedRate)
          } else {
            outputBuffer.fill(0f, 0, readCount)
          }
        }

        val written = audioTrack.write(outputBuffer, 0, readCount, AudioTrack.WRITE_BLOCKING)
        if (written > 0) framesRendered += written

        val loopElapsedNs = System.nanoTime() - loopStartNs
        val loopUs = loopElapsedNs / 1000L
        callbackTimeAccumNanos += loopElapsedNs
        if (loopUs > callbackMaxUs) callbackMaxUs = loopUs
        callbackCount++

        val nowMs = System.currentTimeMillis()
        if (nowMs - lastTelemetryMs >= 100L) {
          lastTelemetryMs = nowMs

          val inputStats = computeLevelsDbfs(inputBuffer, readCount)
          val outputStats = computeLevelsDbfs(outputBuffer, readCount)

          val recBufferMs = (minRecFrames.toFloat() / negotiatedRate) * 1000f
          val trackBufferMs = (minTrackFrames.toFloat() / negotiatedRate) * 1000f
          val avgCbMicros =
            if (callbackCount > 0) (callbackTimeAccumNanos / callbackCount) / 1000L else 0L

          val timestampLatencyMs =
            measureFrameAlignedLatencyMs(
              audioRecord = audioRecord,
              audioTrack = audioTrack,
              recTimestamp = recTimestamp,
              trackTimestamp = trackTimestamp,
              framesCaptured = framesCaptured,
              framesRendered = framesRendered,
              sampleRateHz = negotiatedRate,
            )

          val underrunCount = audioTrack.underrunCount.toLong()
          val routedInputReport = routedIn?.toRoutedReport(isInput = true)
          val routedOutputReport = routedOut?.toRoutedReport(isInput = false)

          val nominalRtMs =
            liveSnapshot.duplexAssessment.estimatedBasePipelineLatencyMs.takeIf { it > 0f }
              ?: (recBufferMs + trackBufferMs)

          val sourceNote =
            when {
              lastLoopbackLatencyMs != null ->
                String.format(
                  Locale.US,
                  "Chirp loopback measured (%.1f ms, conf %d%%)",
                  lastLoopbackLatencyMs,
                  (lastLoopbackConfidence * 100).toInt(),
                )
              timestampLatencyMs != null ->
                String.format(Locale.US, "Frame-aligned AudioTimestamp queue depth (%.1f ms)", timestampLatencyMs)
              else -> "Derived from HAL minimum buffer sizes & transport overhead"
            }

          val stability =
            when {
              underrunCount == 0L -> StreamStabilityStatus.STABLE
              underrunCount < 5L -> StreamStabilityStatus.MINOR_JITTER
              else -> StreamStabilityStatus.DEGRADED
            }

          _telemetry.value =
            AudioEngineTelemetry(
              state = AudioEngineState.RUNNING,
              outputMode = mode,
              sampleRateHz = negotiatedRate,
              framesPerBuffer = frameCount,
              routedInputDevice = routedInputReport,
              routedOutputDevice = routedOutputReport,
              inputRmsDbfs = inputStats.first,
              inputPeakDbfs = inputStats.second,
              outputRmsDbfs = outputStats.first,
              bufferOverruns = 0L,
              bufferUnderruns = underrunCount,
              framesCaptured = framesCaptured,
              framesRendered = framesRendered,
              callbackAvgMicros = avgCbMicros,
              latency =
                LatencyMeasurement(
                  inputBufferLatencyMs = recBufferMs,
                  outputBufferLatencyMs = trackBufferMs,
                  hardwareNominalRoundTripMs = nominalRtMs,
                  measuredTimestampOffsetMs = timestampLatencyMs,
                  measuredLoopbackProbeMs = lastLoopbackLatencyMs,
                  probeConfidence = lastLoopbackConfidence,
                  latencySourceNote = sourceNote,
                ),
              diagnostics =
                LatencyDiagnosticsReport(
                  backend = AudioEngineBackend.AUDIORECORD_TRACK_FALLBACK,
                  sharingMode = AudioSharingModeReport.SHARED,
                  lowLatencyPerformanceMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                  framesPerBurst = frameCount,
                  activeBufferSizeFrames = trackBufferBytes / Float.SIZE_BYTES,
                  bufferCapacityFrames = trackBufferBytes / Float.SIZE_BYTES,
                  callbackAvgMicros = avgCbMicros,
                  callbackMaxMicros = callbackMaxUs,
                  callbackLastMicros = loopUs,
                  inputXRuns = 0L,
                  outputXRuns = underrunCount,
                  analyzerRingOverruns = 0L,
                  routeChangeCount = routeChangeCounter.get(),
                  streamStability = stability,
                ),
              speakerFeedbackGuardActive = feedbackGuardActive && mode != OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT,
              statusMessage =
                if (feedbackGuardActive && mode != OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT) {
                  "Fallback active (Speaker Feedback Guard muted output — connect headphones)."
                } else {
                  "AudioRecord/Track fallback active ($negotiatedRate Hz, $frameCount frames)."
                },
              errorMessage = null,
            )
        }
      }
    } catch (t: Throwable) {
      running.set(false)
      _telemetry.value =
        _telemetry.value.copy(
          state = AudioEngineState.ERROR,
          errorMessage = t.message ?: "Audio pipeline initialization failed.",
          statusMessage = "Audio engine error: ${t.message ?: "Unknown failure"}",
        )
    } finally {
      runCatching { audioRecord?.stop() }
      runCatching { audioRecord?.release() }
      runCatching { audioTrack?.pause() }
      runCatching { audioTrack?.flush() }
      runCatching { audioTrack?.release() }
      running.set(false)
    }
  }

  private fun negotiateSampleRate(preferredRate: Int): Int {
    val candidates = listOf(preferredRate, 48000, 44100, 16000).distinct()
    for (rate in candidates) {
      val rec =
        AudioRecord.getMinBufferSize(
          rate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_FLOAT,
        )
      val trk =
        AudioTrack.getMinBufferSize(
          rate,
          AudioFormat.CHANNEL_OUT_MONO,
          AudioFormat.ENCODING_PCM_FLOAT,
        )
      if (rec > 0 && trk > 0) return rate
    }
    return 48000
  }

  @SuppressLint("MissingPermission")
  private fun createAudioRecord(
    sampleRateHz: Int,
    bufferSizeBytes: Int,
    supportsUnprocessed: Boolean,
  ): AudioRecord {
    val preferredSource =
      if (supportsUnprocessed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        MediaRecorder.AudioSource.UNPROCESSED
      } else {
        MediaRecorder.AudioSource.VOICE_RECOGNITION
      }

    val format =
      AudioFormat.Builder()
        .setSampleRate(sampleRateHz)
        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
        .build()

    val primary =
      AudioRecord.Builder()
        .setAudioSource(preferredSource)
        .setAudioFormat(format)
        .setBufferSizeInBytes(bufferSizeBytes)
        .build()

    if (primary.state == AudioRecord.STATE_INITIALIZED) {
      return primary
    }
    primary.release()

    return AudioRecord.Builder()
      .setAudioSource(MediaRecorder.AudioSource.MIC)
      .setAudioFormat(format)
      .setBufferSizeInBytes(bufferSizeBytes)
      .build()
  }

  private fun createAudioTrack(sampleRateHz: Int, bufferSizeBytes: Int): AudioTrack {
    val attributes =
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    val format =
      AudioFormat.Builder()
        .setSampleRate(sampleRateHz)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
        .build()

    val builder =
      AudioTrack.Builder()
        .setAudioAttributes(attributes)
        .setAudioFormat(format)
        .setBufferSizeInBytes(bufferSizeBytes)
        .setTransferMode(AudioTrack.MODE_STREAM)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
    }

    return builder.build()
  }

  /**
   * Fixed frame-position latency estimation comparing hardware DAC framePosition vs written frames
   * and input ADC framePosition vs read frames.
   */
  private fun measureFrameAlignedLatencyMs(
    audioRecord: AudioRecord,
    audioTrack: AudioTrack,
    recTimestamp: AudioTimestamp,
    trackTimestamp: AudioTimestamp,
    framesCaptured: Long,
    framesRendered: Long,
    sampleRateHz: Int,
  ): Float? {
    val hasRec =
      audioRecord.getTimestamp(recTimestamp, AudioTimestamp.TIMEBASE_MONOTONIC) ==
        AudioRecord.SUCCESS
    val hasTrack = audioTrack.getTimestamp(trackTimestamp)
    if (!hasRec || !hasTrack) return null

    val recBacklogFrames = (recTimestamp.framePosition - framesCaptured).coerceAtLeast(0L)
    val trackQueuedFrames = (framesRendered - trackTimestamp.framePosition).coerceAtLeast(0L)
    val totalLatencyMs =
      ((recBacklogFrames + trackQueuedFrames).toDouble() / sampleRateHz.coerceAtLeast(8000)) * 1000.0
    val minSanityMs = (1000f / sampleRateHz.toFloat())
    return totalLatencyMs.toFloat().takeIf { it in minSanityMs..500f }
  }

  private fun computeLevelsDbfs(samples: FloatArray, count: Int): Pair<Float, Float> {
    if (count <= 0) return -96f to -96f
    var sumSq = 0.0
    var peak = 0f
    for (i in 0 until count) {
      val s = samples[i]
      val absS = abs(s)
      if (absS > peak) peak = absS
      sumSq += s * s
    }
    val rms = sqrt(sumSq / count.toDouble()).toFloat()
    val rmsDb = if (rms > 1e-5f) (20f * log10(rms)).coerceAtLeast(-96f) else -96f
    val peakDb = if (peak > 1e-5f) (20f * log10(peak)).coerceAtLeast(-96f) else -96f
    return rmsDb to peakDb
  }

  private fun AudioDeviceInfo.toRoutedReport(isInput: Boolean): RoutedDeviceReport {
    val typeName = AudioDeviceClassifier.deviceTypeName(type)
    val rawName = productName?.toString()?.trim().orEmpty()
    val name = if (rawName.isNotEmpty()) rawName else typeName
    return RoutedDeviceReport(
      deviceId = id,
      deviceName = name,
      deviceTypeName = typeName,
      transport = AudioDeviceClassifier.classifyTransport(type),
      isExternalHeadphone = !isInput && AudioDeviceClassifier.isExternalHeadphoneType(type),
    )
  }

  private fun requestAudioFocus() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val attrs =
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
          .build()
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
          .setAudioAttributes(attrs)
          .setOnAudioFocusChangeListener(focusListener)
          .build()
      audioFocusRequest = req
      audioManager.requestAudioFocus(req)
    } else {
      @Suppress("DEPRECATION")
      audioManager.requestAudioFocus(
        focusListener,
        AudioManager.STREAM_MUSIC,
        AudioManager.AUDIOFOCUS_GAIN,
      )
    }
  }

  private fun abandonAudioFocus() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
      audioFocusRequest = null
    } else {
      @Suppress("DEPRECATION")
      audioManager.abandonAudioFocus(focusListener)
    }
  }
}
