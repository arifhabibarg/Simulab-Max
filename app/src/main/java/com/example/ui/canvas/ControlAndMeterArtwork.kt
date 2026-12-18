package com.example.ui.canvas

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import com.example.model.ComponentType
import com.example.model.MeterReading
import kotlin.math.cos
import kotlin.math.sin

fun DrawScope.drawControlSensorMeterOther(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isEnergized: Boolean,
  meterReading: MeterReading?,
  timerProgress: Float,
  timerSeconds: Float,
  isTimerTriggered: Boolean = false,
) {
  when (type) {
    // ── CONTROL DEVICES ─────────────────────────────────────────────────────
    ComponentType.AC_CONTACTOR,
    ComponentType.AC_CONTACTOR_AUX -> {
      val isAux = type == ComponentType.AC_CONTACTOR_AUX
      // 1. Full charcoal outer molded housing (covers top/bottom recessed coil pockets!)
      drawRoundRect(Color(0xFF3A4046), Offset(w * 0.04f, h * 0.03f), Size(w * 0.92f, h * 0.94f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.04f, h * 0.03f), Size(w * 0.92f, h * 0.94f), CornerRadius(6f, 6f), style = Stroke(1.6f))

      // Top & bottom recessed center mounting screws (matches real CHINT NXC center black screws)
      drawCircle(Color(0xFF1F2428), radius = w * 0.042f, center = Offset(w * 0.50f, h * 0.085f))
      drawCircle(Color(0xFF1F2428), radius = w * 0.042f, center = Offset(w * 0.50f, h * 0.925f))

      // 2. Molded light-grey upper front terminal shelf (1/L1, 3/L2, 5/L3, 13NO/21NC)
      val topShelfTop = if (isAux) h * 0.145f else h * 0.155f
      val topShelfH = h * 0.185f
      drawRoundRect(Color(0xFFAEB6BF), Offset(w * 0.04f, topShelfTop), Size(w * 0.92f, topShelfH), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF6B7280), Offset(w * 0.04f, topShelfTop), Size(w * 0.92f, topShelfH), CornerRadius(4f, 4f), style = Stroke(1.2f))

      // 3. Molded light-grey lower front terminal shelf (2/T1, 4/T2, 6/T3, 14NO/22NC)
      val botShelfTop = if (isAux) h * 0.725f else h * 0.715f
      val botShelfH = h * 0.185f
      drawRoundRect(Color(0xFFAEB6BF), Offset(w * 0.04f, botShelfTop), Size(w * 0.92f, botShelfH), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF6B7280), Offset(w * 0.04f, botShelfTop), Size(w * 0.92f, botShelfH), CornerRadius(4f, 4f), style = Stroke(1.2f))

      // Molded vertical barrier ribs separating 1/L1 | 3/L2 | 5/L3 | 13NO (and bottom)
      for (rx in listOf(0.265f, 0.505f, 0.745f)) {
        drawLine(Color(0xFF525A62), Offset(w * rx, h * 0.04f), Offset(w * rx, topShelfTop + topShelfH), strokeWidth = 2.0f)
        drawLine(Color(0xFF525A62), Offset(w * rx, botShelfTop), Offset(w * rx, h * 0.96f), strokeWidth = 2.0f)
      }

      // 4. Center dark charcoal faceplate
      val midTop = topShelfTop + topShelfH + h * 0.01f
      val midH = botShelfTop - midTop - h * 0.01f
      drawRoundRect(Color(0xFF42484F), Offset(w * 0.04f, midTop), Size(w * 0.92f, midH), CornerRadius(4f, 4f))

      // Signature CHNT blue rounded pill on left + NXC-25 model stamp
      drawRoundRect(Color(0xFF0067C5), Offset(w * 0.08f, midTop + midH * 0.08f), Size(w * 0.30f, midH * 0.17f), CornerRadius(3f, 3f))
      drawCenteredLabel(measurer, "CHNT", Offset(w * 0.23f, midTop + midH * 0.165f), Color.White, 5.2f)
      drawCenteredLabel(
        measurer,
        if (isAux) "NXC-25+F4" else "NXC-25",
        Offset(w * 0.23f, midTop + midH * 0.33f),
        Color(0xFFE5E7EB),
        5.5f,
      )

      // Center recessed cavity & moving dual-bridge blue armature (matches CHINT NXC-16/25!)
      val cavLeft = w * 0.38f
      val cavTop = midTop + midH * 0.16f
      val cavW = w * 0.36f
      val cavH = midH * 0.54f
      drawRoundRect(Color(0xFF282D32), Offset(cavLeft, cavTop), Size(cavW, cavH), CornerRadius(4f, 4f))
      val pullShift = if (isEnergized) 3.5f else 0f
      val armColor = if (isEnergized) Color(0xFF00C853) else Color(0xFF1F75FE)
      drawRoundRect(
        color = armColor,
        topLeft = Offset(cavLeft + cavW * 0.08f, cavTop + cavH * 0.22f + pullShift),
        size = Size(cavW * 0.37f, cavH * 0.56f),
        cornerRadius = CornerRadius(2.5f, 2.5f),
      )
      drawRoundRect(
        color = armColor,
        topLeft = Offset(cavLeft + cavW * 0.55f, cavTop + cavH * 0.22f + pullShift),
        size = Size(cavW * 0.37f, cavH * 0.56f),
        cornerRadius = CornerRadius(2.5f, 2.5f),
      )
      drawRect(
        color = armColor,
        topLeft = Offset(cavLeft + cavW * 0.42f, cavTop + cavH * 0.42f + pullShift),
        size = Size(cavW * 0.16f, cavH * 0.16f),
      )

      // Right-side indicator pocket window
      drawRoundRect(Color(0xFF2B3036), Offset(w * 0.78f, midTop + midH * 0.28f), Size(w * 0.13f, midH * 0.32f), CornerRadius(3f, 3f))
      drawRoundRect(
        color = if (isEnergized) Color(0xFF00E676) else Color(0xFF1E64C8),
        topLeft = Offset(w * 0.80f, midTop + midH * 0.34f + pullShift * 0.6f),
        size = Size(w * 0.09f, midH * 0.20f),
        cornerRadius = CornerRadius(2f, 2f),
      )

      drawCenteredLabel(
        measurer,
        if (isEnergized) "PULL IN" else "AC/220V",
        Offset(w * 0.50f, midTop + midH * 0.85f),
        if (isEnergized) Color(0xFF69F0AE) else Color(0xFFD1D5DB),
        5.8f,
      )
    }

    ComponentType.CHINT_NXC_65 -> {
      // Matte charcoal CHNT NXC-65 body + stepped right auxiliary block
      drawRoundRect(Color(0xFF2B2F34), Offset(w * 0.04f, h * 0.02f), Size(w * 0.77f, h * 0.96f), CornerRadius(5f, 5f))
      drawRoundRect(Color(0xFF33383E), Offset(w * 0.78f, h * 0.21f), Size(w * 0.19f, h * 0.62f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF191C20), Offset(w * 0.04f, h * 0.02f), Size(w * 0.77f, h * 0.96f), CornerRadius(5f, 5f), style = Stroke(1.5f))
      // Pole barriers & recessed pockets top/bottom
      for (rx in listOf(0.30f, 0.58f)) {
        drawLine(Color(0xFF1A1D21), Offset(w * rx, h * 0.12f), Offset(w * rx, h * 0.30f), strokeWidth = 2.0f)
        drawLine(Color(0xFF1A1D21), Offset(w * rx, h * 0.74f), Offset(w * rx, h * 0.92f), strokeWidth = 2.0f)
      }
      // Faceplate
      drawRoundRect(Color(0xFF363B41), Offset(w * 0.06f, h * 0.31f), Size(w * 0.73f, h * 0.42f), CornerRadius(4f, 4f))
      drawCenteredLabel(measurer, "CHNT", Offset(w * 0.19f, h * 0.36f), Color.White, 6.2f)
      drawCenteredLabel(measurer, "NXC-65", Offset(w * 0.21f, h * 0.44f), Color(0xFFE5E7EB), 5.6f)
      drawCenteredLabel(measurer, "30kW/400V", Offset(w * 0.58f, h * 0.41f), Color(0xFFB0BEC5), 4.8f)
      // Center plunger window
      drawRoundRect(Color(0xFF1E2226), Offset(w * 0.36f, h * 0.48f), Size(w * 0.18f, h * 0.18f), CornerRadius(3f, 3f))
      drawRoundRect(
        color = if (isEnergized) Color(0xFF00E676) else Color(0xFF4B5563),
        topLeft = Offset(w * 0.39f, if (isEnergized) h * 0.53f else h * 0.50f),
        size = Size(w * 0.12f, h * 0.10f),
        cornerRadius = CornerRadius(2f, 2f),
      )
      // Mini QR badge bottom-right of faceplate
      drawRoundRect(Color(0xFFD1D5DB), Offset(w * 0.58f, h * 0.56f), Size(w * 0.13f, h * 0.13f), CornerRadius(2f, 2f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.60f, h * 0.58f), Size(w * 0.09f, h * 0.09f), CornerRadius(1f, 1f), style = Stroke(1.3f))
      drawCenteredLabel(
        measurer,
        if (isEnergized) "PULL IN" else "AC-3 65A",
        Offset(w * 0.24f, h * 0.65f),
        if (isEnergized) Color(0xFF69F0AE) else Color(0xFFCBD5E1),
        5.0f,
      )
    }

    ComponentType.CHINT_NXC_100 -> {
      // Heavy-duty matte charcoal CHNT NXC-100 with dual side aux banks
      drawRoundRect(Color(0xFF282C31), Offset(w * 0.16f, h * 0.02f), Size(w * 0.68f, h * 0.96f), CornerRadius(5f, 5f))
      drawRoundRect(Color(0xFF33383E), Offset(w * 0.03f, h * 0.21f), Size(w * 0.15f, h * 0.62f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF33383E), Offset(w * 0.82f, h * 0.21f), Size(w * 0.15f, h * 0.62f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF16191D), Offset(w * 0.16f, h * 0.02f), Size(w * 0.68f, h * 0.96f), CornerRadius(5f, 5f), style = Stroke(1.5f))
      // Silver clamp cages around top & bottom main poles
      for (rx in listOf(0.26f, 0.50f, 0.74f)) {
        drawRoundRect(Color(0xFF9AA3AD), Offset(w * (rx - 0.07f), h * 0.155f), Size(w * 0.14f, h * 0.13f), CornerRadius(2f, 2f), style = Stroke(1.4f))
        drawRoundRect(Color(0xFF9AA3AD), Offset(w * (rx - 0.07f), h * 0.795f), Size(w * 0.14f, h * 0.13f), CornerRadius(2f, 2f), style = Stroke(1.4f))
      }
      // Center nameplate
      drawRoundRect(Color(0xFF373C43), Offset(w * 0.18f, h * 0.32f), Size(w * 0.64f, h * 0.42f), CornerRadius(4f, 4f))
      drawCenteredLabel(measurer, "CHNT", Offset(w * 0.31f, h * 0.38f), Color.White, 6.2f)
      drawCenteredLabel(measurer, "NXC-100", Offset(w * 0.31f, h * 0.46f), Color(0xFFE5E7EB), 5.6f)
      drawCenteredLabel(measurer, "Ith 135A", Offset(w * 0.31f, h * 0.54f), Color(0xFFCBD5E1), 4.8f)
      // Center plunger & QR
      drawRoundRect(Color(0xFF1E2226), Offset(w * 0.45f, h * 0.46f), Size(w * 0.16f, h * 0.16f), CornerRadius(3f, 3f))
      drawRoundRect(
        color = if (isEnergized) Color(0xFF00E676) else Color(0xFF2563EB),
        topLeft = Offset(w * 0.47f, if (isEnergized) h * 0.50f else h * 0.48f),
        size = Size(w * 0.12f, h * 0.10f),
        cornerRadius = CornerRadius(2f, 2f),
      )
      drawRoundRect(Color(0xFFD1D5DB), Offset(w * 0.65f, h * 0.58f), Size(w * 0.11f, h * 0.12f), CornerRadius(2f, 2f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.67f, h * 0.60f), Size(w * 0.07f, h * 0.08f), CornerRadius(1f, 1f), style = Stroke(1.2f))
    }

    ComponentType.CHINT_NC2_150 -> {
      // Top & bottom silver copper/aluminum busbar lug tabs (1/L1..6/T3)
      for (rx in listOf(0.14f, 0.35f, 0.56f)) {
        drawRoundRect(Color(0xFFC8D0D8), Offset(w * (rx - 0.06f), h * 0.02f), Size(w * 0.12f, h * 0.13f), CornerRadius(2f, 2f))
        drawRoundRect(Color(0xFF7B8590), Offset(w * (rx - 0.06f), h * 0.02f), Size(w * 0.12f, h * 0.13f), CornerRadius(2f, 2f), style = Stroke(1.1f))
        drawRoundRect(Color(0xFFC8D0D8), Offset(w * (rx - 0.06f), h * 0.85f), Size(w * 0.12f, h * 0.13f), CornerRadius(2f, 2f))
        drawRoundRect(Color(0xFF7B8590), Offset(w * (rx - 0.06f), h * 0.85f), Size(w * 0.12f, h * 0.13f), CornerRadius(2f, 2f), style = Stroke(1.1f))
      }
      // Matte black main NC2-150 housing + orange side indicator
      drawRoundRect(Color(0xFF1E2226), Offset(w * 0.04f, h * 0.14f), Size(w * 0.63f, h * 0.72f), CornerRadius(5f, 5f))
      drawRoundRect(
        color = if (isEnergized) Color(0xFF00E676) else Color(0xFFE67E22),
        topLeft = Offset(w * 0.02f, h * 0.42f),
        size = Size(w * 0.03f, h * 0.14f),
        cornerRadius = CornerRadius(1.5f, 1.5f),
      )
      drawCenteredLabel(measurer, "CHNT", Offset(w * 0.16f, h * 0.35f), Color.White, 6.4f)
      drawLine(Color(0xFFE5E7EB), Offset(w * 0.28f, h * 0.35f), Offset(w * 0.62f, h * 0.35f), strokeWidth = 2.2f)
      drawCenteredLabel(measurer, "NC2-150", Offset(w * 0.18f, h * 0.49f), Color(0xFFE5E7EB), 5.6f)
      drawCenteredLabel(measurer, "Ith 200A", Offset(w * 0.49f, h * 0.48f), Color(0xFFCBD5E1), 4.8f)
      drawCenteredLabel(measurer, "150A 75kW", Offset(w * 0.49f, h * 0.56f), Color(0xFF9CA3AF), 4.6f)
      drawRoundRect(
        color = if (isEnergized) Color(0xFF00E676) else Color(0xFF374151),
        topLeft = Offset(w * 0.44f, h * 0.64f),
        size = Size(w * 0.18f, h * 0.09f),
        cornerRadius = CornerRadius(2f, 2f),
      )
      // Right-side F4-22 auxiliary block
      drawRoundRect(Color(0xFF33383E), Offset(w * 0.67f, h * 0.18f), Size(w * 0.30f, h * 0.64f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.67f, h * 0.18f), Size(w * 0.30f, h * 0.64f), CornerRadius(4f, 4f), style = Stroke(1.2f))
      drawCenteredLabel(measurer, "CHNT F4-22", Offset(w * 0.82f, h * 0.44f), Color(0xFFE5E7EB), 4.6f)
      drawRoundRect(
        color = if (isEnergized) Color(0xFF00E676) else Color(0xFF1F2429),
        topLeft = Offset(w * 0.78f, h * 0.52f),
        size = Size(w * 0.08f, h * 0.08f),
        cornerRadius = CornerRadius(1.5f, 1.5f),
      )
    }

    ComponentType.MODULAR_AC_CONTACTOR -> {
      drawRoundRect(Color(0xFFF1F4F7), Offset(w * 0.04f, h * 0.02f), Size(w * 0.92f, h * 0.96f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFF9AA5B1), Offset(w * 0.04f, h * 0.02f), Size(w * 0.92f, h * 0.96f), CornerRadius(6f, 6f), style = Stroke(1.5f))
      drawRoundRect(Color(0xFFD8DFE6), Offset(w * 0.06f, h * 0.04f), Size(w * 0.88f, h * 0.18f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFFD8DFE6), Offset(w * 0.06f, h * 0.78f), Size(w * 0.88f, h * 0.18f), CornerRadius(4f, 4f))
      drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.26f), Size(w * 0.80f, h * 0.11f), CornerRadius(2f, 2f))
      drawCenteredLabel(measurer, "CHINT NCH8", Offset(w * 0.50f, h * 0.315f), Color.White, 5.2f)
      drawRoundRect(
        color = if (isEnergized) Color(0xFF2E7D32) else Color(0xFFCFD8DC),
        topLeft = Offset(w * 0.24f, h * 0.43f),
        size = Size(w * 0.52f, h * 0.22f),
        cornerRadius = CornerRadius(4f, 4f),
      )
      drawCenteredLabel(measurer, if (isEnergized) "ON" else "KM", Offset(w * 0.50f, h * 0.54f), if (isEnergized) Color.White else Color(0xFF37474F), 7f)
    }

    ComponentType.LEVEL_CTRL_RELAY -> {
      drawRoundRect(Color(0xFFCFD8DC), Offset(w * 0.04f, h * 0.04f), Size(w * 0.92f, h * 0.92f), CornerRadius(6f, 6f))
      drawRoundRect(Color.White, Offset(w * 0.14f, h * 0.24f), Size(w * 0.72f, h * 0.44f), CornerRadius(4f, 4f))
      drawCenteredLabel(measurer, "CHINT JYB-714", Offset(w * 0.50f, h * 0.34f), ChintBlue, 6f)
      drawCircle(if (isEnergized && isOn) Color(0xFF00E676) else Color(0xFF90A4AE), 4.5f, Offset(w * 0.50f, h * 0.49f))
      drawCenteredLabel(
        measurer,
        if (isEnergized && isOn) "PUMP ON" else "STANDBY",
        Offset(w * 0.50f, h * 0.61f),
        if (isEnergized && isOn) Color(0xFF15803D) else Color(0xFF4B5563),
        5.0f,
      )
    }

    ComponentType.AUXILIARY_RELAY_AC,
    ComponentType.AUXILIARY_RELAY_DC -> {
      drawRoundRect(Color(0xFF262B30), Offset(w * 0.08f, h * 0.03f), Size(w * 0.84f, h * 0.94f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.10f, h * 0.04f), Size(w * 0.80f, h * 0.16f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.10f, h * 0.68f), Size(w * 0.80f, h * 0.28f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFFE0E5EA), Offset(w * 0.18f, h * 0.24f), Size(w * 0.64f, h * 0.38f), CornerRadius(4f, 4f))
      val label = if (type == ComponentType.AUXILIARY_RELAY_DC) "CHINT DC" else "CHINT AC"
      drawCenteredLabel(measurer, label, Offset(w * 0.50f, h * 0.33f), ChintBlue, 5.8f)
      drawCenteredLabel(measurer, "JZX-22F", Offset(w * 0.50f, h * 0.43f), Color(0xFF1F2937), 5.6f)
      drawCircle(if (isEnergized) Color(0xFF00E676) else Color(0xFF9E9E9E), 4.5f, Offset(w * 0.50f, h * 0.54f))
    }

    ComponentType.RELAY_8PIN -> {
      // Black 8-pin segmented screw terminal socket base (top 3-4-5-6, bottom 2-1-8-7)
      drawRoundRect(Color(0xFF1F2327), Offset(w * 0.06f, h * 0.02f), Size(w * 0.88f, h * 0.96f), CornerRadius(5f, 5f))
      for (rx in listOf(0.30f, 0.50f, 0.70f)) {
        drawLine(Color(0xFF0F1215), Offset(w * rx, h * 0.02f), Offset(w * rx, h * 0.20f), strokeWidth = 1.6f)
        drawLine(Color(0xFF0F1215), Offset(w * rx, h * 0.80f), Offset(w * rx, h * 0.98f), strokeWidth = 1.6f)
      }
      // Translucent polycarbonate clear dome housing
      drawRoundRect(
        color = if (isEnergized) Color(0xFFE8F5E9) else Color(0xFFE4E8EC),
        topLeft = Offset(w * 0.06f, h * 0.21f),
        size = Size(w * 0.88f, h * 0.58f),
        cornerRadius = CornerRadius(4f, 4f),
      )
      drawRoundRect(Color(0xFF90A4AE), Offset(w * 0.06f, h * 0.21f), Size(w * 0.88f, h * 0.58f), CornerRadius(4f, 4f), style = Stroke(1.4f))
      // Internal copper coil yoke & pivoting contact blades (shift clearly toward NO when energized)
      drawRoundRect(Color(0xFF2B3036), Offset(w * 0.14f, h * 0.34f), Size(w * 0.72f, h * 0.12f), CornerRadius(2f, 2f))
      val bladeTilt = if (isEnergized) w * 0.045f else -w * 0.02f
      for (bx in listOf(0.22f, 0.41f, 0.59f, 0.78f)) {
        val baseX = w * bx
        drawLine(
          color = Color(0xFFB45309),
          start = Offset(baseX, h * 0.70f),
          end = Offset(baseX + bladeTilt, h * 0.45f),
          strokeWidth = 4.2f,
          cap = StrokeCap.Round,
        )
        drawCircle(
          color = if (isEnergized) Color(0xFF22C55E) else Color(0xFFF59E0B),
          radius = 3.2f,
          center = Offset(baseX + bladeTilt, h * 0.46f),
        )
      }
      drawCenteredLabel(measurer, "OMRON MY2", Offset(w * 0.50f, h * 0.40f), Color.White, 5.0f)
      drawCenteredLabel(
        measurer,
        if (isEnergized) "COIL ON" else "220V AC",
        Offset(w * 0.50f, h * 0.67f),
        if (isEnergized) Color(0xFF15803D) else Color(0xFF1F2937),
        5.2f,
      )
      drawCircle(if (isEnergized) Color(0xFF00E676) else Color(0xFF9CA3AF), 4f, Offset(w * 0.50f, h * 0.28f))
    }

    ComponentType.ON_DELAY_TIMER,
    ComponentType.OFF_DELAY_TIMER,
    ComponentType.TWIN_TIMER_RELAY,
    ComponentType.CHINT_STAR_DELTA_TIMER -> {
      drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.04f, h * 0.03f), Size(w * 0.92f, h * 0.94f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFFD5DCE2), Offset(w * 0.06f, h * 0.04f), Size(w * 0.88f, h * 0.17f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFFD5DCE2), Offset(w * 0.06f, h * 0.79f), Size(w * 0.88f, h * 0.17f), CornerRadius(4f, 4f))
      drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.10f), CornerRadius(2.5f, 2.5f))
      val code = when (type) {
        ComponentType.ON_DELAY_TIMER -> "CHINT JSZ3A"
        ComponentType.OFF_DELAY_TIMER -> "CHINT JSZ3F"
        ComponentType.CHINT_STAR_DELTA_TIMER -> "CHINT JSZ3Y"
        else -> "CHINT DH48S"
      }
      drawCenteredLabel(measurer, code, Offset(w * 0.50f, h * 0.29f), Color.White, 5.5f)
      drawRoundRect(Color(0xFF212529), Offset(w * 0.12f, h * 0.365f), Size(w * 0.76f, h * 0.265f), CornerRadius(4f, 4f))
      val mode = when (type) {
        ComponentType.ON_DELAY_TIMER -> "TON"
        ComponentType.OFF_DELAY_TIMER -> "TOFF"
        ComponentType.CHINT_STAR_DELTA_TIMER -> "Y-Δ"
        else -> "TWIN"
      }
      val pct = (timerProgress * timerSeconds)
      val display = if (isEnergized || timerProgress > 0f) String.format("%.1fs", pct) else "${timerSeconds.toInt()}s"
      val outLabel = when {
        type == ComponentType.CHINT_STAR_DELTA_TIMER && !isEnergized -> "IDLE"
        isTimerTriggered -> "15-18 ●"
        else -> "15-16"
      }
      drawCenteredLabel(
        measurer,
        "$mode $display",
        Offset(w * 0.50f, h * 0.455f),
        if (isTimerTriggered) Color(0xFF4ADE80) else Color(0xFFFF5252),
        6.8f,
      )
      drawCenteredLabel(
        measurer,
        outLabel,
        Offset(w * 0.50f, h * 0.575f),
        if (isTimerTriggered) Color(0xFF86EFAC) else Color(0xFFCBD5E1),
        5.0f,
      )
      drawCircle(if (isEnergized) Color(0xFF00E676) else Color(0xFF475569), 3.6f, Offset(w * 0.20f, h * 0.455f))
      drawCircle(if (isTimerTriggered) Color(0xFFFF5252) else Color(0xFF475569), 3.6f, Offset(w * 0.80f, h * 0.455f))
      drawRect(Color(0xFF37474F), Offset(w * 0.14f, h * 0.66f), Size(w * 0.72f, h * 0.06f))
      if (timerProgress > 0f) {
        drawRect(
          if (isTimerTriggered) Color(0xFF00E676) else Color(0xFFFBBF24),
          Offset(w * 0.14f, h * 0.66f),
          Size(w * 0.72f * timerProgress, h * 0.06f),
        )
      }
    }

    ComponentType.TIMER_AH3_3 -> {
      // Black 8-pin segmented screw terminal socket base (top 3-4-5-6, bottom 2-1-8-7)
      drawRoundRect(Color(0xFF1F2327), Offset(w * 0.06f, h * 0.02f), Size(w * 0.88f, h * 0.96f), CornerRadius(5f, 5f))
      for (rx in listOf(0.30f, 0.50f, 0.70f)) {
        drawLine(Color(0xFF0F1215), Offset(w * rx, h * 0.02f), Offset(w * rx, h * 0.20f), strokeWidth = 1.6f)
        drawLine(Color(0xFF0F1215), Offset(w * rx, h * 0.80f), Offset(w * rx, h * 0.98f), strokeWidth = 1.6f)
      }
      // Classic warm-beige AH3-3 outer bezel + dark grey dial face
      drawRoundRect(Color(0xFFD5CFC2), Offset(w * 0.06f, h * 0.21f), Size(w * 0.88f, h * 0.58f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFF2B2F34), Offset(w * 0.10f, h * 0.23f), Size(w * 0.80f, h * 0.54f), CornerRadius(3f, 3f))
      // ON (green) & UP/TIME (red) LEDs
      drawCircle(if (isEnergized) Color(0xFF00E676) else Color(0xFF1E4620), 4f, Offset(w * 0.20f, h * 0.29f))
      drawCenteredLabel(measurer, "ON", Offset(w * 0.20f, h * 0.34f), Color(0xFFCBD5E1), 4.2f)
      val timedOut = isTimerTriggered || (isEnergized && timerProgress >= 0.99f)
      drawCircle(if (timedOut) Color(0xFFFF1744) else Color(0xFF5C1A1A), 4f, Offset(w * 0.80f, h * 0.29f))
      drawCenteredLabel(measurer, "UP", Offset(w * 0.80f, h * 0.34f), Color(0xFFCBD5E1), 4.2f)
      // Central calibrated dial knob (0..30s) with rotating red needle
      val dialCenter = Offset(w * 0.50f, h * 0.48f)
      val dialR = minOf(w, h) * 0.19f
      drawCircle(Color(0xFF1B1F23), radius = dialR, center = dialCenter)
      drawCircle(Color(0xFFD1D5DB), radius = dialR, center = dialCenter, style = Stroke(1.5f))
      drawCircle(Color(0xFFE5E7EB).copy(alpha = 0.28f), radius = dialR * 0.45f, center = dialCenter)
      val angleDeg = 135f + timerProgress * 270f
      val rad = Math.toRadians(angleDeg.toDouble())
      drawLine(
        color = Color(0xFFFF3B30),
        start = dialCenter,
        end = Offset(dialCenter.x + (dialR * 0.85f * cos(rad)).toFloat(), dialCenter.y + (dialR * 0.85f * sin(rad)).toFloat()),
        strokeWidth = 2.4f,
        cap = StrokeCap.Round,
      )
      drawCenteredLabel(measurer, if (timedOut) "8-6 ●" else "AH3-3", Offset(w * 0.28f, h * 0.69f), if (timedOut) Color(0xFF4ADE80) else Color(0xFFE5E7EB), 4.8f)
      val remText = if (isEnergized) String.format("%.1fs", timerProgress * timerSeconds) else "0-${timerSeconds.toInt()}s"
      drawCenteredLabel(measurer, remText, Offset(w * 0.72f, h * 0.69f), Color(0xFF93C5FD), 4.8f)
    }

    ComponentType.CHINT_PHASE_RELAY -> {
      drawRoundRect(Color(0xFFF1F4F7), Offset(w * 0.04f, h * 0.03f), Size(w * 0.92f, h * 0.94f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFFD5DCE2), Offset(w * 0.06f, h * 0.04f), Size(w * 0.88f, h * 0.17f), CornerRadius(4f, 4f))
      drawRoundRect(Color(0xFFD5DCE2), Offset(w * 0.06f, h * 0.79f), Size(w * 0.88f, h * 0.17f), CornerRadius(4f, 4f))
      drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.11f), CornerRadius(3f, 3f))
      drawCenteredLabel(measurer, "CHINT XJ3-G", Offset(w * 0.50f, h * 0.295f), Color.White, 5.8f)
      drawRoundRect(Color(0xFF263238), Offset(w * 0.16f, h * 0.39f), Size(w * 0.68f, h * 0.32f), CornerRadius(4f, 4f))
      drawCircle(if (isEnergized) Color(0xFF00E676) else Color(0xFFFF1744), 5f, Offset(w * 0.34f, h * 0.50f))
      drawCenteredLabel(
        measurer,
        if (isEnergized) "PHASE OK" else "FAULT",
        Offset(w * 0.60f, h * 0.50f),
        if (isEnergized) Color(0xFF69F0AE) else Color(0xFFFF8A80),
        6.0f,
      )
      drawCenteredLabel(measurer, "380V SEQ", Offset(w * 0.50f, h * 0.63f), Color(0xFFB0BEC5), 5.4f)
    }

    ComponentType.SOLENOID_VALVE_AC,
    ComponentType.SOLENOID_VALVE_DC -> {
      drawRoundRect(Color(0xFF90A4AE), Offset(w * 0.10f, h * 0.30f), Size(w * 0.56f, h * 0.48f), CornerRadius(5f, 5f))
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.22f, h * 0.14f), Size(w * 0.36f, h * 0.30f), CornerRadius(4f, 4f))
      drawCenteredLabel(
        measurer,
        if (isEnergized) "OPEN" else "CHINT YV",
        Offset(w * 0.40f, h * 0.29f),
        if (isEnergized) Color(0xFF69F0AE) else Color.White,
        6f,
      )
    }

    ComponentType.SSR_AC,
    ComponentType.SSR_DC,
    ComponentType.THREE_PHASE_SSR -> {
      drawRoundRect(Color(0xFF1F2429), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.16f, h * 0.24f), Size(w * 0.68f, h * 0.52f), CornerRadius(4f, 4f))
      drawCenteredLabel(measurer, "CHINT NSSR", Offset(w * 0.50f, h * 0.40f), ChintBlue, 6.2f)
      drawCircle(if (isEnergized) Color(0xFFFF1744) else Color(0xFF78909C), 4.5f, Offset(w * 0.50f, h * 0.62f))
    }

    ComponentType.MAGNETIC_BALLAST,
    ComponentType.E_BALLAST -> {
      drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.06f, h * 0.12f), Size(w * 0.88f, h * 0.76f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.06f, h * 0.12f), Size(w * 0.88f, h * 0.76f), CornerRadius(6f, 6f), style = Stroke(1.5f))
      drawCenteredLabel(measurer, if (type == ComponentType.E_BALLAST) "CHINT NEB" else "CHINT NBL", Offset(w * 0.52f, h * 0.50f), ChintBlue, 7f)
    }

    ComponentType.FLUOR_STARTER -> {
      if (isEnergized) {
        drawCircle(Color(0xFFFF9800).copy(alpha = 0.40f), radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.52f))
      }
      drawRoundRect(Color(0xFFF5F7FA), Offset(w * 0.20f, h * 0.16f), Size(w * 0.60f, h * 0.76f), CornerRadius(12f, 12f))
      drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.20f, h * 0.16f), Size(w * 0.60f, h * 0.76f), CornerRadius(12f, 12f), style = Stroke(1.5f))
      drawCircle(if (isEnergized) Color(0xFFFF9800) else Color(0xFFCFD8DC), radius = 3.5f, center = Offset(w * 0.50f, h * 0.38f))
      drawCenteredLabel(measurer, "CHINT", Offset(w * 0.50f, h * 0.58f), ChintBlue, 5.8f)
      drawCenteredLabel(measurer, "S10", Offset(w * 0.50f, h * 0.74f), Color(0xFF475569), 5.0f)
    }

    // ── SENSOR DEVICES ──────────────────────────────────────────────────────
    ComponentType.FLOAT_SWITCH -> {
      drawRoundRect(ChintCyan, Offset(w * 0.12f, h * 0.40f), Size(w * 0.34f, h * 0.48f), CornerRadius(6f, 6f))
      drawLine(Color(0xFF212121), Offset(w * 0.29f, h * 0.40f), Offset(w * 0.50f, h * 0.24f), 3f)
      drawCenteredLabel(measurer, if (isOn) "HI" else "LO", Offset(w * 0.29f, h * 0.64f), Color.White, 7.5f)
    }

    ComponentType.PRESSURE_GAUGE -> {
      val c = Offset(w * 0.46f, h * 0.54f)
      val r = minOf(w, h) * 0.36f
      drawCircle(Color.White, radius = r, center = c)
      drawCircle(ChintBlue, radius = r, center = c, style = Stroke(3f))
      val angle = if (isOn) -35.0 else -145.0
      val rad = Math.toRadians(angle)
      drawLine(Color(0xFFD32F2F), c, Offset(c.x + (r * 0.72f * cos(rad)).toFloat(), c.y + (r * 0.72f * sin(rad)).toFloat()), 2.5f)
      drawCenteredLabel(measurer, "YXC-100", Offset(c.x, c.y + r * 0.45f), Color(0xFF37474F), 5.8f)
    }

    ComponentType.PROXIMITY_NO,
    ComponentType.PROXIMITY_NC,
    ComponentType.NPN_PROX_NO,
    ComponentType.NPN_PROX_NC,
    ComponentType.PNP_PROX_NO,
    ComponentType.PNP_PROX_NC -> {
      drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.26f, h * 0.24f), Size(w * 0.56f, h * 0.52f), CornerRadius(4f, 4f))
      drawRoundRect(ChintBlue, Offset(w * 0.80f, h * 0.26f), Size(w * 0.14f, h * 0.48f), CornerRadius(4f, 4f))
      drawCircle(if (isOn) Color(0xFF00E676) else Color(0xFF455A64), 4f, Offset(w * 0.34f, h * 0.50f))
      drawCenteredLabel(measurer, if (isOn) "DET" else "CHINT", Offset(w * 0.56f, h * 0.50f), Color(0xFF1F2937), 6f)
    }

    // ── POWER & METERING ────────────────────────────────────────────────────
    ComponentType.ENERGY_METER_1PH,
    ComponentType.ENERGY_METER_3PH -> {
      drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f), CornerRadius(6f, 6f))
      drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.10f), Size(w * 0.80f, h * 0.12f), CornerRadius(3f, 3f))
      drawCenteredLabel(
        measurer,
        if (type == ComponentType.ENERGY_METER_1PH) "CHINT DDSU666" else "CHINT DTSU666",
        Offset(w * 0.50f, h * 0.16f),
        Color.White,
        5.5f,
      )
      drawRoundRect(Color(0xFF263238), Offset(w * 0.16f, h * 0.26f), Size(w * 0.68f, h * 0.30f), CornerRadius(4f, 4f))
      val kwhText = String.format("%.2f kWh", meterReading?.kwh ?: 0.0)
      drawCenteredLabel(measurer, kwhText, Offset(w * 0.50f, h * 0.41f), Color(0xFF69F0AE), 7f)
      val vText = "${(meterReading?.volts ?: 0f).toInt()}V"
      drawCenteredLabel(measurer, vText, Offset(w * 0.50f, h * 0.68f), Color(0xFF1F2937), 7f)
    }

    ComponentType.ELECTRICITY_METER -> {
      drawCircle(Color(0xFFECEFF1), radius = w * 0.40f, center = Offset(w * 0.50f, h * 0.50f))
      drawCircle(ChintBlue, radius = w * 0.40f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(2.5f))
      drawRoundRect(Color.White, Offset(w * 0.24f, h * 0.32f), Size(w * 0.52f, h * 0.20f), CornerRadius(3f, 3f))
      drawCenteredLabel(measurer, String.format("%.1f", meterReading?.kwh ?: 0.0), Offset(w * 0.50f, h * 0.42f), Color(0xFF1F2937), 7f)
      drawCenteredLabel(measurer, "CHINT DD862", Offset(w * 0.50f, h * 0.64f), ChintBlue, 5.2f)
    }

    ComponentType.CURRENT_TRANSFORMER -> {
      drawRoundRect(ChintCyan, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.56f), CornerRadius(12f, 12f))
      drawCircle(Color(0xFFECEFF1), radius = w * 0.16f, center = Offset(w * 0.50f, h * 0.50f))
      drawCenteredLabel(measurer, "CHINT", Offset(w * 0.25f, h * 0.50f), Color.White, 5.5f)
    }

    ComponentType.SMPS -> {
      drawRoundRect(Color(0xFFCFD8DC), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFF263238), Offset(w * 0.14f, h * 0.14f), Size(w * 0.72f, h * 0.52f), CornerRadius(4f, 4f))
      drawCenteredLabel(measurer, "CHINT NDR-120", Offset(w * 0.50f, h * 0.24f), Color(0xFF93C5FD), 5.6f)
      drawCenteredLabel(
        measurer,
        if (isEnergized) "24V DC OK" else "24V 5A",
        Offset(w * 0.50f, h * 0.45f),
        if (isEnergized) Color(0xFF69F0AE) else Color.White,
        7f,
      )
    }

    ComponentType.CONTROL_TRANSFORMER -> {
      drawRoundRect(ChintBlue, Offset(w * 0.08f, h * 0.08f), Size(w * 0.84f, h * 0.84f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFF212529), Offset(w * 0.12f, h * 0.28f), Size(w * 0.76f, h * 0.44f), CornerRadius(3f, 3f))
      drawCenteredLabel(measurer, if (isEnergized) "24V~ ON" else "CHINT NDK", Offset(w * 0.50f, h * 0.50f), Color.White, 6.8f)
    }

    ComponentType.VOLTMETER_AC,
    ComponentType.AMMETER_AC -> {
      drawRoundRect(Color(0xFF455A64), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.74f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFFF5F5F5), Offset(w * 0.14f, h * 0.12f), Size(w * 0.72f, h * 0.56f), CornerRadius(4f, 4f))
      val isVolt = type == ComponentType.VOLTMETER_AC
      val value = if (isVolt) (meterReading?.volts ?: 0f) else (meterReading?.amps ?: 0f)
      val maxVal = if (isVolt) 450f else 15f
      val fraction = (value / maxVal).coerceIn(0f, 1f)
      val angleDeg = -140f + fraction * 100f
      val pivot = Offset(w * 0.50f, h * 0.62f)
      val rad = Math.toRadians(angleDeg.toDouble())
      val needleLen = w * 0.34f
      drawLine(
        color = Color(0xFFD32F2F),
        start = pivot,
        end = Offset(pivot.x + (needleLen * cos(rad)).toFloat(), pivot.y + (needleLen * sin(rad)).toFloat()),
        strokeWidth = 2.5f,
        cap = StrokeCap.Round,
      )
      val readout = if (isVolt) "${value.toInt()}V~" else String.format("%.1fA~", value)
      drawCenteredLabel(measurer, readout, Offset(w * 0.50f, h * 0.44f), Color(0xFF1F2937), 7.2f)
      drawCenteredLabel(measurer, "CHINT NP1", Offset(w * 0.50f, h * 0.22f), ChintBlue, 5.2f)
    }

    ComponentType.CHINT_DIGITAL_VOLTMETER,
    ComponentType.CHINT_DIGITAL_AMMETER -> {
      drawRoundRect(Color(0xFF263238), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.74f), CornerRadius(6f, 6f))
      drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.10f), Size(w * 0.80f, h * 0.12f), CornerRadius(3f, 3f))
      val isVolt = type == ComponentType.CHINT_DIGITAL_VOLTMETER
      drawCenteredLabel(measurer, if (isVolt) "CHINT NPV-D" else "CHINT NPA-D", Offset(w * 0.50f, h * 0.16f), Color.White, 5.5f)
      drawRoundRect(Color(0xFF111417), Offset(w * 0.14f, h * 0.28f), Size(w * 0.72f, h * 0.38f), CornerRadius(4f, 4f))
      val value = if (isVolt) (meterReading?.volts ?: 0f) else (meterReading?.amps ?: 0f)
      val readout = if (isVolt) "${value.toInt()} V" else String.format("%.1f A", value)
      drawCenteredLabel(
        measurer,
        readout,
        Offset(w * 0.50f, h * 0.47f),
        if (isEnergized) Color(0xFFFF3D00) else Color(0xFF7F1D1D),
        10.5f,
      )
    }

    // ── OTHER ───────────────────────────────────────────────────────────────
    ComponentType.WIRE_NUTS -> {
      drawRoundRect(Color(0xFFFDD835), Offset(w * 0.22f, h * 0.26f), Size(w * 0.56f, h * 0.64f), CornerRadius(8f, 8f))
      drawCenteredLabel(measurer, "CHINT", Offset(w * 0.50f, h * 0.58f), Color(0xFF5D4037), 5.8f)
    }

    ComponentType.EARTH_BAR_V, ComponentType.EARTH_BAR_H -> {
      drawRoundRect(Color(0xFF81C784), Offset(w * 0.10f, h * 0.10f), Size(w * 0.80f, h * 0.80f), CornerRadius(4f, 4f))
    }

    ComponentType.NEUTRAL_BAR_V, ComponentType.NEUTRAL_BAR_H -> {
      drawRoundRect(Color(0xFFCFD8DC), Offset(w * 0.10f, h * 0.10f), Size(w * 0.80f, h * 0.80f), CornerRadius(4f, 4f))
    }

    ComponentType.SINGLE_TERMINAL -> {
      drawCenteredLabel(measurer, "L", Offset(w * 0.50f, h * 0.24f), Color(0xFFB71C1C), 9.5f)
    }

    ComponentType.TERMINAL_BLOCK_2,
    ComponentType.TERMINAL_BLOCK_3,
    ComponentType.TERMINAL_BLOCK_4,
    ComponentType.TERMINAL_BLOCK_6,
    ComponentType.TERMINAL_BLOCK_12 -> {
      // Realistic translucent cream-white PA66 polyamide connector strip
      drawRoundRect(Color(0xFFF3EFE6), Offset(w * 0.03f, h * 0.06f), Size(w * 0.94f, h * 0.88f), CornerRadius(6f, 6f))
      drawRoundRect(Color(0xFF94A3B8), Offset(w * 0.03f, h * 0.06f), Size(w * 0.94f, h * 0.88f), CornerRadius(6f, 6f), style = Stroke(1.6f))
      val isVertical = type == ComponentType.TERMINAL_BLOCK_2 || type == ComponentType.TERMINAL_BLOCK_4
      if (isVertical) {
        val rows = if (type == ComponentType.TERMINAL_BLOCK_2) 2 else 4
        val rowRys = if (rows == 2) listOf(0.24f, 0.76f) else listOf(0.14f, 0.38f, 0.62f, 0.86f)
        for (ry in rowRys) {
          // Brass tubular sleeve bridging A & B screw terminals horizontally
          drawRoundRect(
            color = Color(0xFFD4AF37),
            topLeft = Offset(w * 0.20f, h * (ry - 0.06f)),
            size = Size(w * 0.60f, h * 0.12f),
            cornerRadius = CornerRadius(3f, 3f),
          )
        }
        // Molded dielectric barrier ribs between pins
        for (i in 1 until rows) {
          val sepY = h * ((rowRys[i - 1] + rowRys[i]) * 0.5f)
          drawLine(Color(0xFFCBD5E1), Offset(w * 0.06f, sepY), Offset(w * 0.94f, sepY), strokeWidth = 2.5f)
        }
      } else {
        val pinRxs = when (type) {
          ComponentType.TERMINAL_BLOCK_3 -> listOf(0.20f, 0.50f, 0.80f)
          ComponentType.TERMINAL_BLOCK_6 -> listOf(0.10f, 0.26f, 0.42f, 0.58f, 0.74f, 0.90f)
          else -> (1..12).map { 0.06f + ((it - 1) / 11f) * 0.88f }
        }
        for (rx in pinRxs) {
          // Brass tubular insert sleeve bridging top A and bottom B screw terminals
          drawRoundRect(
            color = Color(0xFFD4AF37),
            topLeft = Offset(w * rx - 5f, h * 0.18f),
            size = Size(10f, h * 0.64f),
            cornerRadius = CornerRadius(3f, 3f),
          )
        }
        // Molded PA66 barrier ribs between adjacent poles
        for (i in 1 until pinRxs.size) {
          val sepX = w * ((pinRxs[i - 1] + pinRxs[i]) * 0.5f)
          drawLine(Color(0xFFCBD5E1), Offset(sepX, h * 0.09f), Offset(sepX, h * 0.91f), strokeWidth = 2.2f)
        }
      }
    }

    else -> Unit
  }
}
