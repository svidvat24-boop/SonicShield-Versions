package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.SonicShieldUiState
import com.example.audioengine.AudioEngineState
import com.example.soundengine.SleepTimerDuration
import com.example.soundengine.SoundCatalog
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.PaperWhiteBadge
import kotlin.math.roundToInt

/**
 * Persistent compact Mini-Player shown above navigation chrome whenever Sound Masking
 * or live DSP Audio Engine is active or paused.
 */
@Composable
fun CompactMiniPlayerBar(
  uiState: SonicShieldUiState,
  onToggleMaskingPlayPause: () -> Unit,
  onToggleDspPlayPause: () -> Unit,
  onStopAll: () -> Unit,
  onOpenQuickControls: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val sound = uiState.soundStatus
  val dspRunning = uiState.telemetry.state == AudioEngineState.RUNNING
  val dspPaused = uiState.telemetry.state == AudioEngineState.PAUSED
  val maskingActive = sound.isPlaying || sound.isPaused

  if (!maskingActive && !dspRunning && !dspPaused) return

  val isPlaying = sound.isPlaying || dspRunning
  val activeTitle =
    when {
      sound.isPlaying || sound.isPaused -> {
        val profileTitle = sound.activeProfileId?.let { SoundCatalog.findProfile(it)?.title }
        if (profileTitle != null) {
          "Shield • $profileTitle"
        } else {
          val firstTrack =
            sound.activeLayers.firstOrNull()?.soundId?.let { SoundCatalog.findTrack(it)?.title }
          val extra = (sound.activeLayers.size - 1).coerceAtLeast(0)
          if (extra > 0 && firstTrack != null) "$firstTrack + $extra" else firstTrack ?: "Sound Shield"
        }
      }
      else -> "DSP • ${uiState.operatingMode.shortLabel}"
    }

  val subtitle =
    when {
      sound.sleepTimerRemainingSeconds > 0 -> {
        val mins = sound.sleepTimerRemainingSeconds / 60
        val secs = sound.sleepTimerRemainingSeconds % 60
        String.format("Sleep %02d:%02d • Vol %d%%", mins, secs, (sound.masterVolume * 100).roundToInt())
      }
      sound.isPlaying -> "Masking Active • Vol ${(sound.masterVolume * 100).roundToInt()}%"
      sound.isPaused -> "Masking Paused"
      dspRunning -> "Offline Mic DSP • ${uiState.telemetry.sampleRateHz} Hz"
      else -> "Engine Paused"
    }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onOpenQuickControls)
        .testTag("mini_player_bar"),
    shape = RoundedCornerShape(16.dp),
    color = tokens.surfaceElevated,
    border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
    shadowElevation = 2.dp,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = CircleShape,
        color = if (isPlaying) tokens.accentPrimary else tokens.surfaceCard,
        modifier = Modifier.size(36.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = if (isPlaying) tokens.onAccentPrimary else tokens.textMuted,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Spacer(modifier = Modifier.width(10.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = activeTitle,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = tokens.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = if (sound.isSleepTimerFadingOut) tokens.statusWarning else tokens.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(
        onClick = onOpenQuickControls,
        modifier = Modifier.testTag("mini_player_controls_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = "Open volume and sleep timer controls",
          tint = tokens.textSecondary,
        )
      }

      IconButton(
        onClick = {
          if (maskingActive) onToggleMaskingPlayPause() else onToggleDspPlayPause()
        },
        modifier = Modifier.testTag("mini_player_play_pause"),
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = if (isPlaying) "Pause" else "Resume",
          tint = tokens.textPrimary,
        )
      }

      IconButton(
        onClick = onStopAll,
        modifier = Modifier.testTag("mini_player_stop"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Stop,
          contentDescription = "Stop playback",
          tint = tokens.textMuted,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickControlsSheet(
  uiState: SonicShieldUiState,
  onDismiss: () -> Unit,
  onSetMasterVolume: (Float) -> Unit,
  onSetLayerVolume: (String, Float) -> Unit,
  onStartSleepTimer: (Int) -> Unit,
  onCancelSleepTimer: () -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val sound = uiState.soundStatus
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = tokens.surfaceCard,
    contentColor = tokens.textPrimary,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "PLAYBACK & SLEEP TIMER",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
        if (sound.sleepTimerRemainingSeconds > 0) {
          val m = sound.sleepTimerRemainingSeconds / 60
          val s = sound.sleepTimerRemainingSeconds % 60
          PaperWhiteBadge(
            text = String.format("%02d:%02d", m, s),
            inverted = true,
            indicatorColor = if (sound.isSleepTimerFadingOut) tokens.statusWarning else tokens.statusVerified,
          )
        }
      }

      // Master Sound Masking Gain
      Column {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
              contentDescription = null,
              tint = tokens.textSecondary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "Master Sound Level",
              style = MaterialTheme.typography.titleMedium,
              color = tokens.textPrimary,
            )
          }
          Text(
            text = "${(sound.masterVolume * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelLarge,
            color = tokens.textPrimary,
          )
        }
        Slider(
          value = sound.masterVolume,
          onValueChange = onSetMasterVolume,
          valueRange = 0.05f..1.0f,
          colors =
            SliderDefaults.colors(
              thumbColor = tokens.accentPrimary,
              activeTrackColor = tokens.accentPrimary,
              inactiveTrackColor = tokens.hairlineBorder,
            ),
        )
      }

      // Active Mixer Layer quick sliders
      if (sound.activeLayers.isNotEmpty()) {
        Text(
          text = "ACTIVE SOUND LAYERS",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.textMuted,
        )
        sound.activeLayers.forEach { layer ->
          val title = SoundCatalog.findTrack(layer.soundId)?.title ?: layer.soundId
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
              )
              Text(
                text = "${(layer.volume * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.textPrimary,
              )
            }
            Slider(
              value = layer.volume,
              onValueChange = { v -> onSetLayerVolume(layer.soundId, v) },
              valueRange = 0f..1f,
              colors =
                SliderDefaults.colors(
                  thumbColor = tokens.accentPrimary,
                  activeTrackColor = tokens.accentPrimary,
                  inactiveTrackColor = tokens.hairlineBorder,
                ),
            )
          }
        }
      }

      // Sleep Timer Presets with smooth fade-out
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Timer,
            contentDescription = null,
            tint = tokens.textSecondary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = "Sleep Timer (10s Gentle Fade-Out)",
            style = MaterialTheme.typography.titleMedium,
            color = tokens.textPrimary,
          )
        }
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SleepTimerDuration.entries.forEach { preset ->
            val selected =
              if (preset == SleepTimerDuration.OFF) sound.sleepTimerRemainingSeconds == 0
              else sound.sleepTimerTotalSeconds == preset.minutes * 60 && sound.sleepTimerRemainingSeconds > 0

            Surface(
              modifier =
                Modifier.heightIn(min = 48.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .clickable {
                    if (preset == SleepTimerDuration.OFF) onCancelSleepTimer()
                    else onStartSleepTimer(preset.minutes)
                  }
                  .testTag("sleep_timer_${preset.minutes}"),
              shape = RoundedCornerShape(12.dp),
              color = if (selected) tokens.accentPrimary else tokens.surfaceElevated,
              border =
                BorderStroke(
                  1.dp,
                  if (selected) tokens.accentPrimary else tokens.hairlineBorder,
                ),
            ) {
              Box(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = preset.label,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = if (selected) tokens.onAccentPrimary else tokens.textSecondary,
                )
              }
            }
          }
        }
      }
    }
  }
}
