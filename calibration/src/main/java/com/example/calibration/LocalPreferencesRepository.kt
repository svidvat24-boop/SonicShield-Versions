package com.example.calibration

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Strictly local SharedPreferences storage for SonicShield settings, calibration profiles,
 * sound favorites, and custom sound mixer presets. Audio data never leaves the device.
 */
class LocalPreferencesRepository(context: Context) {

  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _settings = MutableStateFlow(loadSettings())
  val settings: StateFlow<SonicShieldSettings> = _settings.asStateFlow()

  private val _profiles = MutableStateFlow(loadProfiles())
  val profiles: StateFlow<List<DeviceCalibrationProfile>> = _profiles.asStateFlow()

  private val _mixerPresets = MutableStateFlow(loadMixerPresets())
  val mixerPresets: StateFlow<List<CustomMixerPreset>> = _mixerPresets.asStateFlow()

  fun updateSettings(transform: (SonicShieldSettings) -> SonicShieldSettings) {
    val updated = transform(_settings.value)
    val clamped =
      updated.copy(
        framesPerBuffer = updated.framesPerBuffer.coerceIn(128, 2048),
        fftSmoothing = updated.fftSmoothing.coerceIn(0.15f, 0.85f),
        outputSafetyCeiling = updated.outputSafetyCeiling.coerceIn(0.05f, 0.35f),
        maskerMasterVolume = updated.maskerMasterVolume.coerceIn(0.05f, 1.0f),
        defaultSleepTimerMinutes = updated.defaultSleepTimerMinutes.coerceIn(5, 180),
      )
    _settings.value = clamped
    saveSettings(clamped)
  }

  fun toggleFavoriteSound(soundId: String) {
    updateSettings { current ->
      val next = current.favoriteSoundIds.toMutableSet()
      if (!next.add(soundId)) {
        next.remove(soundId)
      }
      current.copy(favoriteSoundIds = next)
    }
  }

  fun saveMixerPreset(preset: CustomMixerPreset) {
    val filtered = _mixerPresets.value.filterNot { it.id == preset.id }
    val updated = listOf(preset) + filtered
    _mixerPresets.value = updated
    persistMixerPresets(updated)
  }

  fun deleteMixerPreset(id: String) {
    val updated = _mixerPresets.value.filterNot { it.id == id }
    _mixerPresets.value = updated
    persistMixerPresets(updated)
  }

  fun saveCalibrationProfile(profile: DeviceCalibrationProfile) {
    val existing = _profiles.value.filterNot { it.deviceKey == profile.deviceKey }
    val updated = listOf(profile) + existing
    _profiles.value = updated
    persistProfiles(updated)
  }

  fun deleteCalibrationProfile(deviceKey: String) {
    val updated = _profiles.value.filterNot { it.deviceKey == deviceKey }
    _profiles.value = updated
    persistProfiles(updated)
  }

  fun clearAllCalibrations() {
    _profiles.value = emptyList()
    prefs.edit().remove(KEY_PROFILES).apply()
  }

  private fun loadSettings(): SonicShieldSettings {
    val themeName = prefs.getString("theme_preference", ThemePreference.DARK.name)
    val theme =
      runCatching { ThemePreference.valueOf(themeName ?: ThemePreference.DARK.name) }
        .getOrDefault(ThemePreference.DARK)
    val favorites =
      prefs.getStringSet("favorite_sound_ids", setOf("pink_noise", "soft_rain"))
        ?: setOf("pink_noise", "soft_rain")
    return SonicShieldSettings(
      themePreference = theme,
      preferredSampleRateHz = prefs.getInt("sample_rate", 0),
      framesPerBuffer = prefs.getInt("frames_per_buffer", 256),
      fftSmoothing = prefs.getFloat("fft_smoothing", 0.55f),
      showPeakHold = prefs.getBoolean("show_peak_hold", true),
      logFrequencyScale = prefs.getBoolean("log_frequency_scale", true),
      outputSafetyCeiling = prefs.getFloat("output_ceiling", 0.22f),
      adaptiveRumbleCutEnabled = prefs.getBoolean("adaptive_rumble_cut", true),
      adaptiveSpeechBoostEnabled = prefs.getBoolean("adaptive_speech_boost", true),
      adaptiveAmbientMixEnabled = prefs.getBoolean("adaptive_ambient_mix", true),
      maskerMasterVolume = prefs.getFloat("masker_master_volume", 0.65f),
      favoriteSoundIds = favorites.toSet(),
      defaultSleepTimerMinutes = prefs.getInt("default_sleep_timer_min", 30),
    )
  }

  private fun saveSettings(s: SonicShieldSettings) {
    prefs
      .edit()
      .putString("theme_preference", s.themePreference.name)
      .putInt("sample_rate", s.preferredSampleRateHz)
      .putInt("frames_per_buffer", s.framesPerBuffer)
      .putFloat("fft_smoothing", s.fftSmoothing)
      .putBoolean("show_peak_hold", s.showPeakHold)
      .putBoolean("log_frequency_scale", s.logFrequencyScale)
      .putFloat("output_ceiling", s.outputSafetyCeiling)
      .putBoolean("adaptive_rumble_cut", s.adaptiveRumbleCutEnabled)
      .putBoolean("adaptive_speech_boost", s.adaptiveSpeechBoostEnabled)
      .putBoolean("adaptive_ambient_mix", s.adaptiveAmbientMixEnabled)
      .putFloat("masker_master_volume", s.maskerMasterVolume)
      .putStringSet("favorite_sound_ids", s.favoriteSoundIds)
      .putInt("default_sleep_timer_min", s.defaultSleepTimerMinutes)
      .apply()
  }

  private fun loadProfiles(): List<DeviceCalibrationProfile> {
    val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
          for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            add(
              DeviceCalibrationProfile(
                deviceKey = obj.getString("deviceKey"),
                deviceName = obj.getString("deviceName"),
                transportLabel = obj.getString("transportLabel"),
                measuredLatencyMs = obj.getDouble("measuredLatencyMs").toFloat(),
                ambientNoiseFloorDbfs = obj.getDouble("ambientNoiseFloorDbfs").toFloat(),
                acousticTransferRatio = obj.getDouble("acousticTransferRatio").toFloat(),
                acousticCancellationVerified =
                  obj.optBoolean("acousticCancellationVerified", false),
                calibratedAtMillis = obj.getLong("calibratedAtMillis"),
                notes = obj.optString("notes", ""),
              ),
            )
          }
        }
      }
      .getOrDefault(emptyList())
  }

  private fun persistProfiles(list: List<DeviceCalibrationProfile>) {
    val arr = JSONArray()
    list.forEach { p ->
      arr.put(
        JSONObject().apply {
          put("deviceKey", p.deviceKey)
          put("deviceName", p.deviceName)
          put("transportLabel", p.transportLabel)
          put("measuredLatencyMs", p.measuredLatencyMs.toDouble())
          put("ambientNoiseFloorDbfs", p.ambientNoiseFloorDbfs.toDouble())
          put("acousticTransferRatio", p.acousticTransferRatio.toDouble())
          put("acousticCancellationVerified", p.acousticCancellationVerified)
          put("calibratedAtMillis", p.calibratedAtMillis)
          put("notes", p.notes)
        },
      )
    }
    prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
  }

  private fun loadMixerPresets(): List<CustomMixerPreset> {
    val raw = prefs.getString(KEY_MIXER_PRESETS, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
          for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val layersObj = obj.getJSONObject("layers")
            val layerMap = buildMap {
              val keys = layersObj.keys()
              while (keys.hasNext()) {
                val k = keys.next()
                put(k, layersObj.getDouble(k).toFloat().coerceIn(0f, 1f))
              }
            }
            add(
              CustomMixerPreset(
                id = obj.getString("id"),
                name = obj.getString("name"),
                layers = layerMap,
                createdAtMillis = obj.optLong("createdAtMillis", 0L),
              ),
            )
          }
        }
      }
      .getOrDefault(emptyList())
  }

  private fun persistMixerPresets(list: List<CustomMixerPreset>) {
    val arr = JSONArray()
    list.forEach { preset ->
      val layersObj = JSONObject()
      preset.layers.forEach { (soundId, vol) -> layersObj.put(soundId, vol.toDouble()) }
      arr.put(
        JSONObject().apply {
          put("id", preset.id)
          put("name", preset.name)
          put("layers", layersObj)
          put("createdAtMillis", preset.createdAtMillis)
        },
      )
    }
    prefs.edit().putString(KEY_MIXER_PRESETS, arr.toString()).apply()
  }

  companion object {
    private const val PREFS_NAME = "sonicshield_offline_prefs"
    private const val KEY_PROFILES = "calibration_profiles_json"
    private const val KEY_MIXER_PRESETS = "custom_mixer_presets_json"
  }
}
