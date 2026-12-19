package com.example.soundengine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

/**
 * Low-CPU background sound masking and multi-layer ambient mixer backed by Android AudioTrack.
 * Runs completely offline without microphone capture, respects AudioFocus & becoming-noisy events,
 * and supports timed sleep fade-outs.
 */
class SoundMixerEngine(context: Context) {

  private val appContext = context.applicationContext
  private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  private val _status = MutableStateFlow(SoundEngineStatus())
  val status: StateFlow<SoundEngineStatus> = _status.asStateFlow()

  private val synth = ProceduralSoundSynthesizer(SAMPLE_RATE_HZ)

  @Volatile private var playbackThread: Thread? = null
  @Volatile private var keepRunning = false
  @Volatile private var fadeMultiplier = 1f
  @Volatile private var audioTrack: AudioTrack? = null
  private var sleepTimerJob: Job? = null
  private var previewJob: Job? = null
  private var focusRequest: AudioFocusRequest? = null
  private var noisyRegistered = false

  private val becomingNoisyReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && _status.value.isPlaying) {
          pause()
        }
      }
    }

  private val audioFocusListener =
    AudioManager.OnAudioFocusChangeListener { focusChange ->
      when (focusChange) {
        AudioManager.AUDIOFOCUS_LOSS -> pause()
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> fadeMultiplier = 0.2f
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> fadeMultiplier = 0.35f
        AudioManager.AUDIOFOCUS_GAIN -> fadeMultiplier = 1f
      }
    }

  fun startOrResume() {
    val current = _status.value
    if (current.isPlaying) return
    previewJob?.cancel()
    fadeMultiplier = 1f

    if (!requestAudioFocus()) {
      _status.value = current.copy(lastError = "Audio focus declined by another active app.")
      return
    }
    registerNoisyReceiver()

    val minBytes =
      AudioTrack.getMinBufferSize(
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(BUFFER_FRAMES * 2)

    val track =
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build(),
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE_HZ)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        )
        .setBufferSizeInBytes(minBytes.coerceAtLeast(BUFFER_FRAMES * 4))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    audioTrack = track
    keepRunning = true
    _status.value =
      current.copy(
        isPlaying = true,
        isPaused = false,
        previewSoundId = null,
        lastError = null,
      )

    playbackThread =
      thread(name = "SonicShieldMasker", isDaemon = true, priority = Thread.NORM_PRIORITY + 1) {
        val pcmBuffer = ShortArray(BUFFER_FRAMES)
        try {
          track.play()
          while (keepRunning) {
            val st = _status.value
            val layers =
              if (st.previewSoundId != null) {
                listOf(MixerLayerState(st.previewSoundId, 0.72f))
              } else {
                st.activeLayers
              }
            synth.mixIntoBuffer(
              outputPcm16 = pcmBuffer,
              frameCount = BUFFER_FRAMES,
              activeLayers = layers,
              masterGain = st.masterVolume * fadeMultiplier,
            )
            val written = track.write(pcmBuffer, 0, BUFFER_FRAMES, AudioTrack.WRITE_BLOCKING)
            if (written < 0) break
          }
        } catch (t: Throwable) {
          _status.value = _status.value.copy(lastError = t.message ?: "Sound engine interrupted")
        } finally {
          runCatching {
            track.pause()
            track.flush()
            track.release()
          }
          if (audioTrack === track) audioTrack = null
        }
      }
  }

  fun pause() {
    keepRunning = false
    runCatching { playbackThread?.join(250L) }
    playbackThread = null
    abandonAudioFocus()
    unregisterNoisyReceiver()
    _status.value =
      _status.value.copy(
        isPlaying = false,
        isPaused = true,
        previewSoundId = null,
        isSleepTimerFadingOut = false,
      )
  }

  fun stop() {
    sleepTimerJob?.cancel()
    previewJob?.cancel()
    keepRunning = false
    runCatching { playbackThread?.join(250L) }
    playbackThread = null
    abandonAudioFocus()
    unregisterNoisyReceiver()
    _status.value =
      _status.value.copy(
        isPlaying = false,
        isPaused = false,
        previewSoundId = null,
        sleepTimerTotalSeconds = 0,
        sleepTimerRemainingSeconds = 0,
        isSleepTimerFadingOut = false,
      )
  }

  fun previewSound(soundId: String) {
    previewJob?.cancel()
    _status.value = _status.value.copy(previewSoundId = soundId)
    if (!_status.value.isPlaying) {
      startOrResume()
    }
    previewJob =
      scope.launch {
        delay(5000L)
        if (_status.value.previewSoundId == soundId) {
          stop()
        }
      }
  }

  fun setMasterVolume(volume: Float) {
    _status.value = _status.value.copy(masterVolume = volume.coerceIn(0.05f, 1.0f))
  }

  fun playSingleTrack(soundId: String) {
    _status.value =
      _status.value.copy(
        activeLayers = listOf(MixerLayerState(soundId = soundId, volume = 0.65f)),
        activeProfileId = null,
        previewSoundId = null,
      )
    startOrResume()
  }

  fun addOrSelectLayer(soundId: String, maxLayers: Int = 6) {
    val current = _status.value.activeLayers.toMutableList()
    if (current.any { it.soundId == soundId }) {
      return
    }
    if (current.size >= maxLayers) {
      current.removeAt(0)
    }
    current.add(MixerLayerState(soundId = soundId, volume = 0.45f))
    _status.value = _status.value.copy(activeLayers = current, activeProfileId = null)
  }

  fun removeLayer(soundId: String) {
    val updated = _status.value.activeLayers.filterNot { it.soundId == soundId }
    _status.value = _status.value.copy(activeLayers = updated, activeProfileId = null)
    if (updated.isEmpty() && _status.value.isPlaying) {
      pause()
    }
  }

  fun setLayerVolume(soundId: String, volume: Float) {
    val updated =
      _status.value.activeLayers.map {
        if (it.soundId == soundId) it.copy(volume = volume.coerceIn(0f, 1f)) else it
      }
    _status.value = _status.value.copy(activeLayers = updated, activeProfileId = null)
  }

  fun toggleLayerMute(soundId: String) {
    val updated =
      _status.value.activeLayers.map {
        if (it.soundId == soundId) it.copy(muted = !it.muted) else it
      }
    _status.value = _status.value.copy(activeLayers = updated)
  }

  fun toggleLayerSolo(soundId: String) {
    val updated =
      _status.value.activeLayers.map {
        if (it.soundId == soundId) it.copy(solo = !it.solo) else it
      }
    _status.value = _status.value.copy(activeLayers = updated)
  }

  fun applyProfile(profile: SoundProfileDefinition, autoStart: Boolean = true) {
    val layers = profile.layers.map { (id, vol) -> MixerLayerState(soundId = id, volume = vol) }
    _status.value =
      _status.value.copy(
        activeLayers = layers,
        activeProfileId = profile.id,
        previewSoundId = null,
      )
    if (autoStart) startOrResume()
  }

  fun applyCustomLayers(layers: Map<String, Float>, autoStart: Boolean = true) {
    val list = layers.map { (id, vol) -> MixerLayerState(soundId = id, volume = vol.coerceIn(0f, 1f)) }
    if (list.isEmpty()) return
    _status.value =
      _status.value.copy(
        activeLayers = list,
        activeProfileId = "custom",
        previewSoundId = null,
      )
    if (autoStart) startOrResume()
  }

  fun startSleepTimer(minutes: Int) {
    sleepTimerJob?.cancel()
    if (minutes <= 0) {
      fadeMultiplier = 1f
      _status.value =
        _status.value.copy(
          sleepTimerTotalSeconds = 0,
          sleepTimerRemainingSeconds = 0,
          isSleepTimerFadingOut = false,
        )
      return
    }
    val totalSec = minutes * 60
    fadeMultiplier = 1f
    _status.value =
      _status.value.copy(
        sleepTimerTotalSeconds = totalSec,
        sleepTimerRemainingSeconds = totalSec,
        isSleepTimerFadingOut = false,
      )

    sleepTimerJob =
      scope.launch {
        var remaining = totalSec
        while (isActive && remaining > 0) {
          delay(1000L)
          remaining -= 1
          val fading = remaining <= 10
          fadeMultiplier =
            if (fading) (remaining.toFloat() / 10f).coerceIn(0f, 1f) else 1f
          _status.value =
            _status.value.copy(
              sleepTimerRemainingSeconds = remaining,
              isSleepTimerFadingOut = fading,
            )
        }
        if (isActive) {
          stop()
          fadeMultiplier = 1f
        }
      }
  }

  fun cancelSleepTimer() {
    sleepTimerJob?.cancel()
    fadeMultiplier = 1f
    _status.value =
      _status.value.copy(
        sleepTimerTotalSeconds = 0,
        sleepTimerRemainingSeconds = 0,
        isSleepTimerFadingOut = false,
      )
  }

  private fun requestAudioFocus(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build(),
          )
          .setOnAudioFocusChangeListener(audioFocusListener)
          .build()
      focusRequest = req
      audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    } else {
      @Suppress("DEPRECATION")
      audioManager.requestAudioFocus(
        audioFocusListener,
        AudioManager.STREAM_MUSIC,
        AudioManager.AUDIOFOCUS_GAIN,
      ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
  }

  private fun abandonAudioFocus() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    } else {
      @Suppress("DEPRECATION")
      audioManager.abandonAudioFocus(audioFocusListener)
    }
  }

  private fun registerNoisyReceiver() {
    if (noisyRegistered) return
    val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      appContext.registerReceiver(becomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
    } else {
      appContext.registerReceiver(becomingNoisyReceiver, filter)
    }
    noisyRegistered = true
  }

  private fun unregisterNoisyReceiver() {
    if (!noisyRegistered) return
    runCatching { appContext.unregisterReceiver(becomingNoisyReceiver) }
    noisyRegistered = false
  }

  companion object {
    const val SAMPLE_RATE_HZ = 44100
    const val BUFFER_FRAMES = 1024
  }
}
