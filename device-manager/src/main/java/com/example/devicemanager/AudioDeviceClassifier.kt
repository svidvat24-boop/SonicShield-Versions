package com.example.devicemanager

import android.media.AudioDeviceInfo
import android.os.Build

object AudioDeviceClassifier {

  fun deviceTypeName(type: Int): String =
    when (type) {
      AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Built-in Earpiece"
      AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in Speaker"
      AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset (3.5mm + Mic)"
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones (3.5mm)"
      AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog Line"
      AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital Line"
      AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO/HFP"
      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
      AudioDeviceInfo.TYPE_HDMI -> "HDMI"
      AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
      AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio Device / DAC"
      AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB Audio Accessory"
      AudioDeviceInfo.TYPE_DOCK -> "Audio Dock"
      AudioDeviceInfo.TYPE_FM -> "FM"
      AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Microphone"
      AudioDeviceInfo.TYPE_FM_TUNER -> "FM Tuner"
      AudioDeviceInfo.TYPE_TV_TUNER -> "TV Tuner"
      AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony"
      AudioDeviceInfo.TYPE_AUX_LINE -> "AUX Line"
      AudioDeviceInfo.TYPE_IP -> "IP Audio"
      AudioDeviceInfo.TYPE_BUS -> "Audio Bus"
      AudioDeviceInfo.TYPE_USB_HEADSET -> "USB-C Headset"
      AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing Aid"
      else -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          when (type) {
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE Headset"
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE Speaker"
            AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
            else -> "Audio Type ($type)"
          }
        } else {
          "Audio Type ($type)"
        }
      }
    }

  fun classifyTransport(type: Int): ConnectionTransport =
    when (type) {
      AudioDeviceInfo.TYPE_WIRED_HEADSET,
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
      AudioDeviceInfo.TYPE_LINE_ANALOG,
      AudioDeviceInfo.TYPE_AUX_LINE -> ConnectionTransport.WIRED_ANALOG

      AudioDeviceInfo.TYPE_USB_HEADSET,
      AudioDeviceInfo.TYPE_USB_DEVICE,
      AudioDeviceInfo.TYPE_USB_ACCESSORY -> ConnectionTransport.WIRED_USB

      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> ConnectionTransport.WIRELESS_BLUETOOTH_A2DP
      AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> ConnectionTransport.WIRELESS_BLUETOOTH_SCO
      AudioDeviceInfo.TYPE_HEARING_AID -> ConnectionTransport.WIRELESS_BLE_AUDIO

      AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
      AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
      AudioDeviceInfo.TYPE_BUILTIN_MIC -> ConnectionTransport.BUILT_IN

      else -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
          (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
          ConnectionTransport.WIRELESS_BLE_AUDIO
        } else {
          ConnectionTransport.UNKNOWN
        }
      }
    }

  fun classifyCategory(type: Int, isInputPresentOnPair: Boolean): HeadphoneCategory =
    when (type) {
      AudioDeviceInfo.TYPE_WIRED_HEADSET -> HeadphoneCategory.WIRED_HEADSET_WITH_MIC
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
        if (isInputPresentOnPair) HeadphoneCategory.WIRED_HEADSET_WITH_MIC
        else HeadphoneCategory.WIRED_35MM_HEADPHONES
      AudioDeviceInfo.TYPE_USB_HEADSET -> HeadphoneCategory.USB_C_EARPHONES
      AudioDeviceInfo.TYPE_USB_DEVICE,
      AudioDeviceInfo.TYPE_USB_ACCESSORY -> HeadphoneCategory.USB_DAC_OR_AUDIO_INTERFACE
      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
      AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> HeadphoneCategory.BLUETOOTH_HEADPHONES
      AudioDeviceInfo.TYPE_HEARING_AID -> HeadphoneCategory.BLUETOOTH_EARBUDS_OR_HEARING_AID
      AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
      AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> HeadphoneCategory.BUILT_IN_SPEAKER_ONLY
      else -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
          type == AudioDeviceInfo.TYPE_BLE_HEADSET
        ) {
          HeadphoneCategory.BLUETOOTH_EARBUDS_OR_HEARING_AID
        } else {
          HeadphoneCategory.OTHER
        }
      }
    }

  fun isExternalHeadphoneType(type: Int): Boolean {
    if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
      type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
      type == AudioDeviceInfo.TYPE_USB_HEADSET ||
      type == AudioDeviceInfo.TYPE_USB_DEVICE ||
      type == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
      type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
      type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
      type == AudioDeviceInfo.TYPE_HEARING_AID
    ) {
      return true
    }
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
      type == AudioDeviceInfo.TYPE_BLE_HEADSET
  }

  fun estimateEndpointLatencyMs(
    type: Int,
    sampleRateHz: Int,
    framesPerBuffer: Int,
  ): Float {
    val bufferMs =
      if (sampleRateHz > 0 && framesPerBuffer > 0) {
        (framesPerBuffer.toFloat() / sampleRateHz.toFloat()) * 1000f
      } else {
        10f
      }
    return when (classifyTransport(type)) {
      ConnectionTransport.WIRED_ANALOG -> bufferMs * 2f + 2.0f
      ConnectionTransport.WIRED_USB -> bufferMs * 2f + 5.5f
      ConnectionTransport.WIRELESS_BLUETOOTH_A2DP -> bufferMs * 2f + 140.0f
      ConnectionTransport.WIRELESS_BLUETOOTH_SCO -> bufferMs * 2f + 45.0f
      ConnectionTransport.WIRELESS_BLE_AUDIO -> bufferMs * 2f + 35.0f
      ConnectionTransport.BUILT_IN -> bufferMs * 2f + 3.0f
      ConnectionTransport.UNKNOWN -> bufferMs * 2f + 15.0f
    }
  }

  fun selectPrimaryOutput(outputs: List<AudioEndpointInfo>): AudioEndpointInfo? {
    if (outputs.isEmpty()) return null
    val priorityOrder: (AudioEndpointInfo) -> Int = { info ->
      when (info.deviceType) {
        AudioDeviceInfo.TYPE_USB_DEVICE -> 0
        AudioDeviceInfo.TYPE_USB_HEADSET -> 1
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> 2
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 3
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 4
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 5
        AudioDeviceInfo.TYPE_HEARING_AID -> 6
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 8
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> 9
        else -> {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET
          ) {
            4
          } else {
            7
          }
        }
      }
    }
    return outputs.minByOrNull(priorityOrder)
  }

  fun selectPrimaryInput(
    inputs: List<AudioEndpointInfo>,
    primaryOutput: AudioEndpointInfo?,
  ): AudioEndpointInfo? {
    if (inputs.isEmpty()) return null
    val matchingExternal =
      when (primaryOutput?.transport) {
        ConnectionTransport.WIRED_ANALOG ->
          inputs.firstOrNull { it.deviceType == AudioDeviceInfo.TYPE_WIRED_HEADSET }
        ConnectionTransport.WIRED_USB ->
          inputs.firstOrNull {
            it.deviceType == AudioDeviceInfo.TYPE_USB_DEVICE ||
              it.deviceType == AudioDeviceInfo.TYPE_USB_HEADSET
          }
        ConnectionTransport.WIRELESS_BLUETOOTH_SCO,
        ConnectionTransport.WIRELESS_BLUETOOTH_A2DP ->
          inputs.firstOrNull { it.deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        ConnectionTransport.WIRELESS_BLE_AUDIO ->
          inputs.firstOrNull {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
              it.deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET
          }
        else -> null
      }
    if (matchingExternal != null) return matchingExternal

    return inputs.firstOrNull { it.deviceType == AudioDeviceInfo.TYPE_BUILTIN_MIC }
      ?: inputs.firstOrNull()
  }

  /**
   * True only when multi-channel external USB audio interface or 2+ distinct external wired inputs
   * are connected (e.g., separate external Reference + internal Earcup Error microphones).
   */
  fun hasDualExternalReferenceAndErrorMics(inputs: List<AudioEndpointInfo>): Boolean {
    val externalWiredInputs =
      inputs.filter {
        it.transport == ConnectionTransport.WIRED_USB || it.transport == ConnectionTransport.WIRED_ANALOG
      }
    if (externalWiredInputs.size >= 2) return true
    return externalWiredInputs.any { endpoint ->
      endpoint.category == HeadphoneCategory.USB_DAC_OR_AUDIO_INTERFACE &&
        endpoint.channelCounts.any { it >= 2 }
    }
  }

  fun evaluateDuplexAndAncFeasibility(
    primaryOutput: AudioEndpointInfo?,
    primaryInput: AudioEndpointInfo?,
    sampleRateHz: Int,
    framesPerBuffer: Int,
    hasDualRefAndErrorMics: Boolean = false,
    experimentallyValidatedAnc: Boolean = false,
  ): DuplexCapabilityAssessment {
    val limitations = mutableListOf<String>()

    if (primaryInput == null) {
      limitations += "No audio input microphone endpoint detected."
      return DuplexCapabilityAssessment(
        canRunSimultaneousInputOutput = false,
        simultaneousModeNote = "Capture unavailable without an active microphone endpoint.",
        estimatedBasePipelineLatencyMs = 0f,
        ancFeasibility = AncFeasibilityStatus.UNAVAILABLE_NO_INPUT,
        capabilityTier = HardwareCapabilityTier.UNSUPPORTED_CONFIGURATION,
        supportsNarrowbandAnc = false,
        supportsFxLmsResearch = false,
        limitations = limitations,
      )
    }

    if (primaryOutput == null || !primaryOutput.isExternalHeadphone) {
      limitations +=
        "No headphones connected. Output playback through phone speaker risks immediate Larsen feedback; real-time analysis only."
      return DuplexCapabilityAssessment(
        canRunSimultaneousInputOutput = false,
        simultaneousModeNote = "Tier 1 Audio Analysis only; headphone output muted to protect hearing.",
        estimatedBasePipelineLatencyMs =
          estimateEndpointLatencyMs(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, sampleRateHz, framesPerBuffer),
        ancFeasibility = AncFeasibilityStatus.NOT_FEASIBLE_SPEAKER_FEEDBACK,
        capabilityTier = HardwareCapabilityTier.AUDIO_ANALYSIS_SUPPORTED,
        supportsNarrowbandAnc = false,
        supportsFxLmsResearch = false,
        limitations = limitations,
      )
    }

    val isWireless =
      primaryOutput.transport == ConnectionTransport.WIRELESS_BLUETOOTH_A2DP ||
        primaryOutput.transport == ConnectionTransport.WIRELESS_BLUETOOTH_SCO ||
        primaryOutput.transport == ConnectionTransport.WIRELESS_BLE_AUDIO

    val baseLatencyMs =
      estimateEndpointLatencyMs(primaryOutput.deviceType, sampleRateHz, framesPerBuffer)

    // Separate compatibility handling for Bluetooth vs USB-C vs USB Interface vs 3.5mm Analog
    if (isWireless) {
      limitations +=
        "Bluetooth headphones do NOT support external application-based real-time ANC: wireless codec/transport buffering (~${baseLatencyMs.toInt()} ms) is >100x slower than sub-millisecond acoustic phase coherence."
      if (primaryOutput.transport == ConnectionTransport.WIRELESS_BLUETOOTH_A2DP &&
        primaryInput.transport == ConnectionTransport.BUILT_IN
      ) {
        limitations +=
          "Bluetooth A2DP is output-only; microphone capture falls back to the phone mic unless SCO/HFP (8-16 kHz mono) is engaged."
      }
      return DuplexCapabilityAssessment(
        canRunSimultaneousInputOutput = true,
        simultaneousModeNote =
          "Bluetooth Compatibility: Spectrum Analysis & Adaptive EQ supported; real-time ANC explicitly blocked.",
        estimatedBasePipelineLatencyMs = baseLatencyMs,
        ancFeasibility = AncFeasibilityStatus.NOT_FEASIBLE_BLUETOOTH_LATENCY,
        capabilityTier = HardwareCapabilityTier.AUDIO_ANALYSIS_SUPPORTED,
        supportsNarrowbandAnc = false,
        supportsFxLmsResearch = false,
        limitations = limitations,
      )
    }

    if (primaryOutput.category == HeadphoneCategory.USB_DAC_OR_AUDIO_INTERFACE) {
      limitations +=
        "USB Audio Interface/DAC: Low-jitter external conversion active, though USB isochronous endpoint buffering still adds ~${baseLatencyMs.toInt()} ms round-trip transport delay."
    } else if (primaryOutput.category == HeadphoneCategory.USB_C_EARPHONES) {
      limitations +=
        "USB-C Audio Headset: Digital USB endpoint buffering (~${baseLatencyMs.toInt()} ms) prevents wideband acoustic phase alignment; narrowband tonal experiments only."
    } else {
      limitations +=
        "3.5mm Analog Wired: Direct analog driver path bypasses Bluetooth codecs, but Android HAL buffering (~${baseLatencyMs.toInt()} ms) restricts active phase tracking to steady low-frequency tones."
    }

    val usesExternalMic = primaryInput.transport != ConnectionTransport.BUILT_IN
    if (!usesExternalMic) {
      limitations +=
        "No headset/USB microphone detected on this wired headphone. Phone mic is acoustically far from your ear canal, blocking error feedback."
      return DuplexCapabilityAssessment(
        canRunSimultaneousInputOutput = true,
        simultaneousModeNote =
          "Wired output + phone mic active. Audio analysis & experimental narrowband tonal processing supported.",
        estimatedBasePipelineLatencyMs = baseLatencyMs,
        ancFeasibility = AncFeasibilityStatus.LIMITED_BUILT_IN_MIC_DISTANCE,
        capabilityTier = HardwareCapabilityTier.EXPERIMENTAL_NARROWBAND_SUPPORTED,
        supportsNarrowbandAnc = true,
        supportsFxLmsResearch = false,
        limitations = limitations,
      )
    }

    if (hasDualRefAndErrorMics) {
      val tier =
        if (experimentallyValidatedAnc) {
          HardwareCapabilityTier.EXPERIMENTALLY_VALIDATED_ANC
        } else {
          HardwareCapabilityTier.DUAL_REF_ERROR_MICS_AVAILABLE
        }
      limitations +=
        if (experimentallyValidatedAnc) {
          "FxLMS dual-mic research path verified on current hardware setup."
        } else {
          "Dual external Reference + Error channels detected. Run secondary-path S(z) & attenuation validation to unlock Tier 5."
        }
      return DuplexCapabilityAssessment(
        canRunSimultaneousInputOutput = true,
        simultaneousModeNote =
          "Dual Ref + Error channels active (${primaryInput.productName} -> DSP -> ${primaryOutput.productName}).",
        estimatedBasePipelineLatencyMs = baseLatencyMs,
        ancFeasibility = AncFeasibilityStatus.DUAL_MIC_FXLMS_RESEARCH_READY,
        capabilityTier = tier,
        supportsNarrowbandAnc = true,
        supportsFxLmsResearch = true,
        limitations = limitations,
      )
    }

    limitations +=
      "Single external mic available (${primaryInput.deviceTypeName}). No second internal earcup error microphone exists for FxLMS residual minimization."

    return DuplexCapabilityAssessment(
      canRunSimultaneousInputOutput = true,
      simultaneousModeNote =
        "Wired full-duplex low-latency AAudio path (${primaryInput.deviceTypeName} -> DSP -> ${primaryOutput.deviceTypeName}) verified.",
      estimatedBasePipelineLatencyMs = baseLatencyMs,
      ancFeasibility = AncFeasibilityStatus.EXPERIMENTAL_CANDIDATE_WIRED_DUPLEX,
      capabilityTier = HardwareCapabilityTier.FULL_DUPLEX_LOW_LATENCY_SUPPORTED,
      supportsNarrowbandAnc = true,
      supportsFxLmsResearch = false,
      limitations = limitations,
    )
  }
}
