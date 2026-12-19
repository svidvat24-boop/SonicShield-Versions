package com.example.devicemanager

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDeviceClassifierTest {

  private fun endpoint(
    id: Int,
    type: Int,
    isInput: Boolean,
    isOutput: Boolean,
    channels: List<Int> = listOf(1, 2),
    name: String = "TestDevice",
  ): AudioEndpointInfo =
    AudioEndpointInfo(
      id = id,
      productName = name,
      deviceType = type,
      deviceTypeName = AudioDeviceClassifier.deviceTypeName(type),
      isInput = isInput,
      isOutput = isOutput,
      transport = AudioDeviceClassifier.classifyTransport(type),
      category = AudioDeviceClassifier.classifyCategory(type, isInput),
      sampleRatesHz = listOf(48000),
      channelCounts = channels,
      encodings = listOf(),
      address = "",
      estimatedEndpointLatencyMs = AudioDeviceClassifier.estimateEndpointLatencyMs(type, 48000, 256),
      isExternalHeadphone = AudioDeviceClassifier.isExternalHeadphoneType(type),
    )

  @Test
  fun `wired headphones without inline mic classify as Tier 2 narrowband experimental`() {
    val wiredOut = endpoint(1, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, isInput = false, isOutput = true)
    val builtInSpeaker = endpoint(2, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, isInput = false, isOutput = true)
    val builtInMic = endpoint(3, AudioDeviceInfo.TYPE_BUILTIN_MIC, isInput = true, isOutput = false)

    val primaryOut = AudioDeviceClassifier.selectPrimaryOutput(listOf(builtInSpeaker, wiredOut))
    val primaryIn = AudioDeviceClassifier.selectPrimaryInput(listOf(builtInMic), primaryOut)
    val assessment =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(primaryOut, primaryIn, 48000, 256)

    assertEquals(wiredOut.id, primaryOut?.id)
    assertEquals(builtInMic.id, primaryIn?.id)
    assertTrue(assessment.canRunSimultaneousInputOutput)
    assertEquals(HardwareCapabilityTier.EXPERIMENTAL_NARROWBAND_SUPPORTED, assessment.capabilityTier)
    assertTrue(assessment.supportsNarrowbandAnc)
    assertFalse(assessment.supportsFxLmsResearch)
  }

  @Test
  fun `wired headset with mic routes external mic and qualifies as Tier 3 full duplex`() {
    val headsetOut = endpoint(10, AudioDeviceInfo.TYPE_WIRED_HEADSET, isInput = false, isOutput = true)
    val headsetIn = endpoint(11, AudioDeviceInfo.TYPE_WIRED_HEADSET, isInput = true, isOutput = false)
    val builtInMic = endpoint(12, AudioDeviceInfo.TYPE_BUILTIN_MIC, isInput = true, isOutput = false)

    val primaryOut = AudioDeviceClassifier.selectPrimaryOutput(listOf(headsetOut))
    val primaryIn = AudioDeviceClassifier.selectPrimaryInput(listOf(builtInMic, headsetIn), primaryOut)
    val assessment =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(primaryOut, primaryIn, 48000, 192)

    assertEquals(headsetIn.id, primaryIn?.id)
    assertEquals(HardwareCapabilityTier.FULL_DUPLEX_LOW_LATENCY_SUPPORTED, assessment.capabilityTier)
    assertEquals(AncFeasibilityStatus.EXPERIMENTAL_CANDIDATE_WIRED_DUPLEX, assessment.ancFeasibility)
    assertFalse(assessment.supportsFxLmsResearch)
  }

  @Test
  fun `usb c earphones with inline mic qualify as Tier 3 full duplex candidate`() {
    val usbOut = endpoint(15, AudioDeviceInfo.TYPE_USB_HEADSET, isInput = false, isOutput = true)
    val usbIn = endpoint(16, AudioDeviceInfo.TYPE_USB_HEADSET, isInput = true, isOutput = false)
    val builtInMic = endpoint(17, AudioDeviceInfo.TYPE_BUILTIN_MIC, isInput = true, isOutput = false)

    val primaryOut = AudioDeviceClassifier.selectPrimaryOutput(listOf(usbOut))
    val primaryIn = AudioDeviceClassifier.selectPrimaryInput(listOf(builtInMic, usbIn), primaryOut)
    val assessment =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(primaryOut, primaryIn, 48000, 256)

    assertEquals(HeadphoneCategory.USB_C_EARPHONES, primaryOut?.category)
    assertEquals(usbIn.id, primaryIn?.id)
    assertEquals(HardwareCapabilityTier.FULL_DUPLEX_LOW_LATENCY_SUPPORTED, assessment.capabilityTier)
  }

  @Test
  fun `usb audio interface with dual channels unlocks Tier 4 and Tier 5 when validated`() {
    val usbOut = endpoint(40, AudioDeviceInfo.TYPE_USB_DEVICE, isInput = false, isOutput = true, channels = listOf(2))
    val usbIn = endpoint(41, AudioDeviceInfo.TYPE_USB_DEVICE, isInput = true, isOutput = false, channels = listOf(2))

    val hasDual = AudioDeviceClassifier.hasDualExternalReferenceAndErrorMics(listOf(usbIn))
    assertTrue(hasDual)

    val tier4 =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(
        primaryOutput = usbOut,
        primaryInput = usbIn,
        sampleRateHz = 48000,
        framesPerBuffer = 128,
        hasDualRefAndErrorMics = hasDual,
        experimentallyValidatedAnc = false,
      )
    assertEquals(HardwareCapabilityTier.DUAL_REF_ERROR_MICS_AVAILABLE, tier4.capabilityTier)
    assertTrue(tier4.supportsFxLmsResearch)

    val tier5 =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(
        primaryOutput = usbOut,
        primaryInput = usbIn,
        sampleRateHz = 48000,
        framesPerBuffer = 128,
        hasDualRefAndErrorMics = hasDual,
        experimentallyValidatedAnc = true,
      )
    assertEquals(HardwareCapabilityTier.EXPERIMENTALLY_VALIDATED_ANC, tier5.capabilityTier)
  }

  @Test
  fun `bluetooth headphones classify as Tier 1 analysis only and block ANC`() {
    val btOut = endpoint(20, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, isInput = false, isOutput = true)
    val builtInMic = endpoint(21, AudioDeviceInfo.TYPE_BUILTIN_MIC, isInput = true, isOutput = false)

    val assessment =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(btOut, builtInMic, 48000, 256)

    assertTrue(assessment.canRunSimultaneousInputOutput)
    assertEquals(HardwareCapabilityTier.AUDIO_ANALYSIS_SUPPORTED, assessment.capabilityTier)
    assertEquals(AncFeasibilityStatus.NOT_FEASIBLE_BLUETOOTH_LATENCY, assessment.ancFeasibility)
    assertFalse(assessment.supportsNarrowbandAnc)
    assertFalse(assessment.supportsFxLmsResearch)
    assertTrue(assessment.estimatedBasePipelineLatencyMs > 100f)
  }

  @Test
  fun `no headphones classifies as Tier 1 and no mic classifies as Tier 6 unsupported`() {
    val speaker = endpoint(30, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, isInput = false, isOutput = true)
    val builtInMic = endpoint(31, AudioDeviceInfo.TYPE_BUILTIN_MIC, isInput = true, isOutput = false)

    val speakerOnly =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(speaker, builtInMic, 48000, 256)
    assertFalse(speakerOnly.canRunSimultaneousInputOutput)
    assertEquals(HardwareCapabilityTier.AUDIO_ANALYSIS_SUPPORTED, speakerOnly.capabilityTier)

    val noMic =
      AudioDeviceClassifier.evaluateDuplexAndAncFeasibility(speaker, null, 48000, 256)
    assertFalse(noMic.canRunSimultaneousInputOutput)
    assertEquals(HardwareCapabilityTier.UNSUPPORTED_CONFIGURATION, noMic.capabilityTier)
  }
}
