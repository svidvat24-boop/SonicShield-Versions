package com.example.soundengine

enum class SoundCategory(val label: String) {
  ALL("All"),
  MASKING("Noise Masking"),
  RAIN_WATER("Rain & Water"),
  WIND_ATMOSPHERE("Wind & Nature"),
  AMBIENT_DRONE("Ambient Drones"),
  FOCUS_TONE("Focus"),
}

enum class SynthesisType {
  WHITE_NOISE,
  PINK_NOISE,
  BROWN_NOISE,
  SOFT_RAIN,
  HEAVY_RAIN,
  OCEAN_SURF,
  ALPINE_WIND,
  MOUNTAIN_STREAM,
  CABIN_DRONE,
  FAN_AIRFLOW,
  WARM_ANALOG_HUM,
  NIGHT_CRICKETS,
  FOCUS_40HZ,
}

data class SoundTrackDefinition(
  val id: String,
  val title: String,
  val subtitle: String,
  val category: SoundCategory,
  val synthesisType: SynthesisType,
  val isPremium: Boolean,
  val description: String,
)

data class SoundProfileDefinition(
  val id: String,
  val title: String,
  val subtitle: String,
  val isPremium: Boolean,
  val layers: Map<String, Float>,
)

data class MixerLayerState(
  val soundId: String,
  val volume: Float,
  val muted: Boolean = false,
  val solo: Boolean = false,
)

enum class SleepTimerDuration(val minutes: Int, val label: String) {
  OFF(0, "Off"),
  MIN_15(15, "15 min"),
  MIN_30(30, "30 min"),
  MIN_45(45, "45 min"),
  MIN_60(60, "60 min"),
  MIN_90(90, "90 min"),
}

data class SoundEngineStatus(
  val isPlaying: Boolean = false,
  val isPaused: Boolean = false,
  val previewSoundId: String? = null,
  val masterVolume: Float = 0.65f,
  val activeLayers: List<MixerLayerState> =
    listOf(MixerLayerState(soundId = "pink_noise", volume = 0.58f)),
  val activeProfileId: String? = "profile_focus",
  val sleepTimerTotalSeconds: Int = 0,
  val sleepTimerRemainingSeconds: Int = 0,
  val isSleepTimerFadingOut: Boolean = false,
  val sampleRateHz: Int = 44100,
  val lastError: String? = null,
)

object SoundCatalog {

  val tracks: List<SoundTrackDefinition> =
    listOf(
      SoundTrackDefinition(
        id = "white_noise",
        title = "White Noise",
        subtitle = "Broadband Acoustic Mask",
        category = SoundCategory.MASKING,
        synthesisType = SynthesisType.WHITE_NOISE,
        isPremium = false,
        description = "Flat-spectrum masking floor for sudden office chatter and transient sounds.",
      ),
      SoundTrackDefinition(
        id = "pink_noise",
        title = "Pink Noise",
        subtitle = "Balanced -3 dB/Oct Shield",
        category = SoundCategory.MASKING,
        synthesisType = SynthesisType.PINK_NOISE,
        isPremium = false,
        description = "Natural equal-energy-per-octave masking tailored for long focus and rest.",
      ),
      SoundTrackDefinition(
        id = "brown_noise",
        title = "Brown Noise",
        subtitle = "Deep Warm Low-End",
        category = SoundCategory.MASKING,
        synthesisType = SynthesisType.BROWN_NOISE,
        isPremium = false,
        description = "Deep sub-bass emphasis ideal for masking HVAC rumble, traffic, and engine hum.",
      ),
      SoundTrackDefinition(
        id = "soft_rain",
        title = "Light Rain",
        subtitle = "Gentle Window Raindrops",
        category = SoundCategory.RAIN_WATER,
        synthesisType = SynthesisType.SOFT_RAIN,
        isPremium = false,
        description = "Procedural mist bed textured with soft stochastic droplet transients.",
      ),
      SoundTrackDefinition(
        id = "fan_airflow",
        title = "Studio Fan",
        subtitle = "Steady Mechanical Draft",
        category = SoundCategory.WIND_ATMOSPHERE,
        synthesisType = SynthesisType.FAN_AIRFLOW,
        isPremium = false,
        description = "Band-limited airflow hum with subtle cyclic blade shimmer.",
      ),
      SoundTrackDefinition(
        id = "heavy_rain",
        title = "Monsoon Canopy",
        subtitle = "Dense Layered Downpour",
        category = SoundCategory.RAIN_WATER,
        synthesisType = SynthesisType.HEAVY_RAIN,
        isPremium = true,
        description = "Full-bodied rainfall bed blending high splash texture and warm roof resonance.",
      ),
      SoundTrackDefinition(
        id = "ocean_surf",
        title = "Deep Ocean Surf",
        subtitle = "Slow Rolling Coastal Swell",
        category = SoundCategory.RAIN_WATER,
        synthesisType = SynthesisType.OCEAN_SURF,
        isPremium = true,
        description = "Organic tidal swell envelope cresting from deep surf into delicate foam hiss.",
      ),
      SoundTrackDefinition(
        id = "alpine_wind",
        title = "Alpine Ridge Wind",
        subtitle = "Sweeping Atmospheric Breeze",
        category = SoundCategory.WIND_ATMOSPHERE,
        synthesisType = SynthesisType.ALPINE_WIND,
        isPremium = true,
        description = "Dual drifting resonant filters emulating wind across high stone ridges.",
      ),
      SoundTrackDefinition(
        id = "mountain_stream",
        title = "Mountain Stream",
        subtitle = "Clear Babbling Brook",
        category = SoundCategory.RAIN_WATER,
        synthesisType = SynthesisType.MOUNTAIN_STREAM,
        isPremium = true,
        description = "Sparkling mid-frequency water currents over a mellow riverbed wash.",
      ),
      SoundTrackDefinition(
        id = "cabin_drone",
        title = "Cabin Sanctuary",
        subtitle = "Sub-Bass Commute Mask",
        category = SoundCategory.AMBIENT_DRONE,
        synthesisType = SynthesisType.CABIN_DRONE,
        isPremium = true,
        description = "Warm filtered fuselage drone crafted to stabilize long flights and train rides.",
      ),
      SoundTrackDefinition(
        id = "warm_analog_hum",
        title = "Analog Tape Floor",
        subtitle = "Mellow Harmonic Room Tone",
        category = SoundCategory.AMBIENT_DRONE,
        synthesisType = SynthesisType.WARM_ANALOG_HUM,
        isPremium = true,
        description = "Intimate warm studio tone with ultra-gentle low harmonics.",
      ),
      SoundTrackDefinition(
        id = "night_crickets",
        title = "Night Meadow",
        subtitle = "Nocturnal Breeze & Crickets",
        category = SoundCategory.WIND_ATMOSPHERE,
        synthesisType = SynthesisType.NIGHT_CRICKETS,
        isPremium = true,
        description = "Quiet evening air accented with soft spaced nocturnal pulses.",
      ),
      SoundTrackDefinition(
        id = "focus_40hz",
        title = "40 Hz Focus Pulse",
        subtitle = "Gamma-Modulated Pink Field",
        category = SoundCategory.FOCUS_TONE,
        synthesisType = SynthesisType.FOCUS_40HZ,
        isPremium = true,
        description = "Velvet pink noise gently modulated by a subtle 40 Hz acoustic pulse.",
      ),
    )

  val profiles: List<SoundProfileDefinition> =
    listOf(
      SoundProfileDefinition(
        id = "profile_focus",
        title = "Focus",
        subtitle = "Balanced pink + fan airflow",
        isPremium = false,
        layers = mapOf("pink_noise" to 0.56f, "fan_airflow" to 0.24f),
      ),
      SoundProfileDefinition(
        id = "profile_deep_sleep",
        title = "Deep Sleep",
        subtitle = "Warm brown noise + soft rain",
        isPremium = false,
        layers = mapOf("brown_noise" to 0.70f, "soft_rain" to 0.28f),
      ),
      SoundProfileDefinition(
        id = "profile_study",
        title = "Study Mask",
        subtitle = "Crisp white + pink isolation",
        isPremium = false,
        layers = mapOf("pink_noise" to 0.52f, "white_noise" to 0.28f),
      ),
      SoundProfileDefinition(
        id = "profile_commute",
        title = "Commute Shield",
        subtitle = "Cabin drone + brown low-end",
        isPremium = true,
        layers = mapOf("cabin_drone" to 0.62f, "brown_noise" to 0.44f),
      ),
      SoundProfileDefinition(
        id = "profile_tinnitus_ease",
        title = "Tinnitus Ease",
        subtitle = "Pink bed + mountain stream",
        isPremium = true,
        layers = mapOf("pink_noise" to 0.44f, "mountain_stream" to 0.46f),
      ),
      SoundProfileDefinition(
        id = "profile_storm",
        title = "Storm Sanctuary",
        subtitle = "Monsoon + ocean surf + brown",
        isPremium = true,
        layers = mapOf("heavy_rain" to 0.64f, "ocean_surf" to 0.36f, "brown_noise" to 0.24f),
      ),
    )

  fun findTrack(id: String): SoundTrackDefinition? = tracks.firstOrNull { it.id == id }

  fun findProfile(id: String): SoundProfileDefinition? = profiles.firstOrNull { it.id == id }
}
