package com.example.devicemanager

enum class ConnectionTransport(val label: String) {
  WIRED_ANALOG("Wired (3.5mm Analog)"),
  WIRED_USB("Wired (USB-C / USB Audio)"),
  WIRELESS_BLUETOOTH_A2DP("Wireless (Bluetooth A2DP)"),
  WIRELESS_BLUETOOTH_SCO("Wireless (Bluetooth SCO/HFP)"),
  WIRELESS_BLE_AUDIO("Wireless (Bluetooth LE Audio)"),
  BUILT_IN("Built-in Hardware"),
  UNKNOWN("Unknown"),
}

enum class HeadphoneCategory(val label: String) {
  WIRED_35MM_HEADPHONES("3.5mm Wired Headphones"),
  WIRED_HEADSET_WITH_MIC("Wired Headset (Inline Mic)"),
  USB_C_EARPHONES("USB-C Wired Earphones"),
  USB_DAC_OR_AUDIO_INTERFACE("USB Audio DAC / Interface"),
  BLUETOOTH_HEADPHONES("Bluetooth Headphones"),
  BLUETOOTH_EARBUDS_OR_HEARING_AID("Bluetooth LE / Earbuds"),
  BUILT_IN_SPEAKER_ONLY("No Headphones (Phone Speaker)"),
  OTHER("Other Audio Endpoint"),
}

/**
 * Objective 6: Strict 6-Tier Hardware Compatibility Gate classifying actual physical capabilities
 * without claiming true broadband ANC on unverified consumer hardware.
 */
enum class HardwareCapabilityTier(
  val tierNumber: Int,
  val title: String,
  val summary: String,
) {
  UNSUPPORTED_CONFIGURATION(
    tierNumber = 6,
    title = "Tier 6: Unsupported Configuration",
    summary = "No usable microphone or audio path detected; real-time processing blocked.",
  ),
  AUDIO_ANALYSIS_SUPPORTED(
    tierNumber = 1,
    title = "Tier 1: Audio Analysis Supported",
    summary = "FFT spectrum & noise monitoring supported; speaker feedback guard or BT latency blocks real-time ANC.",
  ),
  EXPERIMENTAL_NARROWBAND_SUPPORTED(
    tierNumber = 2,
    title = "Tier 2: Experimental Narrowband Supported",
    summary = "Wired headphones active (phone or inline mic): tonal frequency-tracked narrowband experimentation available.",
  ),
  FULL_DUPLEX_LOW_LATENCY_SUPPORTED(
    tierNumber = 3,
    title = "Tier 3: Full-Duplex Low-Latency Supported",
    summary = "External wired mic + wired headphone full-duplex AAudio low-latency path verified; lacks dual earcup error mic.",
  ),
  DUAL_REF_ERROR_MICS_AVAILABLE(
    tierNumber = 4,
    title = "Tier 4: Ref & Error Microphones Available",
    summary = "Multi-channel USB interface / dual external Ref + Error microphones detected; FxLMS research path unlocked.",
  ),
  EXPERIMENTALLY_VALIDATED_ANC(
    tierNumber = 5,
    title = "Tier 5: Experimentally Validated ANC",
    summary = "Dual Ref+Error mic setup with verified secondary-path & acoustic attenuation measurement.",
  ),
}

enum class AncFeasibilityStatus(val label: String, val isCandidateForExperimentalAnc: Boolean) {
  NOT_FEASIBLE_SPEAKER_FEEDBACK(
    label = "Blocked: No headphones connected (speaker feedback risk)",
    isCandidateForExperimentalAnc = false,
  ),
  NOT_FEASIBLE_BLUETOOTH_LATENCY(
    label = "Unsuitable: Bluetooth wireless buffering cannot achieve real-time ANC phase alignment",
    isCandidateForExperimentalAnc = false,
  ),
  LIMITED_BUILT_IN_MIC_DISTANCE(
    label = "Limited: Wired headphones with phone mic only (narrowband experimentation only)",
    isCandidateForExperimentalAnc = false,
  ),
  EXPERIMENTAL_CANDIDATE_WIRED_DUPLEX(
    label = "Experimental Candidate: Wired full-duplex path active (no internal earcup error mic)",
    isCandidateForExperimentalAnc = true,
  ),
  DUAL_MIC_FXLMS_RESEARCH_READY(
    label = "FxLMS Research Candidate: Dual external Reference + Error channels detected",
    isCandidateForExperimentalAnc = true,
  ),
  UNAVAILABLE_NO_INPUT(
    label = "Unavailable: No active audio input microphone detected",
    isCandidateForExperimentalAnc = false,
  ),
}

data class AudioEndpointInfo(
  val id: Int,
  val productName: String,
  val deviceType: Int,
  val deviceTypeName: String,
  val isInput: Boolean,
  val isOutput: Boolean,
  val transport: ConnectionTransport,
  val category: HeadphoneCategory,
  val sampleRatesHz: List<Int>,
  val channelCounts: List<Int>,
  val encodings: List<Int>,
  val address: String,
  val estimatedEndpointLatencyMs: Float,
  val isExternalHeadphone: Boolean,
)

data class AudioMicrophoneRouteInfo(
  val isUsingExternalHeadsetMic: Boolean,
  val isUsingPhoneInternalMic: Boolean,
  val hasDualExternalReferenceAndErrorMics: Boolean = false,
  val activeInputDevice: AudioEndpointInfo?,
  val routeVerificationNote: String,
  val physicalMicCount: Int,
)

data class DuplexCapabilityAssessment(
  val canRunSimultaneousInputOutput: Boolean,
  val simultaneousModeNote: String,
  val estimatedBasePipelineLatencyMs: Float,
  val ancFeasibility: AncFeasibilityStatus,
  val capabilityTier: HardwareCapabilityTier,
  val supportsNarrowbandAnc: Boolean,
  val supportsFxLmsResearch: Boolean,
  val limitations: List<String>,
)

data class AudioHardwareSnapshot(
  val outputs: List<AudioEndpointInfo>,
  val inputs: List<AudioEndpointInfo>,
  val primaryOutput: AudioEndpointInfo?,
  val primaryInput: AudioEndpointInfo?,
  val microphoneRoute: AudioMicrophoneRouteInfo,
  val hardwareOptimalSampleRateHz: Int,
  val hardwareOptimalFramesPerBuffer: Int,
  val supportsUnprocessedSource: Boolean,
  val duplexAssessment: DuplexCapabilityAssessment,
  val audioMode: Int,
  val isBluetoothScoOn: Boolean,
  val lastUpdatedMillis: Long,
)
