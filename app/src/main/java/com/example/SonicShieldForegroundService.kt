package com.example

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Dual-typed foreground service supporting offline microphone DSP analysis and background
 * sound masking playback, applying strict Android 14+ foreground service type scoping.
 */
class SonicShieldForegroundService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      val app = application as SonicShieldApplication
      app.audioEngine.stop()
      app.soundMixerEngine.stop()
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    ensureChannel()
    val modeLabel = intent?.getStringExtra(EXTRA_MODE_LABEL) ?: "Active"
    val micActive =
      (intent?.getBooleanExtra(EXTRA_MIC_ACTIVE, false) == true) &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
    val maskingActive = intent?.getBooleanExtra(EXTRA_MASKING_ACTIVE, false) == true

    val notification = buildNotification(modeLabel, micActive, maskingActive)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      var fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      if (micActive) {
        fgsType =
          if (maskingActive) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
              ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
          } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
          }
      }
      startForeground(NOTIFICATION_ID, notification, fgsType)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
    return START_STICKY
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
        val ch =
          NotificationChannel(
            CHANNEL_ID,
            "SonicShield Audio & Sound Shield",
            NotificationManager.IMPORTANCE_LOW,
          ).apply {
            description = "Visible indicator while SonicShield runs offline audio DSP or sound masking."
          }
        mgr.createNotificationChannel(ch)
      }
    }
  }

  private fun buildNotification(
    modeLabel: String,
    micActive: Boolean,
    maskingActive: Boolean,
  ): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, SonicShieldForegroundService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE,
      )

    val title =
      when {
        micActive && maskingActive -> "SonicShield DSP & Sound Masking"
        micActive -> "SonicShield Microphone Active"
        else -> "SonicShield Sound Shield Playing"
      }

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText("Offline Mode: $modeLabel")
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(0, "Stop", stopIntent)
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "sonicshield_audio_channel"
    private const val NOTIFICATION_ID = 1042
    private const val ACTION_STOP = "com.example.sonicshield.STOP_ENGINE"
    private const val EXTRA_MODE_LABEL = "mode_label"
    private const val EXTRA_MIC_ACTIVE = "mic_active"
    private const val EXTRA_MASKING_ACTIVE = "masking_active"

    fun startOrUpdate(
      context: Context,
      modeLabel: String,
      micActive: Boolean,
      maskingActive: Boolean,
    ) {
      if (!micActive && !maskingActive) {
        stop(context)
        return
      }
      val intent =
        Intent(context, SonicShieldForegroundService::class.java).apply {
          putExtra(EXTRA_MODE_LABEL, modeLabel)
          putExtra(EXTRA_MIC_ACTIVE, micActive)
          putExtra(EXTRA_MASKING_ACTIVE, maskingActive)
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, SonicShieldForegroundService::class.java))
    }
  }
}
