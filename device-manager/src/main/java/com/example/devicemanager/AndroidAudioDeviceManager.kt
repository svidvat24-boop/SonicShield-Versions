package com.example.devicemanager

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AndroidAudioDeviceManager(context: Context) {

  private val appContext = context.applicationContext
  private val audioManager =
    appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _snapshot = MutableStateFlow(buildSnapshot())
  val snapshot: StateFlow<AudioHardwareSnapshot> = _snapshot.asStateFlow()

  private val deviceCallback =
    object : AudioDeviceCallback() {
      override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
        refresh()
      }

      override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
        refresh()
      }
    }

  init {
    audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
  }

  fun refresh() {
    _snapshot.value = buildSnapshot()
  }

  fun release() {
    runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
  }

  fun toEndpointInfo(
    info: AudioDeviceInfo,
    sampleRateHz: Int,
    framesPerBuffer: Int,
    hasMatchingInput: Boolean,
  ): AudioEndpointInfo {
    val type = info.type
    val rawName = info.productName?.toString()?.trim().orEmpty()
    val typeName = AudioDeviceClassifier.deviceTypeName(type)
    val displayName =
      if (rawName.isNotEmpty() && !rawName.equals(Build.MODEL, ignoreCase = true)) {
        rawName
      } else if (rawName.isNotEmpty()) {
        "$rawName ($typeName)"
      } else {
        typeName
      }

    val address =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        runCatching { info.address }.getOrDefault("")
      } else {
        ""
      }

    return AudioEndpointInfo(
      id = info.id,
      productName = displayName,
      deviceType = type,
      deviceTypeName = typeName,
      isInput = info.isSource,
      isOutput = info.isSink,
      transport = AudioDeviceClassifier.classifyTransport(type),
      category = AudioDeviceClassifier.classifyCategory(type, hasMatchingInput),
      sampleRatesHz = info.sampleRates.toList().sorted(),
      channelCounts = info.channelCounts.toList().sorted(),
      encodings = info.encodings.toList(),
      address = address,
      estimatedEndpointLatencyMs =
        AudioDeviceClassifier.estimateEndpointLatencyMs(type, sampleRateHz, framesPerBuffer),
      isExternalHeadphone = AudioDeviceClassifier.isExternalHeadphoneType(type),
    )
  }

  private fun buildSnapshot(): AudioHardwareSnapshot {
    val optimalSampleRate =
      audioManager
        .getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        ?.toIntOrNull()
        ?.takeIf { it > 0 } ?: 48000

    val optimalFramesPerBuffer =
      audioManager
        .getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
        ?.toIntOrNull()
        ?.takeIf { it > 0 } ?: 256

    val supportsUnprocessed =
      audioManager
        .getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
        ?.equals("true", ignoreCase = true) ?: false

    val rawInputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
    val rawOutputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

    val inputTypes = rawInputs.map { it.type }.toSet()

    val inputs =
      rawInputs.map { dev ->
        toEndpointInfo(
          info = dev,
          sampleRateHz = optimalSampleRate,
          framesPerBuffer = optimalFramesPerBuffer,
          hasMatchingInput = true,
        )
      }

    val outputs =
      rawOutputs.map { dev ->
        val hasExternalMicPair =
          when (dev.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> true
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
              inputTypes.contains(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            AudioDeviceInfo.TYPE_USB_HEADSET ->
              inputTypes.contains(AudioDeviceInfo.TYPE_USB_HEADSET)
            AudioDeviceInfo.TYPE_USB_DEVICE ->
              inputTypes.contains(AudioDeviceInfo.TYPE_USB_DEVICE)
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
              inputTypes.contains(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            else -> false
          }
        toEndpointInfo(
          info = dev,
          sampleRateHz = optimalSampleRate,
          framesPerBuffer = optimalFramesPerBuffer,
          hasMatchingInput = hasExternalMicPair,
        )
      }

    val primaryOutput = AudioDeviceClassifier.selectPrimaryOutput(outputs)
    val primaryInput = AudioDeviceClassifier.selectPrimaryInput(inputs, primaryOutput)

    val physicalMicCount =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        runCatching { audioManager.microphones.size }.getOrDefault(inputs.size)
      } else {
        inputs.size
      }

    val isUsingExternalMic =
      primaryInput != null && primaryInput.transport != ConnectionTransport.BUILT_IN
    val isUsingPhoneMic =
      primaryInput != null && primaryInput.transport == ConnectionTransport.BUILT_IN

    val micRouteNote =
      when {
        primaryInput == null -> "No active microphone input device detected."
        isUsingExternalMic ->
          "Verified external headset/USB microphone: ${primaryInput.productName} (${primaryInput.deviceTypeName})."
        primaryOutput?.isExternalHeadphone == true ->
          "External headphones do not expose an active input mic on this route; using ${primaryInput.productName}."
        else -> "Using device built-in microphone: ${primaryInput.productName}."
      }

    val hasDualExternalMics = AudioDeviceClassifier.hasDualExternalReferenceAndErrorMics(inputs)

    val duplex =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(
        primaryOutput = primaryOutput,
        primaryInput = primaryInput,
        sampleRateHz = optimalSampleRate,
        framesPerBuffer = optimalFramesPerBuffer,
        hasDualRefAndErrorMics = hasDualExternalMics,
      )

    @Suppress("DEPRECATION")
    val scoOn = runCatching { audioManager.isBluetoothScoOn }.getOrDefault(false)

    return AudioHardwareSnapshot(
      outputs = outputs,
      inputs = inputs,
      primaryOutput = primaryOutput,
      primaryInput = primaryInput,
      microphoneRoute =
        AudioMicrophoneRouteInfo(
          isUsingExternalHeadsetMic = isUsingExternalMic,
          isUsingPhoneInternalMic = isUsingPhoneMic,
          hasDualExternalReferenceAndErrorMics = hasDualExternalMics,
          activeInputDevice = primaryInput,
          routeVerificationNote = micRouteNote,
          physicalMicCount = physicalMicCount,
        ),
      hardwareOptimalSampleRateHz = optimalSampleRate,
      hardwareOptimalFramesPerBuffer = optimalFramesPerBuffer,
      supportsUnprocessedSource = supportsUnprocessed,
      duplexAssessment = duplex,
      audioMode = audioManager.mode,
      isBluetoothScoOn = scoOn,
      lastUpdatedMillis = System.currentTimeMillis(),
    )
  }
}
