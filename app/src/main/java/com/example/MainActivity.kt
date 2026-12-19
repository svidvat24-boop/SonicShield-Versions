package com.example

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.calibration.ThemePreference
import com.example.ui.screens.AnalyzerScreen
import com.example.ui.screens.CompactMiniPlayerBar
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MonetizationPaywallSheet
import com.example.ui.screens.QuickControlsSheet
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SoundsScreen
import com.example.ui.theme.SonicShieldTheme
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.SonicShieldStage
import kotlinx.coroutines.launch

private enum class SonicShieldDest(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  HOME("home", "Home", Icons.Rounded.Shield, Icons.Outlined.Shield),
  SOUNDS("sounds", "Sounds", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
  ANALYZER("analyzer", "Analyzer", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
  SETTINGS("settings", "Settings", Icons.Rounded.Tune, Icons.Outlined.Tune),
}

class MainActivity : ComponentActivity() {

  private var appViewModel: SonicShieldViewModel? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val viewModel: SonicShieldViewModel = viewModel()
      appViewModel = viewModel
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      val isDark =
        when (uiState.settings.themePreference) {
          ThemePreference.SYSTEM -> isSystemInDarkTheme()
          ThemePreference.DARK -> true
          ThemePreference.LIGHT -> false
        }

      SideEffect {
        val barStyle =
          if (isDark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
          else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
      }

      SonicShieldTheme(themePreference = uiState.settings.themePreference) {
        SonicShieldAppRoot(
          activity = this,
          viewModel = viewModel,
          uiState = uiState,
        )
      }
    }
  }

  override fun onResume() {
    super.onResume()
    appViewModel?.onAppResumed()
  }
}

@Composable
fun SonicShieldAppRoot(
  activity: Activity?,
  viewModel: SonicShieldViewModel,
  uiState: SonicShieldUiState,
) {
  val tokens = LocalSonicShieldTokens.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: SonicShieldDest.HOME.route

  val snackbarHostState = remember { SnackbarHostState() }
  var showQuickControls by remember { mutableStateOf(false) }

  LaunchedEffect(uiState.billingNotice) {
    val notice = uiState.billingNotice
    if (!notice.isNullOrBlank()) {
      snackbarHostState.showSnackbar(notice)
      viewModel.clearBillingNotice()
    }
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      viewModel.refreshPermissionsAndDevices()
    }

  val requestAudioPermissions = {
    val perms =
      buildList {
          add(Manifest.permission.RECORD_AUDIO)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
          }
        }
        .toTypedArray()
    permissionLauncher.launch(perms)
  }

  val navigateTo: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  if (showQuickControls) {
    QuickControlsSheet(
      uiState = uiState,
      onDismiss = { showQuickControls = false },
      onSetMasterVolume = viewModel::setMaskingMasterVolume,
      onSetLayerVolume = viewModel::setMixerLayerVolume,
      onStartSleepTimer = viewModel::startSleepTimer,
      onCancelSleepTimer = viewModel::cancelSleepTimer,
    )
  }

  if (uiState.isPaywallOpen) {
    MonetizationPaywallSheet(
      uiState = uiState,
      activity = activity,
      onDismiss = viewModel::dismissPaywall,
      onPurchaseLifetime = viewModel::launchLifetimePurchase,
      onWatchRewardedAd = { act ->
        viewModel.watchRewardedAdForUnlock(act) { msg ->
          scope.launch { snackbarHostState.showSnackbar(msg) }
        }
      },
      onRestorePurchases = viewModel::restorePurchases,
      onPauseActiveAudio = {
        viewModel.stopSoundMasking()
        viewModel.stopEngine()
        Toast.makeText(context, "Audio paused for rewarded preview.", Toast.LENGTH_SHORT).show()
      },
    )
  }

  SonicShieldStage(
    darkTexturePainter = painterResource(id = R.drawable.img_crayon_rock_bg_1797499775879),
    lightTexturePainter = painterResource(id = R.drawable.img_paper_light_bg_1797656926494),
  ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useNavRail = maxWidth >= 600.dp

      Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          if (!useNavRail) {
            Column {
              CompactMiniPlayerBar(
                uiState = uiState,
                onToggleMaskingPlayPause = viewModel::toggleSoundMaskingPlayPause,
                onToggleDspPlayPause = viewModel::togglePlayPause,
                onStopAll = {
                  viewModel.stopSoundMasking()
                  viewModel.stopEngine()
                },
                onOpenQuickControls = { showQuickControls = true },
              )
              NavigationBar(
                containerColor = tokens.surfaceCard.copy(alpha = 0.94f),
                tonalElevation = 0.dp,
              ) {
                SonicShieldDest.entries.forEach { dest ->
                  val selected = currentRoute == dest.route
                  NavigationBarItem(
                    selected = selected,
                    onClick = { navigateTo(dest.route) },
                    icon = {
                      Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                      )
                    },
                    label = {
                      Text(
                        text = dest.label,
                        style = MaterialTheme.typography.labelMedium,
                      )
                    },
                    colors =
                      NavigationBarItemDefaults.colors(
                        selectedIconColor = tokens.onAccentPrimary,
                        selectedTextColor = tokens.textPrimary,
                        indicatorColor = tokens.accentPrimary,
                        unselectedIconColor = tokens.textMuted,
                        unselectedTextColor = tokens.textMuted,
                      ),
                    modifier = Modifier.testTag("nav_${dest.route}"),
                  )
                }
              }
            }
          }
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (useNavRail) {
            NavigationRail(
              containerColor = tokens.surfaceCard.copy(alpha = 0.94f),
            ) {
              SonicShieldDest.entries.forEach { dest ->
                val selected = currentRoute == dest.route
                NavigationRailItem(
                  selected = selected,
                  onClick = { navigateTo(dest.route) },
                  icon = {
                    Icon(
                      imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                      contentDescription = dest.label,
                    )
                  },
                  label = {
                    Text(
                      text = dest.label,
                      style = MaterialTheme.typography.labelMedium,
                    )
                  },
                  colors =
                    NavigationRailItemDefaults.colors(
                      selectedIconColor = tokens.onAccentPrimary,
                      selectedTextColor = tokens.textPrimary,
                      indicatorColor = tokens.accentPrimary,
                      unselectedIconColor = tokens.textMuted,
                      unselectedTextColor = tokens.textMuted,
                    ),
                  modifier = Modifier.testTag("nav_${dest.route}"),
                )
              }
            }
          }

          Column(modifier = Modifier.weight(1f).fillMaxSize()) {
            if (useNavRail) {
              CompactMiniPlayerBar(
                uiState = uiState,
                onToggleMaskingPlayPause = viewModel::toggleSoundMaskingPlayPause,
                onToggleDspPlayPause = viewModel::togglePlayPause,
                onStopAll = {
                  viewModel.stopSoundMasking()
                  viewModel.stopEngine()
                },
                onOpenQuickControls = { showQuickControls = true },
              )
            }

            NavHost(
              navController = navController,
              startDestination = SonicShieldDest.HOME.route,
              enterTransition = { fadeIn(animationSpec = tween(160)) },
              exitTransition = { fadeOut(animationSpec = tween(120)) },
              modifier = Modifier.weight(1f).fillMaxSize(),
            ) {
              composable(SonicShieldDest.HOME.route) {
                HomeScreen(
                  uiState = uiState,
                  spectrumFlow = viewModel.spectrumFlow,
                  onRequestPermissions = requestAudioPermissions,
                  onTogglePlayPause = viewModel::togglePlayPause,
                  onStop = viewModel::stopEngine,
                  onSelectMode = viewModel::selectOperatingMode,
                  onUpdateSettings = viewModel::updateSettings,
                  onRunCalibration = viewModel::runCalibrationAndSave,
                  onRunLatencyProbe = viewModel::triggerLatencyProbe,
                  onToggleMaskingPlayPause = viewModel::toggleSoundMaskingPlayPause,
                  onApplyProfile = { profile -> viewModel.applySoundProfile(profile) },
                  onOpenPaywall = viewModel::openPaywall,
                  onOpenQuickControls = { showQuickControls = true },
                  onNavigateToSounds = { navigateTo(SonicShieldDest.SOUNDS.route) },
                  onNavigateToAnalyzer = { navigateTo(SonicShieldDest.ANALYZER.route) },
                )
              }
              composable(SonicShieldDest.SOUNDS.route) {
                SoundsScreen(
                  uiState = uiState,
                  onPlayTrack = viewModel::playSoundTrack,
                  onPreviewTrack = viewModel::previewSoundTrack,
                  onAddLayer = viewModel::addSoundLayerToMixer,
                  onRemoveLayer = viewModel::removeMixerLayer,
                  onSetLayerVolume = viewModel::setMixerLayerVolume,
                  onToggleLayerMute = viewModel::toggleMixerLayerMute,
                  onToggleLayerSolo = viewModel::toggleMixerLayerSolo,
                  onSetMasterVolume = viewModel::setMaskingMasterVolume,
                  onToggleMaskingPlayPause = viewModel::toggleSoundMaskingPlayPause,
                  onApplyProfile = { profile -> viewModel.applySoundProfile(profile) },
                  onToggleFavorite = viewModel::toggleFavoriteSound,
                  onSaveMixPreset = viewModel::saveCurrentMixAsPreset,
                  onApplyCustomPreset = viewModel::applyCustomMixerPreset,
                  onDeleteCustomPreset = viewModel::deleteCustomMixerPreset,
                  onOpenQuickControls = { showQuickControls = true },
                )
              }
              composable(SonicShieldDest.ANALYZER.route) {
                AnalyzerScreen(
                  uiState = uiState,
                  spectrumFlow = viewModel.spectrumFlow,
                  onRefreshDevices = viewModel::refreshPermissionsAndDevices,
                  onRunLatencyProbe = viewModel::triggerLatencyProbe,
                )
              }
              composable(SonicShieldDest.SETTINGS.route) {
                SettingsScreen(
                  uiState = uiState,
                  activity = activity,
                  onUpdateSettings = viewModel::updateSettings,
                  onRunCalibration = viewModel::runCalibrationAndSave,
                  onDeleteProfile = viewModel::deleteCalibrationProfile,
                  onClearCalibrations = viewModel::clearAllCalibrations,
                  onRequestPermissions = requestAudioPermissions,
                  onOpenPaywall = { viewModel.openPaywall(null) },
                  onRestorePurchases = viewModel::restorePurchases,
                  onShareAppSummary = viewModel::shareAppSummaryIntent,
                  onShareApk = viewModel::shareOfflineApk,
                )
              }
            }
          }
        }
      }
    }
  }
}
