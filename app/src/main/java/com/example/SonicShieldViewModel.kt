package com.example

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audioengine.AudioEngineState
import com.example.audioengine.AudioEngineTelemetry
import com.example.audioengine.OutputRoutingMode
import com.example.calibration.CustomMixerPreset
import com.example.calibration.DeviceCalibrationProfile
import com.example.calibration.SonicShieldSettings
import com.example.devicemanager.AudioHardwareSnapshot
import com.example.dspengine.AdaptiveAudioConfig
import com.example.dspengine.DspRuntimeReport
import com.example.dspengine.OperatingMode
import com.example.monetization.EntitlementSnapshot
import com.example.monetization.FeatureId
import com.example.monetization.RewardedAdUiState
import com.example.noiseanalyzer.SpectrumSnapshot
import com.example.soundengine.SoundCatalog
import com.example.soundengine.SoundEngineStatus
import com.example.soundengine.SoundProfileDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class SonicShieldUiState(
  val hardware: AudioHardwareSnapshot,
  val telemetry: AudioEngineTelemetry,
  val dspReport: DspRuntimeReport,
  val settings: SonicShieldSettings,
  val calibrationProfiles: List<DeviceCalibrationProfile>,
  val customMixerPresets: List<CustomMixerPreset>,
  val soundStatus: SoundEngineStatus,
  val entitlement: EntitlementSnapshot,
  val adUiState: RewardedAdUiState,
  val billingNotice: String?,
  val paywallTargetFeature: FeatureId?,
  val isPaywallOpen: Boolean,
  val operatingMode: OperatingMode,
  val hasRecordPermission: Boolean,
  val hasBluetoothPermission: Boolean,
  val isCalibrating: Boolean,
  val calibrationStatusMessage: String?,
) {
  val isAnyAudioActive: Boolean
    get() = telemetry.state == AudioEngineState.RUNNING || soundStatus.isPlaying
}

class SonicShieldViewModel(application: Application) : AndroidViewModel(application) {

  private val app = application as SonicShieldApplication
  private val deviceManager = app.deviceManager
  private val audioEngine = app.audioEngine
  private val dspEngine = app.dspEngine
  private val noiseAnalyzer = app.noiseAnalyzer
  private val prefsRepo = app.preferencesRepository
  private val soundMixer = app.soundMixerEngine
  private val entitlementManager = app.entitlementManager
  private val billingManager = app.playBillingManager
  private val rewardedAdManager = app.rewardedAdManager

  private val selectedMode = MutableStateFlow(OperatingMode.NOISE_ANALYZER)
  private val permissionTick = MutableStateFlow(0)
  private val isCalibrating = MutableStateFlow(false)
  private val calibrationMessage = MutableStateFlow<String?>(null)
  private val paywallOpen = MutableStateFlow(false)
  private val paywallFeature = MutableStateFlow<FeatureId?>(null)

  /** Isolated 25 FPS FFT spectrum stream so navigation & transport chrome stay smooth. */
  val spectrumFlow: StateFlow<SpectrumSnapshot> = noiseAnalyzer.snapshot

  init {
    viewModelScope.launch {
      combine(deviceManager.snapshot, prefsRepo.settings) { hw, cfg -> hw to cfg }
        .collect { (hw, cfg) ->
          dspEngine.setHardwarePermissions(
            narrowbandPermitted = hw.duplexAssessment.supportsNarrowbandAnc,
            dualMicFxLmsPermitted = hw.duplexAssessment.supportsFxLmsResearch,
            reason = hw.duplexAssessment.ancFeasibility.label,
          )
          dspEngine.setAdaptiveConfig(
            AdaptiveAudioConfig(
              rumbleCutEnabled = cfg.adaptiveRumbleCutEnabled,
              speechClarityEnabled = cfg.adaptiveSpeechBoostEnabled,
              ambientAwarenessMixEnabled = cfg.adaptiveAmbientMixEnabled,
              outputCeiling = cfg.outputSafetyCeiling,
            ),
          )
          noiseAnalyzer.smoothingFactor = cfg.fftSmoothing
          noiseAnalyzer.peakHoldEnabled = cfg.showPeakHold
          noiseAnalyzer.logScaleEnabled = cfg.logFrequencyScale
          audioEngine.syncNativeDspState(dspEngine.buildNativeSyncState())
        }
    }

    viewModelScope.launch {
      combine(audioEngine.telemetry, soundMixer.status) { tel, snd -> tel to snd }
        .collect { (tel, snd) ->
          val micRunning = tel.state == AudioEngineState.RUNNING
          if (micRunning) {
            audioEngine.syncNativeDspState(dspEngine.buildNativeSyncState())
          } else if (tel.state == AudioEngineState.IDLE || tel.state == AudioEngineState.ERROR) {
            noiseAnalyzer.reset()
          }
          syncForegroundService(micRunning, snd.isPlaying)
        }
    }

    // Periodic 60s check so 24-hour rewarded unlocks expire cleanly while the app stays open
    viewModelScope.launch {
      while (true) {
        delay(60_000L)
        entitlementManager.refreshExpiration()
      }
    }
  }

  val uiState: StateFlow<SonicShieldUiState> =
    combine(
        listOf(
          deviceManager.snapshot,
          audioEngine.telemetry,
          prefsRepo.settings,
          prefsRepo.profiles,
          prefsRepo.mixerPresets,
          soundMixer.status,
          entitlementManager.snapshot,
          rewardedAdManager.uiState,
          billingManager.billingNotice,
          selectedMode,
          permissionTick,
          isCalibrating,
          calibrationMessage,
          paywallOpen,
          paywallFeature,
        ),
      ) { values ->
        val hw = values[0] as AudioHardwareSnapshot
        val tel = values[1] as AudioEngineTelemetry
        val settings = values[2] as SonicShieldSettings
        @Suppress("UNCHECKED_CAST")
        val profiles = values[3] as List<DeviceCalibrationProfile>
        @Suppress("UNCHECKED_CAST")
        val customPresets = values[4] as List<CustomMixerPreset>
        val soundStatus = values[5] as SoundEngineStatus
        val entitlement = values[6] as EntitlementSnapshot
        val adState = values[7] as RewardedAdUiState
        val billingNotice = values[8] as String?
        val mode = values[9] as OperatingMode
        val calibrating = values[11] as Boolean
        val calMsg = values[12] as String?
        val isPaywall = values[13] as Boolean
        val payFeature = values[14] as FeatureId?

        val running = tel.state == AudioEngineState.RUNNING
        val dspReport = dspEngine.buildRuntimeReport(isEngineRunning = running)

        SonicShieldUiState(
          hardware = hw,
          telemetry = tel,
          dspReport = dspReport,
          settings = settings,
          calibrationProfiles = profiles,
          customMixerPresets = customPresets,
          soundStatus = soundStatus,
          entitlement = entitlement,
          adUiState = adState,
          billingNotice = billingNotice,
          paywallTargetFeature = payFeature,
          isPaywallOpen = isPaywall,
          operatingMode = mode,
          hasRecordPermission = checkRecordPermission(),
          hasBluetoothPermission = checkBluetoothPermission(),
          isCalibrating = calibrating,
          calibrationStatusMessage = calMsg,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue =
          SonicShieldUiState(
            hardware = deviceManager.snapshot.value,
            telemetry = audioEngine.telemetry.value,
            dspReport = dspEngine.buildRuntimeReport(false),
            settings = prefsRepo.settings.value,
            calibrationProfiles = prefsRepo.profiles.value,
            customMixerPresets = prefsRepo.mixerPresets.value,
            soundStatus = soundMixer.status.value,
            entitlement = entitlementManager.snapshot.value,
            adUiState = rewardedAdManager.uiState.value,
            billingNotice = billingManager.billingNotice.value,
            paywallTargetFeature = null,
            isPaywallOpen = false,
            operatingMode = selectedMode.value,
            hasRecordPermission = checkRecordPermission(),
            hasBluetoothPermission = checkBluetoothPermission(),
            isCalibrating = false,
            calibrationStatusMessage = null,
          ),
      )

  fun onAppResumed() {
    entitlementManager.refreshExpiration()
    billingManager.startConnectionAndSync()
    rewardedAdManager.initializeIfEligible()
  }

  fun refreshPermissionsAndDevices() {
    deviceManager.refresh()
    permissionTick.value += 1
  }

  fun openPaywall(feature: FeatureId? = null) {
    paywallFeature.value = feature
    paywallOpen.value = true
    billingManager.queryLifetimeProductDetails()
    rewardedAdManager.loadRewardedAd()
  }

  fun dismissPaywall() {
    paywallOpen.value = false
    paywallFeature.value = null
  }

  fun launchLifetimePurchase(activity: Activity) {
    billingManager.launchLifetimePurchase(activity)
  }

  fun restorePurchases() {
    billingManager.restorePurchases(silent = false)
  }

  fun watchRewardedAdForUnlock(
    activity: Activity,
    onMessage: (String) -> Unit,
  ) {
    val activeAudio = uiState.value.isAnyAudioActive
    rewardedAdManager.showRewardedAd(
      activity = activity,
      isAudioPlaying = activeAudio,
      onBlocked = onMessage,
      onUnlocked = {
        dismissPaywall()
        onMessage("24-hour full Pro access unlocked.")
      },
    )
  }

  fun clearBillingNotice() {
    billingManager.clearNotice()
  }

  fun selectOperatingMode(mode: OperatingMode) {
    if (mode == OperatingMode.EXPERIMENTAL_ANC &&
      !entitlementManager.canAccess(FeatureId.EXPERIMENTAL_ANC_MODES)
    ) {
      openPaywall(FeatureId.EXPERIMENTAL_ANC_MODES)
      return
    }
    selectedMode.value = mode
    dspEngine.setOperatingMode(mode)
    val routing = routingForMode(mode)
    audioEngine.setOutputMode(routing)
    audioEngine.syncNativeDspState(dspEngine.buildNativeSyncState())
    if (mode == OperatingMode.STANDARD && audioEngine.telemetry.value.state == AudioEngineState.RUNNING) {
      audioEngine.pause()
    }
  }

  fun togglePlayPause() {
    val state = audioEngine.telemetry.value.state
    when (state) {
      AudioEngineState.RUNNING -> audioEngine.pause()
      AudioEngineState.PAUSED -> {
        audioEngine.resume()
        syncForegroundService(true, soundMixer.status.value.isPlaying)
      }
      AudioEngineState.IDLE,
      AudioEngineState.ERROR,
      AudioEngineState.STOPPING,
      AudioEngineState.STARTING -> startEngine()
    }
  }

  fun startEngine() {
    val mode = selectedMode.value
    if (mode == OperatingMode.EXPERIMENTAL_ANC &&
      !entitlementManager.canAccess(FeatureId.EXPERIMENTAL_ANC_MODES)
    ) {
      openPaywall(FeatureId.EXPERIMENTAL_ANC_MODES)
      return
    }
    dspEngine.setOperatingMode(mode)
    audioEngine.syncNativeDspState(dspEngine.buildNativeSyncState())
    val cfg = prefsRepo.settings.value
    val routing = routingForMode(mode)
    val started =
      audioEngine.start(
        outputMode = routing,
        preferredSampleRateHz = cfg.preferredSampleRateHz.takeIf { it > 0 },
        preferredFramesPerBuffer = cfg.framesPerBuffer,
      )
    if (started) {
      syncForegroundService(true, soundMixer.status.value.isPlaying)
    }
  }

  fun stopEngine() {
    isCalibrating.value = false
    audioEngine.stop()
    noiseAnalyzer.reset()
    syncForegroundService(false, soundMixer.status.value.isPlaying)
  }

  fun triggerLatencyProbe() {
    audioEngine.triggerLatencyLoopbackProbe()
  }

  // --- Sound Masking, Library, Mixer & Sleep Timer ---

  fun toggleSoundMaskingPlayPause() {
    if (soundMixer.status.value.isPlaying) {
      soundMixer.pause()
    } else {
      soundMixer.startOrResume()
    }
  }

  fun stopSoundMasking() {
    soundMixer.stop()
  }

  fun playSoundTrack(soundId: String) {
    val track = SoundCatalog.findTrack(soundId) ?: return
    if (track.isPremium && !entitlementManager.canAccess(FeatureId.FULL_SOUND_LIBRARY)) {
      openPaywall(FeatureId.FULL_SOUND_LIBRARY)
      return
    }
    soundMixer.playSingleTrack(soundId)
  }

  fun previewSoundTrack(soundId: String) {
    val track = SoundCatalog.findTrack(soundId) ?: return
    if (track.isPremium && !entitlementManager.canAccess(FeatureId.FULL_SOUND_LIBRARY)) {
      openPaywall(FeatureId.FULL_SOUND_LIBRARY)
      return
    }
    soundMixer.previewSound(soundId)
  }

  fun addSoundLayerToMixer(soundId: String) {
    val track = SoundCatalog.findTrack(soundId) ?: return
    if (track.isPremium && !entitlementManager.canAccess(FeatureId.FULL_SOUND_LIBRARY)) {
      openPaywall(FeatureId.FULL_SOUND_LIBRARY)
      return
    }
    val currentLayers = soundMixer.status.value.activeLayers
    val unlockedMulti = entitlementManager.canAccess(FeatureId.UNLIMITED_MIXER_LAYERS)
    if (!unlockedMulti && currentLayers.size >= 2 && currentLayers.none { it.soundId == soundId }) {
      openPaywall(FeatureId.UNLIMITED_MIXER_LAYERS)
      return
    }
    soundMixer.addOrSelectLayer(soundId, maxLayers = if (unlockedMulti) 6 else 2)
  }

  fun removeMixerLayer(soundId: String) {
    soundMixer.removeLayer(soundId)
  }

  fun setMixerLayerVolume(soundId: String, volume: Float) {
    soundMixer.setLayerVolume(soundId, volume)
  }

  fun toggleMixerLayerMute(soundId: String) {
    soundMixer.toggleLayerMute(soundId)
  }

  fun toggleMixerLayerSolo(soundId: String) {
    soundMixer.toggleLayerSolo(soundId)
  }

  fun setMaskingMasterVolume(volume: Float) {
    soundMixer.setMasterVolume(volume)
    prefsRepo.updateSettings { it.copy(maskerMasterVolume = volume) }
  }

  fun applySoundProfile(profile: SoundProfileDefinition, autoStart: Boolean = true) {
    if (profile.isPremium && !entitlementManager.canAccess(FeatureId.PREMIUM_SOUND_PROFILES)) {
      openPaywall(FeatureId.PREMIUM_SOUND_PROFILES)
      return
    }
    soundMixer.applyProfile(profile, autoStart)
  }

  fun saveCurrentMixAsPreset(name: String) {
    if (!entitlementManager.canAccess(FeatureId.CUSTOM_MIXER_PRESETS) &&
      prefsRepo.mixerPresets.value.isNotEmpty()
    ) {
      openPaywall(FeatureId.CUSTOM_MIXER_PRESETS)
      return
    }
    val layers = soundMixer.status.value.activeLayers.associate { it.soundId to it.volume }
    if (layers.isEmpty()) return
    val cleanName = name.trim().ifBlank { "Mix ${prefsRepo.mixerPresets.value.size + 1}" }
    prefsRepo.saveMixerPreset(
      CustomMixerPreset(
        id = UUID.randomUUID().toString(),
        name = cleanName,
        layers = layers,
        createdAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  fun applyCustomMixerPreset(preset: CustomMixerPreset) {
    val hasPremiumTracks = preset.layers.keys.any { SoundCatalog.findTrack(it)?.isPremium == true }
    if (hasPremiumTracks && !entitlementManager.canAccess(FeatureId.FULL_SOUND_LIBRARY)) {
      openPaywall(FeatureId.FULL_SOUND_LIBRARY)
      return
    }
    soundMixer.applyCustomLayers(preset.layers, autoStart = true)
  }

  fun deleteCustomMixerPreset(id: String) {
    prefsRepo.deleteMixerPreset(id)
  }

  fun toggleFavoriteSound(soundId: String) {
    prefsRepo.toggleFavoriteSound(soundId)
  }

  fun startSleepTimer(minutes: Int) {
    soundMixer.startSleepTimer(minutes)
    if (minutes > 0) {
      prefsRepo.updateSettings { it.copy(defaultSleepTimerMinutes = minutes) }
    }
  }

  fun cancelSleepTimer() {
    soundMixer.cancelSleepTimer()
  }

  fun runCalibrationAndSave() {
    if (!entitlementManager.canAccess(FeatureId.CALIBRATION_SUITE)) {
      openPaywall(FeatureId.CALIBRATION_SUITE)
      return
    }
    if (!checkRecordPermission()) {
      calibrationMessage.value = "Grant microphone permission before calibrating."
      return
    }
    if (isCalibrating.value) return

    viewModelScope.launch {
      isCalibrating.value = true
      calibrationMessage.value = "Sampling ambient noise floor and AAudio round-trip timing..."
      selectOperatingMode(OperatingMode.CALIBRATION)
      if (audioEngine.telemetry.value.state != AudioEngineState.RUNNING) {
        startEngine()
        delay(300L)
      }
      audioEngine.triggerLatencyLoopbackProbe()
      delay(650L)

      val hw = deviceManager.snapshot.value
      val tel = audioEngine.telemetry.value
      val spec = noiseAnalyzer.snapshot.value
      val out = hw.primaryOutput

      val measuredLatency =
        tel.latency.measuredLoopbackProbeMs
          ?: tel.latency.measuredTimestampOffsetMs
          ?: tel.latency.hardwareNominalRoundTripMs

      val deviceKey =
        out?.let { "${it.deviceType}_${it.productName}" } ?: "builtin_speaker_default"
      val profile =
        DeviceCalibrationProfile(
          deviceKey = deviceKey,
          deviceName = out?.productName ?: "Built-in Speaker",
          transportLabel = out?.transport?.label ?: "Built-in Hardware",
          measuredLatencyMs = measuredLatency,
          ambientNoiseFloorDbfs = spec.overallRmsDbfs.coerceIn(-96f, 0f),
          acousticTransferRatio = tel.latency.probeConfidence,
          acousticCancellationVerified = false,
          calibratedAtMillis = System.currentTimeMillis(),
          notes = hw.duplexAssessment.capabilityTier.title,
        )

      prefsRepo.saveCalibrationProfile(profile)
      isCalibrating.value = false
      calibrationMessage.value =
        "Saved profile for ${profile.deviceName}: ${String.format(Locale.US, "%.1f", measuredLatency)} ms (${tel.diagnostics.backend.label}), ${String.format(Locale.US, "%.1f", profile.ambientNoiseFloorDbfs)} dBFS floor."
    }
  }

  fun shareAppSummaryIntent(): Intent {
    val shareBody =
      """
      SonicShield 2.2 — Offline Audio, Sound Masking & Experimental ANC Workbench
      
      • Native C++ AAudio low-latency full-duplex engine & latency diagnostics
      • Offline procedural White, Pink & Brown noise + layered ambient mixer
      • 1024-pt Radix-2 FFT spectrum & environmental noise classifier
      • Experimental narrowband ANC & gated FxLMS workbench
      • 100% on-device audio processing — zero audio ever leaves your phone
      """.trimIndent()

    val sendIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "SonicShield — Offline Audio & Sound Shield App")
        putExtra(Intent.EXTRA_TEXT, shareBody)
      }
    return Intent.createChooser(sendIntent, "Share SonicShield")
  }

  fun shareOfflineApk(onResult: (Result<Intent>) -> Unit) {
    viewModelScope.launch {
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            val sourcePath = app.applicationInfo.sourceDir
            val sourceFile = File(sourcePath)
            require(sourceFile.exists() && sourceFile.canRead()) {
              "APK package is unavailable on this build."
            }
            val shareDir = File(app.cacheDir, "shared_apk").apply { mkdirs() }
            val exportApk = File(shareDir, "SonicShield-v${BuildConfig.VERSION_NAME}.apk")
            sourceFile.copyTo(exportApk, overwrite = true)

            val uri =
              FileProvider.getUriForFile(
                app,
                "${app.packageName}.fileprovider",
                exportApk,
              )
            val intent =
              Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "SonicShield v${BuildConfig.VERSION_NAME} Installer")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
              }
            Intent.createChooser(intent, "Share SonicShield APK Offline")
          }
        }
      onResult(result)
    }
  }

  fun updateSettings(transform: (SonicShieldSettings) -> SonicShieldSettings) {
    prefsRepo.updateSettings(transform)
  }

  fun deleteCalibrationProfile(deviceKey: String) {
    prefsRepo.deleteCalibrationProfile(deviceKey)
  }

  fun clearAllCalibrations() {
    prefsRepo.clearAllCalibrations()
  }

  private fun syncForegroundService(micRunning: Boolean, maskingPlaying: Boolean) {
    val label =
      when {
        micRunning && maskingPlaying -> "${selectedMode.value.shortLabel} + Masker"
        micRunning -> selectedMode.value.label
        maskingPlaying -> "Sound Masking"
        else -> "Idle"
      }
    runCatching {
      SonicShieldForegroundService.startOrUpdate(
        context = app,
        modeLabel = label,
        micActive = micRunning,
        maskingActive = maskingPlaying,
      )
    }
  }

  private fun routingForMode(mode: OperatingMode): OutputRoutingMode =
    when (mode) {
      OperatingMode.NOISE_ANALYZER,
      OperatingMode.CALIBRATION,
      OperatingMode.STANDARD -> OutputRoutingMode.ANALYSIS_ONLY_SILENT_OUTPUT
      OperatingMode.ADAPTIVE_AUDIO,
      OperatingMode.EXPERIMENTAL_ANC -> OutputRoutingMode.PROCESSED_OUTPUT
    }

  private fun checkRecordPermission(): Boolean =
    ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  private fun checkBluetoothPermission(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
}
