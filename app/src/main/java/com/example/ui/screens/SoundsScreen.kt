package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.SonicShieldUiState
import com.example.calibration.CustomMixerPreset
import com.example.monetization.FeatureId
import com.example.soundengine.SoundCatalog
import com.example.soundengine.SoundCategory
import com.example.soundengine.SoundProfileDefinition
import com.example.soundengine.SoundTrackDefinition
import com.example.uicomponents.BasaltPanel
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.PaperWhiteBadge
import com.example.uicomponents.PremiumLockBadge
import kotlin.math.roundToInt

private enum class SoundsCompactTab(val label: String) {
  LIBRARY("Sound Library"),
  MIXER("Custom Mixer"),
}

@Composable
fun SoundsScreen(
  uiState: SonicShieldUiState,
  onPlayTrack: (String) -> Unit,
  onPreviewTrack: (String) -> Unit,
  onAddLayer: (String) -> Unit,
  onRemoveLayer: (String) -> Unit,
  onSetLayerVolume: (String, Float) -> Unit,
  onToggleLayerMute: (String) -> Unit,
  onToggleLayerSolo: (String) -> Unit,
  onSetMasterVolume: (Float) -> Unit,
  onToggleMaskingPlayPause: () -> Unit,
  onApplyProfile: (SoundProfileDefinition) -> Unit,
  onToggleFavorite: (String) -> Unit,
  onSaveMixPreset: (String) -> Unit,
  onApplyCustomPreset: (CustomMixerPreset) -> Unit,
  onDeleteCustomPreset: (String) -> Unit,
  onOpenQuickControls: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  var compactTab by remember { mutableStateOf(SoundsCompactTab.LIBRARY) }
  var searchQuery by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf(SoundCategory.ALL) }
  var favoritesOnly by remember { mutableStateOf(false) }
  var showSaveDialog by remember { mutableStateOf(false) }
  var presetNameInput by remember { mutableStateOf("") }

  if (showSaveDialog) {
    AlertDialog(
      onDismissRequest = { showSaveDialog = false },
      containerColor = tokens.surfaceCard,
      titleContentColor = tokens.textPrimary,
      textContentColor = tokens.textSecondary,
      title = { Text("Save Custom Sound Mix", fontWeight = FontWeight.Bold) },
      text = {
        OutlinedTextField(
          value = presetNameInput,
          onValueChange = { presetNameInput = it },
          placeholder = { Text("e.g., Night Desk Rain") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = tokens.accentPrimary,
              unfocusedBorderColor = tokens.hairlineBorder,
              focusedTextColor = tokens.textPrimary,
              unfocusedTextColor = tokens.textPrimary,
            ),
          modifier = Modifier.fillMaxWidth().testTag("save_preset_name_input"),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onSaveMixPreset(presetNameInput)
            presetNameInput = ""
            showSaveDialog = false
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("save_preset_confirm_button"),
        ) {
          Text("Save", color = tokens.accentPrimary, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showSaveDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text("Cancel", color = tokens.textMuted)
        }
      },
    )
  }

  val filteredTracks =
    remember(searchQuery, selectedCategory, favoritesOnly, uiState.settings.favoriteSoundIds) {
      SoundCatalog.tracks.filter { track ->
        val matchesCategory =
          selectedCategory == SoundCategory.ALL || track.category == selectedCategory
        val matchesFav = !favoritesOnly || uiState.settings.favoriteSoundIds.contains(track.id)
        val matchesSearch =
          searchQuery.isBlank() ||
            track.title.contains(searchQuery, ignoreCase = true) ||
            track.subtitle.contains(searchQuery, ignoreCase = true) ||
            track.description.contains(searchQuery, ignoreCase = true)
        matchesCategory && matchesFav && matchesSearch
      }
    }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val twoPane = maxWidth >= 780.dp

    if (twoPane) {
      Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        LibraryPane(
          uiState = uiState,
          tracks = filteredTracks,
          searchQuery = searchQuery,
          onSearchChange = { searchQuery = it },
          selectedCategory = selectedCategory,
          onSelectCategory = { selectedCategory = it },
          favoritesOnly = favoritesOnly,
          onToggleFavoritesOnly = { favoritesOnly = !favoritesOnly },
          onPlayTrack = onPlayTrack,
          onPreviewTrack = onPreviewTrack,
          onAddLayer = onAddLayer,
          onApplyProfile = onApplyProfile,
          onToggleFavorite = onToggleFavorite,
          modifier = Modifier.weight(0.55f),
        )

        MixerPane(
          uiState = uiState,
          onToggleMaskingPlayPause = onToggleMaskingPlayPause,
          onSetMasterVolume = onSetMasterVolume,
          onSetLayerVolume = onSetLayerVolume,
          onToggleLayerMute = onToggleLayerMute,
          onToggleLayerSolo = onToggleLayerSolo,
          onRemoveLayer = onRemoveLayer,
          onRequestSavePreset = { showSaveDialog = true },
          onApplyCustomPreset = onApplyCustomPreset,
          onDeleteCustomPreset = onDeleteCustomPreset,
          onOpenQuickControls = onOpenQuickControls,
          modifier = Modifier.weight(0.45f),
        )
      }
    } else {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
          // Compact Segmented Switch: Sound Library vs Custom Mixer
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SoundsCompactTab.entries.forEach { tab ->
              val selected = compactTab == tab
              val label =
                if (tab == SoundsCompactTab.MIXER) {
                  "${tab.label} (${uiState.soundStatus.activeLayers.size})"
                } else {
                  tab.label
                }
              Surface(
                modifier =
                  Modifier.weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { compactTab = tab }
                    .testTag("sounds_tab_${tab.name}"),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) tokens.accentPrimary else tokens.surfaceCard,
                border =
                  BorderStroke(
                    1.dp,
                    if (selected) tokens.accentPrimary else tokens.hairlineBorder,
                  ),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) tokens.onAccentPrimary else tokens.textMuted,
                  )
                }
              }
            }
          }

          if (compactTab == SoundsCompactTab.LIBRARY) {
            LibraryPane(
              uiState = uiState,
              tracks = filteredTracks,
              searchQuery = searchQuery,
              onSearchChange = { searchQuery = it },
              selectedCategory = selectedCategory,
              onSelectCategory = { selectedCategory = it },
              favoritesOnly = favoritesOnly,
              onToggleFavoritesOnly = { favoritesOnly = !favoritesOnly },
              onPlayTrack = onPlayTrack,
              onPreviewTrack = onPreviewTrack,
              onAddLayer = onAddLayer,
              onApplyProfile = onApplyProfile,
              onToggleFavorite = onToggleFavorite,
              modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
          } else {
            MixerPane(
              uiState = uiState,
              onToggleMaskingPlayPause = onToggleMaskingPlayPause,
              onSetMasterVolume = onSetMasterVolume,
              onSetLayerVolume = onSetLayerVolume,
              onToggleLayerMute = onToggleLayerMute,
              onToggleLayerSolo = onToggleLayerSolo,
              onRemoveLayer = onRemoveLayer,
              onRequestSavePreset = { showSaveDialog = true },
              onApplyCustomPreset = onApplyCustomPreset,
              onDeleteCustomPreset = onDeleteCustomPreset,
              onOpenQuickControls = onOpenQuickControls,
              modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun LibraryPane(
  uiState: SonicShieldUiState,
  tracks: List<SoundTrackDefinition>,
  searchQuery: String,
  onSearchChange: (String) -> Unit,
  selectedCategory: SoundCategory,
  onSelectCategory: (SoundCategory) -> Unit,
  favoritesOnly: Boolean,
  onToggleFavoritesOnly: () -> Unit,
  onPlayTrack: (String) -> Unit,
  onPreviewTrack: (String) -> Unit,
  onAddLayer: (String) -> Unit,
  onApplyProfile: (SoundProfileDefinition) -> Unit,
  onToggleFavorite: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val libraryUnlocked = uiState.entitlement.isFeatureUnlocked(FeatureId.FULL_SOUND_LIBRARY)
  val profilesUnlocked = uiState.entitlement.isFeatureUnlocked(FeatureId.PREMIUM_SOUND_PROFILES)

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "library_header") {
      Column {
        Text(
          text = "SOUND SHIELD LIBRARY",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
        Text(
          text = "100% OFFLINE PROCEDURAL SYNTHESIS • ZERO AUDIO BLOAT",
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textMuted,
        )
      }
    }

    item(key = "search_bar") {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = { Text("Search masking, rain, wind, cabin...", color = tokens.textMuted) },
        leadingIcon = {
          Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = tokens.textMuted,
          )
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = tokens.accentPrimary,
            unfocusedBorderColor = tokens.hairlineBorder,
            focusedContainerColor = tokens.surfaceCard,
            unfocusedContainerColor = tokens.surfaceCard,
            focusedTextColor = tokens.textPrimary,
            unfocusedTextColor = tokens.textPrimary,
          ),
        modifier = Modifier.fillMaxWidth().testTag("sound_search_field"),
      )
    }

    item(key = "category_chips") {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          modifier =
            Modifier.heightIn(min = 48.dp)
              .clip(RoundedCornerShape(999.dp))
              .clickable(onClick = onToggleFavoritesOnly)
              .testTag("filter_favorites"),
          shape = RoundedCornerShape(999.dp),
          color = if (favoritesOnly) tokens.accentPrimary else tokens.surfaceCard,
          border =
            BorderStroke(
              1.dp,
              if (favoritesOnly) tokens.accentPrimary else tokens.hairlineBorder,
            ),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Favorite,
              contentDescription = null,
              tint = if (favoritesOnly) tokens.onAccentPrimary else tokens.textMuted,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = "Favorites",
              style = MaterialTheme.typography.labelMedium,
              color = if (favoritesOnly) tokens.onAccentPrimary else tokens.textPrimary,
            )
          }
        }

        SoundCategory.entries.forEach { category ->
          val selected = selectedCategory == category
          Surface(
            modifier =
              Modifier.heightIn(min = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable { onSelectCategory(category) }
                .testTag("filter_${category.name}"),
            shape = RoundedCornerShape(999.dp),
            color = if (selected) tokens.accentPrimary else tokens.surfaceCard,
            border =
              BorderStroke(
                1.dp,
                if (selected) tokens.accentPrimary else tokens.hairlineBorder,
              ),
          ) {
            Box(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = category.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) tokens.onAccentPrimary else tokens.textPrimary,
              )
            }
          }
        }
      }
    }

    item(key = "curated_profiles") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "CURATED SOUND PROFILES",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.textMuted,
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          SoundCatalog.profiles.forEach { profile ->
            val selected = uiState.soundStatus.activeProfileId == profile.id
            val locked = profile.isPremium && !profilesUnlocked
            Surface(
              modifier =
                Modifier.width(176.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { onApplyProfile(profile) }
                  .testTag("sounds_profile_${profile.id}"),
              shape = RoundedCornerShape(14.dp),
              color = if (selected) tokens.accentPrimary else tokens.surfaceCard,
              border =
                BorderStroke(
                  1.dp,
                  if (selected) tokens.accentPrimary else tokens.hairlineBorder,
                ),
            ) {
              Column(modifier = Modifier.padding(12.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = profile.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) tokens.onAccentPrimary else tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (locked) {
                    Icon(
                      imageVector = Icons.Rounded.Lock,
                      contentDescription = "Pro profile",
                      tint = if (selected) tokens.onAccentPrimary else tokens.textMuted,
                      modifier = Modifier.size(14.dp),
                    )
                  }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = profile.subtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color =
                    if (selected) tokens.onAccentPrimary.copy(alpha = 0.85f) else tokens.textMuted,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }

    if (tracks.isEmpty()) {
      item(key = "empty_sounds") {
        BasaltPanel {
          Text(
            text = "No sounds match the current search or favorite filter.",
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.textMuted,
          )
        }
      }
    } else {
      items(items = tracks, key = { it.id }) { track ->
        val isFavorite = uiState.settings.favoriteSoundIds.contains(track.id)
        val isActiveLayer = uiState.soundStatus.activeLayers.any { it.soundId == track.id }
        val isPreviewing = uiState.soundStatus.previewSoundId == track.id
        val locked = track.isPremium && !libraryUnlocked

        BasaltPanel(highlighted = isActiveLayer || isPreviewing) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = track.title,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = tokens.textPrimary,
                )
                if (locked) {
                  PremiumLockBadge()
                } else if (!track.isPremium) {
                  PaperWhiteBadge(text = "FREE", inverted = false)
                }
              }
              Text(
                text = "${track.category.label} • ${track.subtitle}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted,
              )
            }

            IconButton(
              onClick = { onToggleFavorite(track.id) },
              modifier = Modifier.testTag("fav_${track.id}"),
            ) {
              Icon(
                imageVector =
                  if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (isFavorite) "Remove favorite" else "Favorite",
                tint = if (isFavorite) tokens.textPrimary else tokens.textMuted,
              )
            }
          }

          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = track.description,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
          )
          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { onPreviewTrack(track.id) },
              border = BorderStroke(1.dp, tokens.hairlineBorder),
              modifier = Modifier.heightIn(min = 48.dp).testTag("preview_${track.id}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Hearing,
                contentDescription = null,
                tint = tokens.textPrimary,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (isPreviewing) "5s..." else "Preview", color = tokens.textPrimary)
            }

            OutlinedButton(
              onClick = { onAddLayer(track.id) },
              border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
              modifier = Modifier.heightIn(min = 48.dp).testTag("mix_add_${track.id}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = tokens.textPrimary,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(if (isActiveLayer) "In Mix" else "Mix", color = tokens.textPrimary)
            }

            Button(
              onClick = { onPlayTrack(track.id) },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = tokens.accentPrimary,
                  contentColor = tokens.onAccentPrimary,
                ),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("play_${track.id}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text("Play", fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MixerPane(
  uiState: SonicShieldUiState,
  onToggleMaskingPlayPause: () -> Unit,
  onSetMasterVolume: (Float) -> Unit,
  onSetLayerVolume: (String, Float) -> Unit,
  onToggleLayerMute: (String) -> Unit,
  onToggleLayerSolo: (String) -> Unit,
  onRemoveLayer: (String) -> Unit,
  onRequestSavePreset: () -> Unit,
  onApplyCustomPreset: (CustomMixerPreset) -> Unit,
  onDeleteCustomPreset: (String) -> Unit,
  onOpenQuickControls: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val sound = uiState.soundStatus
  val multiLayerPro = uiState.entitlement.isFeatureUnlocked(FeatureId.UNLIMITED_MIXER_LAYERS)

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "mixer_master") {
      BasaltPanel(highlighted = sound.isPlaying) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "CUSTOM SOUND MIXER",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )
            Text(
              text =
                if (multiLayerPro) "Up to 6 concurrent layers (Pro)"
                else "${sound.activeLayers.size}/2 free layers active",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textMuted,
            )
          }
          Button(
            onClick = onToggleMaskingPlayPause,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = tokens.accentPrimary,
                contentColor = tokens.onAccentPrimary,
              ),
            modifier = Modifier.heightIn(min = 48.dp).testTag("mixer_play_pause_button"),
          ) {
            Text(if (sound.isPlaying) "Pause Mix" else "Play Mix", fontWeight = FontWeight.Bold)
          }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Master Output",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
          )
          Text(
            text = "${(sound.masterVolume * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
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

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onOpenQuickControls,
            border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Timer,
              contentDescription = null,
              tint = tokens.textPrimary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                if (sound.sleepTimerRemainingSeconds > 0) {
                  "${sound.sleepTimerRemainingSeconds / 60}m left"
                } else {
                  "Sleep Timer"
                },
              color = tokens.textPrimary,
            )
          }
          OutlinedButton(
            onClick = onRequestSavePreset,
            enabled = sound.activeLayers.isNotEmpty(),
            border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("mixer_save_preset_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.BookmarkAdd,
              contentDescription = null,
              tint = tokens.textPrimary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Save Mix", color = tokens.textPrimary)
          }
        }
      }
    }

    if (sound.activeLayers.isEmpty()) {
      item(key = "empty_mixer") {
        BasaltPanel {
          Text(
            text = "No sound layers selected. Tap 'Mix' on any track in the Sound Library to build a custom layer stack.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
          )
        }
      }
    } else {
      items(items = sound.activeLayers, key = { it.soundId }) { layer ->
        val track = SoundCatalog.findTrack(layer.soundId)
        BasaltPanel {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = track?.title ?: layer.soundId,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary,
              )
              Text(
                text = "${(layer.volume * 100).roundToInt()}% level",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted,
              )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Surface(
                modifier =
                  Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onToggleLayerSolo(layer.soundId) },
                shape = RoundedCornerShape(10.dp),
                color = if (layer.solo) tokens.accentPrimary else tokens.surfaceElevated,
                border = BorderStroke(1.dp, tokens.hairlineBorder),
              ) {
                Box(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "S",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (layer.solo) tokens.onAccentPrimary else tokens.textSecondary,
                  )
                }
              }

              Surface(
                modifier =
                  Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onToggleLayerMute(layer.soundId) },
                shape = RoundedCornerShape(10.dp),
                color = if (layer.muted) tokens.statusWarning else tokens.surfaceElevated,
                border = BorderStroke(1.dp, tokens.hairlineBorder),
              ) {
                Box(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "M",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (layer.muted) tokens.onAccentPrimary else tokens.textSecondary,
                  )
                }
              }

              IconButton(onClick = { onRemoveLayer(layer.soundId) }) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Remove layer",
                  tint = tokens.textMuted,
                )
              }
            }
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

    if (uiState.customMixerPresets.isNotEmpty()) {
      item(key = "saved_presets_header") {
        Text(
          text = "SAVED CUSTOM MIX PRESETS (${uiState.customMixerPresets.size})",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.textMuted,
        )
      }
      items(items = uiState.customMixerPresets, key = { it.id }) { preset ->
        BasaltPanel {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = preset.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary,
              )
              Text(
                text = "${preset.layers.size} layers",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(onClick = { onDeleteCustomPreset(preset.id) }) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = "Delete preset",
                  tint = tokens.textMuted,
                )
              }
              Button(
                onClick = { onApplyCustomPreset(preset) },
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = tokens.accentPrimary,
                    contentColor = tokens.onAccentPrimary,
                  ),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text("Load")
              }
            }
          }
        }
      }
    }
  }
}
