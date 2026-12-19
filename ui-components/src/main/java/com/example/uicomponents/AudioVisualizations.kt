package com.example.uicomponents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * High-performance FFT Spectrum Analyzer Canvas themed cleanly for both Dark and Light palettes.
 */
@Composable
fun LiveSpectrumCanvas(
  fftBinsDb: FloatArray,
  peakHoldDb: FloatArray,
  showPeakHold: Boolean,
  isActive: Boolean,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val activeBarColors =
    remember(tokens) {
      listOf(
        tokens.accentPrimary,
        tokens.textMuted.copy(alpha = 0.45f),
      )
    }
  val idleBarColors =
    remember(tokens) {
      listOf(
        tokens.textMuted.copy(alpha = 0.55f),
        tokens.hairlineBorder,
      )
    }

  Column(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(176.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(tokens.chartWell)
          .border(1.dp, tokens.hairlineBorder, RoundedCornerShape(14.dp))
          .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val barCorner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        val barBrush =
          Brush.verticalGradient(
            colors = if (isActive) activeBarColors else idleBarColors,
            startY = 0f,
            endY = h,
          )

        val gridColor = tokens.hairlineBorder.copy(alpha = 0.65f)
        for (frac in floatArrayOf(0.25f, 0.5f, 0.75f)) {
          val y = h * frac
          drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        val guideColor = tokens.hairlineBorder.copy(alpha = 0.42f)
        for (frac in floatArrayOf(0.22f, 0.48f, 0.74f)) {
          val x = w * frac
          drawLine(guideColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
        }

        val count = fftBinsDb.size.coerceAtLeast(1)
        val slotWidth = w / count.toFloat()
        val barWidth = (slotWidth * 0.68f).coerceAtLeast(1.5f)
        val peakStroke = 1.5.dp.toPx()
        val peakColor = tokens.accentPrimary.copy(alpha = 0.9f)
        val minDb = -90f
        val rangeDb = 90f

        for (i in 0 until count) {
          val db = fftBinsDb[i].coerceIn(minDb, 0f)
          val norm = ((db - minDb) / rangeDb).coerceIn(0f, 1f)
          val barHeight = norm * h
          val x = i * slotWidth + (slotWidth - barWidth) * 0.5f
          val top = h - barHeight

          if (barHeight > 1f) {
            drawRoundRect(
              brush = barBrush,
              topLeft = Offset(x, top),
              size = Size(barWidth, barHeight),
              cornerRadius = barCorner,
            )
          }

          if (showPeakHold && i < peakHoldDb.size && isActive) {
            val peakNorm = ((peakHoldDb[i].coerceIn(minDb, 0f) - minDb) / rangeDb).coerceIn(0f, 1f)
            val peakY = h - peakNorm * h
            drawLine(
              color = peakColor,
              start = Offset(x, peakY),
              end = Offset(x + barWidth, peakY),
              strokeWidth = peakStroke,
            )
          }
        }
      }

      if (!isActive) {
        Text(
          text = "ENGAGE AUDIO ENGINE TO STREAM LIVE FFT",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.textMuted,
          modifier = Modifier.align(Alignment.Center),
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      listOf("20 Hz", "120 Hz", "600 Hz", "3 kHz", "16 kHz").forEach { freqLabel ->
        Text(
          text = freqLabel,
          style = MaterialTheme.typography.labelMedium,
          color = tokens.textMuted,
        )
      }
    }
  }
}

/**
 * Real-time oscilloscope waveform canvas reusing a single remembered [Path] instance.
 */
@Composable
fun LiveWaveformCanvas(
  samples: FloatArray,
  isActive: Boolean,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalSonicShieldTokens.current
  val waveformPath = remember { Path() }

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(104.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(tokens.chartWell)
        .border(1.dp, tokens.hairlineBorder, RoundedCornerShape(14.dp))
        .padding(horizontal = 10.dp, vertical = 8.dp),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val midY = h / 2f

      drawLine(
        color = tokens.hairlineBorder,
        start = Offset(0f, midY),
        end = Offset(w, midY),
        strokeWidth = 1.dp.toPx(),
      )

      if (samples.isEmpty()) return@Canvas

      waveformPath.rewind()
      val stepX = w / (samples.size - 1).coerceAtLeast(1).toFloat()
      for (i in samples.indices) {
        val x = i * stepX
        val y = midY - (samples[i].coerceIn(-1f, 1f) * (h * 0.44f))
        if (i == 0) waveformPath.moveTo(x, y) else waveformPath.lineTo(x, y)
      }

      drawPath(
        path = waveformPath,
        color = if (isActive) tokens.accentPrimary else tokens.textMuted,
        style =
          Stroke(
            width = 1.8.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
          ),
      )
    }
  }
}
