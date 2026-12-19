package com.example.uicomponents

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Adaptive monochromatic stage supporting:
 * - Dark Theme: matte black + subtle volcanic rock crayon texture
 * - Light Theme: paper-white + subtle fine cotton-stone grain texture
 */
@Composable
fun SonicShieldStage(
  darkTexturePainter: Painter,
  lightTexturePainter: Painter,
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val crayonDash = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f, 4f, 10f), 0f) }

  Box(modifier = modifier.fillMaxSize().background(tokens.stageBackground)) {
    Image(
      painter = if (tokens.isDark) darkTexturePainter else lightTexturePainter,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize().alpha(if (tokens.isDark) 0.44f else 0.52f),
    )
    Box(
      modifier =
        Modifier.fillMaxSize().drawBehind {
          drawRect(
            brush =
              Brush.verticalGradient(
                colors =
                  if (tokens.isDark) {
                    listOf(
                      tokens.stageBackground.copy(alpha = 0.78f),
                      tokens.stageBackground.copy(alpha = 0.44f),
                      tokens.stageBackground.copy(alpha = 0.84f),
                    )
                  } else {
                    listOf(
                      tokens.stageBackground.copy(alpha = 0.62f),
                      tokens.stageBackground.copy(alpha = 0.34f),
                      tokens.stageBackground.copy(alpha = 0.72f),
                    )
                  },
              ),
          )
          val contourColor =
            if (tokens.isDark) tokens.hairlineBorderStrong.copy(alpha = 0.22f)
            else tokens.hairlineBorderStrong.copy(alpha = 0.20f)
          for (i in 1..3) {
            drawCircle(
              color = contourColor,
              radius = size.width * (0.58f + i * 0.22f),
              center = Offset(size.width * 0.88f, size.height * (0.14f + i * 0.19f)),
              style = Stroke(width = 1.dp.toPx(), pathEffect = crayonDash),
            )
          }
        },
      content = content,
    )
  }
}

@Composable
fun BasaltPanel(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  content: @Composable ColumnScope.() -> Unit,
) {
  val tokens = LocalSonicShieldTokens.current
  val borderColor =
    if (highlighted) tokens.accentPrimary.copy(alpha = 0.65f) else tokens.hairlineBorder
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    color = tokens.surfaceCard,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = 0.dp,
    shadowElevation = if (tokens.isDark) 0.dp else 1.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      content = content,
    )
  }
}

@Composable
fun PaperWhiteBadge(
  text: String,
  inverted: Boolean = true,
  indicatorColor: Color? = null,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val bg = if (inverted) tokens.accentPrimary else tokens.surfaceElevated
  val fg = if (inverted) tokens.onAccentPrimary else tokens.textSecondary
  val border = if (inverted) tokens.accentPrimary else tokens.hairlineBorderStrong

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(999.dp),
    color = bg,
    border = BorderStroke(1.dp, border),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (indicatorColor != null) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(indicatorColor))
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun PremiumLockBadge(
  label: String = "PRO",
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(999.dp),
    color = tokens.surfaceElevated,
    border = BorderStroke(1.dp, tokens.hairlineBorderStrong),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Lock,
        contentDescription = "Premium feature",
        tint = tokens.textPrimary,
        modifier = Modifier.size(12.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = tokens.textPrimary,
        maxLines = 1,
      )
    }
  }
}

@Composable
fun LiveMicIndicatorPill(
  isMicActive: Boolean,
  routeLabel: String,
  isMaskingActive: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val pillText =
    when {
      isMicActive -> "MIC LIVE • $routeLabel"
      isMaskingActive -> "SHIELD PLAYING"
      else -> "STANDBY"
    }
  PaperWhiteBadge(
    text = pillText,
    inverted = isMicActive || isMaskingActive,
    indicatorColor =
      when {
        isMicActive || isMaskingActive -> tokens.statusVerified
        else -> tokens.textMuted
      },
    modifier = modifier.testTag("mic_status_pill"),
  )
}

@Composable
fun TactileTransportDeck(
  isRunning: Boolean,
  isPaused: Boolean,
  canStop: Boolean,
  rmsNormalized: Float,
  primaryLabelOverride: String? = null,
  onPlayPauseClick: () -> Unit,
  onStopClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val pulseScale by
    animateFloatAsState(
      targetValue = if (isRunning) 1f + (rmsNormalized.coerceIn(0f, 1f) * 0.14f) else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "transport_pulse",
    )
  val primaryBg by
    animateColorAsState(
      targetValue = if (isRunning) tokens.accentPrimary else tokens.surfaceElevated,
      label = "transport_bg",
    )
  val primaryContent by
    animateColorAsState(
      targetValue = if (isRunning) tokens.onAccentPrimary else tokens.textPrimary,
      label = "transport_fg",
    )

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.size(132.dp).drawBehind {
          val ringRadius = (size.minDimension / 2f) * pulseScale
          drawCircle(
            color =
              if (isRunning) tokens.accentPrimary.copy(alpha = 0.28f)
              else tokens.hairlineBorder,
            radius = ringRadius,
            style = Stroke(width = 1.5.dp.toPx()),
          )
          drawCircle(
            color = tokens.hairlineBorderStrong.copy(alpha = 0.48f),
            radius = (size.minDimension / 2f) * 0.88f,
            style = Stroke(width = 1.dp.toPx()),
          )
        },
    ) {
      Surface(
        modifier =
          Modifier.size(96.dp)
            .clip(CircleShape)
            .clickable(onClick = onPlayPauseClick)
            .testTag("play_pause_button"),
        shape = CircleShape,
        color = primaryBg,
        border = BorderStroke(1.5.dp, tokens.accentPrimary),
      ) {
        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isRunning) "Pause audio" else "Start audio",
            tint = primaryContent,
            modifier = Modifier.size(34.dp),
          )
          Text(
            text =
              primaryLabelOverride
                ?: when {
                  isRunning -> "PAUSE"
                  isPaused -> "RESUME"
                  else -> "ENGAGE"
                },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = primaryContent,
          )
        }
      }
    }

    Spacer(modifier = Modifier.width(20.dp))

    Surface(
      modifier =
        Modifier.size(62.dp)
          .clip(RoundedCornerShape(16.dp))
          .clickable(enabled = canStop, onClick = onStopClick)
          .testTag("stop_engine_button"),
      shape = RoundedCornerShape(16.dp),
      color = if (canStop) tokens.surfaceElevated else tokens.surfaceCard,
      border =
        BorderStroke(
          1.dp,
          if (canStop) tokens.hairlineBorderStrong else tokens.hairlineBorder,
        ),
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Rounded.Stop,
          contentDescription = "Stop audio engine",
          tint = if (canStop) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.5f),
          modifier = Modifier.size(22.dp),
        )
        Text(
          text = "STOP",
          style = MaterialTheme.typography.labelMedium,
          color = if (canStop) tokens.textSecondary else tokens.textMuted.copy(alpha = 0.5f),
        )
      }
    }
  }
}

@Composable
fun PipelineVerificationStrip(
  captured: Boolean,
  analyzed: Boolean,
  processed: Boolean,
  outputActive: Boolean,
  ancVerified: Boolean,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  Column(modifier = modifier.fillMaxWidth()) {
    Text(
      text = "SIGNAL CHAIN VERIFICATION",
      style = MaterialTheme.typography.labelMedium,
      color = tokens.textMuted,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      StageMaskChip("CAP", captured, Modifier.weight(1f))
      StageMaskChip("FFT", analyzed, Modifier.weight(1f))
      StageMaskChip("DSP", processed, Modifier.weight(1f))
      StageMaskChip("OUT", outputActive, Modifier.weight(1f))
      StageMaskChip("ANC", ancVerified, Modifier.weight(1f))
    }
  }
}

@Composable
private fun StageMaskChip(
  label: String,
  active: Boolean,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val bg by
    animateColorAsState(
      targetValue = if (active) tokens.accentPrimary else tokens.surfaceElevated,
      label = "stage_bg",
    )
  val fg by
    animateColorAsState(
      targetValue = if (active) tokens.onAccentPrimary else tokens.textMuted,
      label = "stage_fg",
    )
  Box(
    modifier =
      modifier
        .height(32.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(bg)
        .border(
          width = 1.dp,
          color = if (active) tokens.accentPrimary else tokens.hairlineBorder,
          shape = RoundedCornerShape(8.dp),
        ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun MonospaceTelemetryRow(
  label: String,
  value: String,
  accentColor: Color = LocalSonicShieldTokens.current.textPrimary,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = tokens.textMuted,
      modifier = Modifier.weight(0.42f),
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = accentColor,
      textAlign = TextAlign.End,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(0.58f),
    )
  }
}
