package com.example

import android.app.Application
import com.example.audioengine.AudioPipelineEngine
import com.example.calibration.LocalPreferencesRepository
import com.example.devicemanager.AndroidAudioDeviceManager
import com.example.dspengine.SonicShieldDspEngine
import com.example.monetization.EntitlementManager
import com.example.monetization.PlayBillingManager
import com.example.monetization.RewardedAdManager
import com.example.monetization.SharedPreferencesEntitlementStore
import com.example.noiseanalyzer.RealTimeNoiseAnalyzer
import com.example.soundengine.SoundMixerEngine

/**
 * Holds the single offline audio, sound-masking, and monetization dependency graph so
 * backgrounding and reopening the UI preserves live DSP, masking playback, and entitlements cleanly.
 */
class SonicShieldApplication : Application() {

  lateinit var preferencesRepository: LocalPreferencesRepository
    private set

  lateinit var deviceManager: AndroidAudioDeviceManager
    private set

  lateinit var noiseAnalyzer: RealTimeNoiseAnalyzer
    private set

  lateinit var dspEngine: SonicShieldDspEngine
    private set

  lateinit var audioEngine: AudioPipelineEngine
    private set

  lateinit var soundMixerEngine: SoundMixerEngine
    private set

  lateinit var entitlementManager: EntitlementManager
    private set

  lateinit var playBillingManager: PlayBillingManager
    private set

  lateinit var rewardedAdManager: RewardedAdManager
    private set

  override fun onCreate() {
    super.onCreate()
    preferencesRepository = LocalPreferencesRepository(this)
    deviceManager = AndroidAudioDeviceManager(this)
    noiseAnalyzer = RealTimeNoiseAnalyzer()
    dspEngine = SonicShieldDspEngine(noiseAnalyzer)
    audioEngine = AudioPipelineEngine(this, deviceManager)
    audioEngine.setProcessor(dspEngine)

    soundMixerEngine = SoundMixerEngine(this)
    soundMixerEngine.setMasterVolume(preferencesRepository.settings.value.maskerMasterVolume)

    entitlementManager = EntitlementManager(SharedPreferencesEntitlementStore(this))
    playBillingManager = PlayBillingManager(this, entitlementManager)
    playBillingManager.startConnectionAndSync()

    rewardedAdManager = RewardedAdManager(this, entitlementManager)
    rewardedAdManager.initializeIfEligible()
  }
}
