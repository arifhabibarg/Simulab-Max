package com.example.ui.canvas

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.example.model.ComponentType
import com.example.model.CustomComponentDef
import com.example.model.CustomComponentRole
import com.example.model.MeterReading
import com.example.model.TerminalSpec
import com.example.model.TerminalTone
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val ChintBlue = Color(0xFF005BAC)
val ChintCyan = Color(0xFF0088CE)

fun terminalRingColor(tone: TerminalTone): Color = when (tone) {
  TerminalTone.LINE -> Color(0xFFB71C1C)
  TerminalTone.NEUTRAL -> Color(0xFF1565C0)
  TerminalTone.PE -> Color(0xFF2E7D32)
  TerminalTone.NC -> Color(0xFFF9A825)
  TerminalTone.NO -> Color(0xFF1B9E4B)
  TerminalTone.COIL -> Color(0xFFD97706)
  TerminalTone.COMMON -> Color(0xFF455A64)
}

fun DrawScope.drawScrewTerminal(
  center: Offset,
  radius: Float,
  tone: TerminalTone,
  isHighlighted: Boolean = false,
  isEnergized: Boolean = false,
) {
  val collar = terminalRingColor(tone)
  if (isHighlighted || isEnergized) {
    drawCircle(
      color = if (isHighlighted) Color(0xFF138457).copy(alpha = 0.42f) else Color(0xFFFFB300).copy(alpha = 0.45f),
      radius = radius * 1.72f,
      center = center,
    )
  }
  // Recessed dark molded screw well
  drawCircle(color = Color(0xFF161A1E), radius = radius * 1.12f, center = center)
  // Color-coded function safety collar
  drawCircle(
    color = collar,
    radius = radius * 1.02f,
    center = center,
    style = Stroke(width = (radius * 0.24f).coerceAtLeast(1.3f)),
  )
  // Brass/nickel screw head outer bevel & bright metallic face
  drawCircle(color = Color(0xFF9E7732), radius = radius * 0.80f, center = center)
  drawCircle(color = Color(0xFFDDBA6B), radius = radius * 0.68f, center = center)
  drawCircle(
    color = Color(0xFFF5E2A6).copy(alpha = 0.72f),
    radius = radius * 0.44f,
    center = Offset(center.x - radius * 0.14f, center.y - radius * 0.14f),
  )
  // Realistic Phillips "+" cross slot (slightly angled like real hardware screws)
  val arm = radius * 0.46f
  val slotStroke = (radius * 0.22f).coerceAtLeast(1.1f)
  val cosA = 0.951f // cos(18 deg)
  val sinA = 0.309f // sin(18 deg)
  drawLine(
    color = Color(0xFF2B200F),
    start = Offset(center.x - arm * cosA, center.y - arm * sinA),
    end = Offset(center.x + arm * cosA, center.y + arm * sinA),
    strokeWidth = slotStroke,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = Color(0xFF2B200F),
    start = Offset(center.x + arm * sinA, center.y - arm * cosA),
    end = Offset(center.x - arm * sinA, center.y + arm * cosA),
    strokeWidth = slotStroke,
    cap = StrokeCap.Round,
  )
}

fun DrawScope.drawTerminalSilkscreenTag(
  measurer: TextMeasurer,
  label: String,
  center: Offset,
  tone: TerminalTone,
  fontSizeSp: Float,
  pxPerDp: Float = 1f,
) {
  if (label.isBlank()) return
  val textColor = when (tone) {
    TerminalTone.COIL -> Color(0xFFFCD34D)
    TerminalTone.NO -> Color(0xFF86EFAC)
    TerminalTone.NC -> Color(0xFFFDE68A)
    TerminalTone.NEUTRAL -> Color(0xFF93C5FD)
    TerminalTone.PE -> Color(0xFFA7F3D0)
    else -> Color.White
  }
  val style = TextStyle(
    color = textColor,
    fontSize = fontSizeSp.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = (-0.2).sp,
  )
  val layout = measurer.measure(label, style = style)
  val padX = 2.6f * pxPerDp
  val padY = 0.9f * pxPerDp
  val boxW = layout.size.width + padX * 2f
  val boxH = layout.size.height + padY * 2f
  val topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f)
  drawRoundRect(
    color = Color(0xE6181D23),
    topLeft = topLeft,
    size = Size(boxW, boxH),
    cornerRadius = CornerRadius(2.5f * pxPerDp, 2.5f * pxPerDp),
  )
  drawRoundRect(
    color = Color(0x55FFFFFF),
    topLeft = topLeft,
    size = Size(boxW, boxH),
    cornerRadius = CornerRadius(2.5f * pxPerDp, 2.5f * pxPerDp),
    style = Stroke(width = 0.7f * pxPerDp),
  )
  drawText(
    textLayoutResult = layout,
    topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f),
  )
}

fun DrawScope.drawComponentTerminalLabels(
  type: ComponentType,
  compTopLeftPx: Offset,
  compWidthPx: Float,
  compHeightPx: Float,
  rotationDeg: Int,
  termRadiusPx: Float,
  measurer: TextMeasurer,
  pxPerDp: Float,
) {
  val specs = type.terminals
  if (specs.isEmpty()) return

  val unrotatedW = type.widthDp * pxPerDp
  val unrotatedH = type.heightDp * pxPerDp
  val cxU = unrotatedW / 2f
  val cyU = unrotatedH / 2f
  val cxR = compWidthPx / 2f
  val cyR = compHeightPx / 2f
  val normRot = ((rotationDeg % 360) + 360) % 360

  fun localToWorldPx(lx: Float, ly: Float): Offset {
    val px = lx - cxU
    val py = ly - cyU
    val (rx, ry) = when (normRot) {
      90 -> (cxR - py) to (cyR + px)
      180 -> (cxR - px) to (cyR - py)
      270 -> (cxR + py) to (cyR - px)
      else -> lx to ly
    }
    return Offset(compTopLeftPx.x + rx, compTopLeftPx.y + ry)
  }

  // Compute minimum horizontal gap among terminals on similar rows so dense 4P/8P strips fit neatly
  val minHorizDp = specs.minOfOrNull { s1 ->
    val sameRow = specs.filter { s2 ->
      s2 !== s1 && kotlin.math.abs(s2.ry - s1.ry) < 0.14f
    }
    sameRow.minOfOrNull { s2 -> kotlin.math.abs(s2.rx - s1.rx) * type.widthDp } ?: 999f
  } ?: 999f

  val baseFontSp = when {
    minHorizDp < 18f -> 5.0f
    minHorizDp < 24f -> 5.6f
    minHorizDp < 32f -> 6.1f
    else -> 6.6f
  }

  for (spec in specs) {
    val tx = spec.rx * unrotatedW
    val ty = spec.ry * unrotatedH

    val labelLocal: Offset
    var labelFontSp = baseFontSp

    when (type) {
      ComponentType.AC_CONTACTOR,
      ComponentType.AC_CONTACTOR_AUX -> {
        labelFontSp = 5.8f
        labelLocal = when {
          spec.id == "A1" -> Offset(tx, ty - termRadiusPx - 5.8f * pxPerDp)
          spec.id == "A2" -> Offset(tx, ty - termRadiusPx - 5.8f * pxPerDp)
          spec.ry < 0.30f -> Offset(tx, ty + termRadiusPx + 6.0f * pxPerDp)
          spec.ry > 0.70f -> Offset(tx, ty - termRadiusPx - 6.0f * pxPerDp)
          spec.rx < 0.50f -> Offset(tx + termRadiusPx + 10.5f * pxPerDp, ty)
          else -> Offset(tx - termRadiusPx - 10.5f * pxPerDp, ty)
        }
      }

      ComponentType.CHINT_NXC_65 -> {
        labelFontSp = 5.5f
        labelLocal = when {
          spec.id == "A1" || spec.id == "A2" -> Offset(tx, ty - termRadiusPx - 5.2f * pxPerDp)
          spec.rx > 0.82f -> Offset(tx - termRadiusPx - 11.5f * pxPerDp, ty)
          spec.ry < 0.35f -> Offset(tx, ty + termRadiusPx + 5.4f * pxPerDp)
          else -> Offset(tx, ty - termRadiusPx - 5.4f * pxPerDp)
        }
      }

      ComponentType.CHINT_NXC_100 -> {
        labelFontSp = 5.3f
        labelLocal = when {
          spec.id == "A1" || spec.id == "A2" -> Offset(tx, ty - termRadiusPx - 5.2f * pxPerDp)
          spec.rx < 0.16f -> Offset(tx + termRadiusPx + 11.5f * pxPerDp, ty)
          spec.rx > 0.84f -> Offset(tx - termRadiusPx - 11.5f * pxPerDp, ty)
          spec.ry < 0.35f -> Offset(tx, ty + termRadiusPx + 5.4f * pxPerDp)
          else -> Offset(tx, ty - termRadiusPx - 5.4f * pxPerDp)
        }
      }

      ComponentType.CHINT_NC2_150 -> {
        labelFontSp = if (spec.rx > 0.65f) 4.4f else 5.5f
        labelLocal = when {
          spec.rx > 0.65f && spec.ry < 0.50f -> Offset(tx, ty + termRadiusPx + 5.2f * pxPerDp)
          spec.rx > 0.65f && spec.ry >= 0.50f -> Offset(tx, ty - termRadiusPx - 5.2f * pxPerDp)
          spec.ry < 0.30f -> Offset(tx, ty + termRadiusPx + 5.2f * pxPerDp)
          else -> Offset(tx, ty - termRadiusPx - 5.2f * pxPerDp)
        }
      }

      ComponentType.RELAY_8PIN,
      ComponentType.TIMER_AH3_3 -> {
        labelFontSp = 5.8f
        labelLocal = if (spec.ry < 0.50f) {
          Offset(tx, ty + termRadiusPx + 5.4f * pxPerDp)
        } else {
          Offset(tx, ty - termRadiusPx - 5.4f * pxPerDp)
        }
      }

      ComponentType.OVERLOAD_RELAY -> {
        labelFontSp = 5.4f
        labelLocal = when {
          spec.ry < 0.25f -> Offset(tx, ty + termRadiusPx + 6.0f * pxPerDp)
          spec.ry < 0.72f -> Offset(tx, ty - termRadiusPx - 5.0f * pxPerDp)
          else -> Offset(tx, ty - termRadiusPx - 5.0f * pxPerDp)
        }
      }

      ComponentType.TERMINAL_BLOCK_3,
      ComponentType.TERMINAL_BLOCK_6,
      ComponentType.TERMINAL_BLOCK_12 -> {
        labelFontSp = if (type == ComponentType.TERMINAL_BLOCK_12) 4.4f else 5.2f
        labelLocal = if (spec.ry < 0.50f) {
          Offset(tx, unrotatedH * 0.50f)
        } else {
          continue
        }
      }

      ComponentType.TERMINAL_BLOCK_2,
      ComponentType.TERMINAL_BLOCK_4 -> {
        labelFontSp = 5.2f
        labelLocal = if (spec.rx < 0.50f) {
          Offset(unrotatedW * 0.50f, ty)
        } else {
          continue
        }
      }

      else -> {
        // Check if another terminal sits directly below or above (dual-row edge)
        val hasNeighborBelow = specs.any {
          it !== spec && kotlin.math.abs(it.rx - spec.rx) < 0.16f && it.ry > spec.ry && (it.ry - spec.ry) < 0.22f
        }
        val hasNeighborAbove = specs.any {
          it !== spec && kotlin.math.abs(it.rx - spec.rx) < 0.16f && it.ry < spec.ry && (spec.ry - it.ry) < 0.22f
        }
        val stepV = termRadiusPx + 5.8f * pxPerDp
        val stepH = termRadiusPx + (spec.label.length * 2.5f + 5.5f) * pxPerDp
        labelLocal = when {
          spec.ry <= 0.26f -> {
            if (hasNeighborBelow) Offset(tx, ty - stepV) else Offset(tx, ty + stepV)
          }
          spec.ry >= 0.74f -> {
            if (hasNeighborAbove) Offset(tx, ty + stepV) else Offset(tx, ty - stepV)
          }
          spec.rx <= 0.26f -> Offset(tx + stepH, ty)
          spec.rx >= 0.74f -> Offset(tx - stepH, ty)
          else -> Offset(tx, ty + stepV)
        }
      }
    }

    val worldCenter = localToWorldPx(labelLocal.x, labelLocal.y)
    drawTerminalSilkscreenTag(
      measurer = measurer,
      label = spec.label,
      center = worldCenter,
      tone = spec.tone,
      fontSizeSp = labelFontSp,
      pxPerDp = pxPerDp,
    )
  }
}

fun DrawScope.drawCustomTerminalLabels(
  def: CustomComponentDef,
  compTopLeftPx: Offset,
  compWidthPx: Float,
  compHeightPx: Float,
  rotationDeg: Int,
  termRadiusPx: Float,
  measurer: TextMeasurer,
  pxPerDp: Float,
) {
  val specs = def.terminals
  if (specs.isEmpty()) return

  val unrotatedW = def.widthDp * pxPerDp
  val unrotatedH = def.heightDp * pxPerDp
  val cxU = unrotatedW / 2f
  val cyU = unrotatedH / 2f
  val cxR = compWidthPx / 2f
  val cyR = compHeightPx / 2f
  val normRot = ((rotationDeg % 360) + 360) % 360

  fun localToWorldPx(lx: Float, ly: Float): Offset {
    val px = lx - cxU
    val py = ly - cyU
    val (rx, ry) = when (normRot) {
      90 -> (cxR - py) to (cyR + px)
      180 -> (cxR - px) to (cyR - py)
      270 -> (cxR + py) to (cyR - px)
      else -> lx to ly
    }
    return Offset(compTopLeftPx.x + rx, compTopLeftPx.y + ry)
  }

  val fontSp = when {
    specs.size >= 10 -> 4.9f
    specs.size >= 6 -> 5.4f
    else -> 5.8f
  }

  for (spec in specs) {
    val tx = spec.rx * unrotatedW
    val ty = spec.ry * unrotatedH
    val stepV = termRadiusPx + 5.5f * pxPerDp
    val stepH = termRadiusPx + (spec.label.length * 2.4f + 5.2f) * pxPerDp
    val labelLocal = when {
      spec.ry <= 0.25f -> Offset(tx, ty + stepV)
      spec.ry >= 0.75f -> Offset(tx, ty - stepV)
      spec.rx <= 0.24f -> Offset(tx + stepH, ty)
      spec.rx >= 0.76f -> Offset(tx - stepH, ty)
      else -> Offset(tx, ty + stepV)
    }
    drawTerminalSilkscreenTag(
      measurer = measurer,
      label = spec.label,
      center = localToWorldPx(labelLocal.x, labelLocal.y),
      tone = spec.tone,
      fontSizeSp = fontSp,
      pxPerDp = pxPerDp,
    )
  }
}

fun DrawScope.drawCustomPhotoGraphic(
  def: CustomComponentDef,
  size: Size,
  measurer: TextMeasurer,
  isOn: Boolean,
  isPressed: Boolean,
  isEnergized: Boolean,
  isTripped: Boolean,
  timerProgress: Float,
  drawTerminals: Boolean = false,
  drawTerminalLabels: Boolean = false,
) {
  val w = size.width
  val h = size.height

  val img = CustomComponentImageStore.getCachedBitmap(def.imagePath)
  if (img != null) {
    drawImage(
      image = img,
      dstOffset = IntOffset.Zero,
      dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
    )
    if (isEnergized || isTripped) {
      val borderColor = if (isTripped) Color(0xFFD92424) else Color(0xFF138457)
      drawRoundRect(
        color = borderColor.copy(alpha = 0.72f),
        topLeft = Offset(0f, 0f),
        size = Size(w, h),
        cornerRadius = CornerRadius(8f, 8f),
        style = Stroke(width = 2.6f),
      )
    }
  } else {
    drawRoundRect(
      color = Color(0xFFE9EEF2),
      topLeft = Offset(2f, 2f),
      size = Size(w - 4f, h - 4f),
      cornerRadius = CornerRadius(6f, 6f),
    )
    drawCenteredLabel(measurer, def.shortPrefix, Offset(w / 2f, h / 2f), Color(0xFF334155), fontSizeSp = 12f)
  }

  if (def.role.isInteractiveToggle) {
    val active = isOn || isPressed
    drawRoundRect(
      color = if (active) Color(0xE6138457) else Color(0xE6374151),
      topLeft = Offset(w * 0.66f, 4f),
      size = Size(w * 0.30f, h * 0.12f),
      cornerRadius = CornerRadius(5f, 5f),
    )
    drawCenteredLabel(
      measurer = measurer,
      text = if (active) "ON" else "OFF",
      center = Offset(w * 0.81f, 4f + h * 0.06f),
      color = Color.White,
      fontSizeSp = 6.2f,
    )
  }

  if (isEnergized) {
    val badgeColor = if (def.role == CustomComponentRole.INDICATOR_LAMP) Color(0xFFFFD54F) else Color(0xFF22C55E)
    drawCircle(color = badgeColor.copy(alpha = 0.35f), radius = minOf(w, h) * 0.14f, center = Offset(w * 0.14f, h * 0.12f))
    drawCircle(color = badgeColor, radius = minOf(w, h) * 0.07f, center = Offset(w * 0.14f, h * 0.12f))
  }

  if (isTripped) {
    drawRoundRect(
      color = Color(0xE6D92424),
      topLeft = Offset(w * 0.18f, h * 0.44f),
      size = Size(w * 0.64f, h * 0.14f),
      cornerRadius = CornerRadius(4f, 4f),
    )
    drawCenteredLabel(measurer, "TRIPPED", Offset(w * 0.50f, h * 0.51f), Color.White, fontSizeSp = 7f)
  }

  if (def.role == CustomComponentRole.TIMER && timerProgress > 0f) {
    drawRect(
      color = Color(0xFF138457),
      topLeft = Offset(4f, h - 7f),
      size = Size((w - 8f) * timerProgress.coerceIn(0f, 1f), 4f),
    )
  }

  if (drawTerminals) {
    val tRadius = (minOf(w, h) * 0.068f).coerceIn(4.5f, 7.2f)
    for (spec in def.terminals) {
      drawScrewTerminal(
        center = Offset(spec.rx * w, spec.ry * h),
        radius = tRadius,
        tone = spec.tone,
      )
    }
    if (drawTerminalLabels) {
      drawCustomTerminalLabels(
        def = def,
        compTopLeftPx = Offset.Zero,
        compWidthPx = w,
        compHeightPx = h,
        rotationDeg = 0,
        termRadiusPx = tRadius,
        measurer = measurer,
        pxPerDp = (w / def.widthDp).coerceIn(0.45f, 3.0f),
      )
    }
  }
}

fun DrawScope.drawLabelText(
  measurer: TextMeasurer,
  text: String,
  topLeft: Offset,
  color: Color = Color(0xFF1E2429),
  fontSizeSp: Float = 8.5f,
  bold: Boolean = true,
) {
  val style = TextStyle(
    color = color,
    fontSize = fontSizeSp.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
  )
  drawText(measurer, text, topLeft = topLeft, style = style)
}

fun DrawScope.drawCenteredLabel(
  measurer: TextMeasurer,
  text: String,
  center: Offset,
  color: Color = Color(0xFF1E2429),
  fontSizeSp: Float = 8.5f,
  bold: Boolean = true,
) {
  val style = TextStyle(
    color = color,
    fontSize = fontSizeSp.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
  )
  val layout = measurer.measure(text, style = style)
  drawText(
    textLayoutResult = layout,
    topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f),
  )
}

fun DrawScope.drawComponentGraphic(
  type: ComponentType,
  size: Size,
  measurer: TextMeasurer,
  isOn: Boolean,
  isPressed: Boolean,
  selectorPosition: Int,
  isEnergized: Boolean,
  isTripped: Boolean,
  motorState: Int,
  motorAngleDeg: Float,
  meterReading: MeterReading?,
  timerProgress: Float,
  timerSeconds: Float,
  drawTerminals: Boolean = true,
  drawTerminalLabels: Boolean = false,
  highlightedTerminalId: String? = null,
  energizedTerminals: Set<String> = emptySet(),
  isTimerTriggered: Boolean = false,
) {
  val w = size.width
  val h = size.height

  when (type) {
    // ── SWITCHES & PUSH BUTTONS ──────────────────────────────────────────────
    ComponentType.ONE_WAY_SWITCH,
    ComponentType.TWO_WAY_SWITCH,
    ComponentType.INTERMEDIATE_SWITCH,
    ComponentType.DOUBLE_TWO_WAY_SWITCH,
    ComponentType.SWITCHED_SOCKET,
    ComponentType.SOCKET,
    ComponentType.KEYCARD_SWITCH -> drawWallPlateDevice(
      type, w, h, measurer, isOn, isEnergized,
    )

    ComponentType.SINGLE_POLE_SWITCH,
    ComponentType.THREE_WAY_SWITCH,
    ComponentType.FOUR_WAY_SWITCH,
    ComponentType.GFCI_OUTLET,
    ComponentType.OUTLET -> drawNemaSwitchOrOutlet(type, w, h, measurer, isOn, isEnergized, isTripped)

    ComponentType.E_STOP,
    ComponentType.PUSHBUTTON_MOMENTARY_RED,
    ComponentType.PUSHBUTTON_MOMENTARY_GREEN,
    ComponentType.PUSHBUTTON_LATCHING_RED,
    ComponentType.PUSHBUTTON_LATCHING_GREEN,
    ComponentType.CHINT_ILLUMINATED_PB,
    ComponentType.SELECTOR_SWITCH -> drawPushbuttonOrSelector(
      type, w, h, measurer, isOn, isPressed, isEnergized,
    )

    ComponentType.PUSHBUTTON_STATION_2,
    ComponentType.PUSHBUTTON_STATION_3 -> drawPushbuttonStation(
      type, w, h, measurer, isPressed, selectorPosition,
    )

    ComponentType.LIMIT_SWITCH_LATCHING,
    ComponentType.LIMIT_SWITCH_MOMENTARY -> drawLimitSwitch(type, w, h, measurer, isOn || isPressed)

    ComponentType.FOOT_SWITCH_NO,
    ComponentType.FOOT_SWITCH_NC -> drawFootSwitch(type, w, h, measurer, isOn || isPressed)

    ComponentType.FWD_REV_SWITCH -> drawFwdRevSwitch(w, h, measurer, selectorPosition)

    ComponentType.TIME_SWITCH -> drawTimeSwitch(
      w = w,
      h = h,
      measurer = measurer,
      isOn = isOn,
      isEnergized = isEnergized,
      isTimerTriggered = isTimerTriggered,
      timerProgress = timerProgress,
      timerSeconds = timerSeconds,
    )

    // ── ELECTRICAL DEVICES ──────────────────────────────────────────────────
    ComponentType.PILOT_LIGHT_GREEN,
    ComponentType.PILOT_LIGHT_RED,
    ComponentType.PILOT_LIGHT_YELLOW -> drawPilotLight(type, w, h, measurer, isEnergized)

    ComponentType.LAMP -> drawIncandescentLamp(w, h, isEnergized)
    ComponentType.FLUORESCENT_LAMP -> drawFluorescentLamp(w, h, isEnergized)
    ComponentType.BUZZER -> drawBuzzer(w, h, measurer, isEnergized)

    ComponentType.WATER_PUMP -> drawWaterPump(
      w, h, measurer, motorState, motorAngleDeg,
    )

    ComponentType.RUN_CAPACITOR -> drawRunCapacitor(
      w, h, measurer, isEnergized,
    )

    ComponentType.THREE_PHASE_MOTOR,
    ComponentType.THREE_PHASE_MOTOR_6T,
    ComponentType.TWO_SPEED_MOTOR,
    ComponentType.DC_MOTOR,
    ComponentType.VIBRATION_MOTOR -> drawMotor(
      type, w, h, measurer, motorState, motorAngleDeg,
    )

    // ── PROTECTION DEVICES ──────────────────────────────────────────────────
    ComponentType.FUSE_1P, ComponentType.FUSE_2P, ComponentType.FUSE_3P, ComponentType.FUSE_4P ->
      drawDinFuse(type, w, h, measurer, isOn, isTripped)

    ComponentType.MCB_1P, ComponentType.MCB_2P, ComponentType.MCB_3P, ComponentType.MCB_4P,
    ComponentType.RCD_1PN, ComponentType.RCD_2P, ComponentType.RCD_3P, ComponentType.RCD_4P,
    ComponentType.CHINT_RCBO_1PN ->
      drawDinBreaker(type, w, h, measurer, isOn, isTripped)

    ComponentType.CHINT_SPD_4P ->
      drawChintSpd(w, h, measurer, isEnergized)

    ComponentType.MCB_1P_US, ComponentType.MCB_2P_US ->
      drawUsBreaker(type, w, h, measurer, isOn, isTripped)

    ComponentType.MCCB, ComponentType.MPCB ->
      drawMoldedBreaker(type, w, h, measurer, isOn, isTripped)

    ComponentType.DISCONNECTOR_3P, ComponentType.DISCONNECTOR_4P ->
      drawDisconnector(type, w, h, measurer, isOn)

    ComponentType.OVERLOAD_RELAY, ComponentType.MOTOR_PROT_RELAY ->
      drawOverloadRelay(type, w, h, measurer, isOn || isTripped)

    ComponentType.MAIN_ELECTRICAL_PANEL ->
      drawMainPanel(w, h, measurer, isOn)

    // ── CONTROL, SENSORS, METERING, OTHER ───────────────────────────────────
    else -> drawControlSensorMeterOther(
      type = type,
      w = w,
      h = h,
      measurer = measurer,
      isOn = isOn,
      isEnergized = isEnergized,
      meterReading = meterReading,
      timerProgress = timerProgress,
      timerSeconds = timerSeconds,
      isTimerTriggered = isTimerTriggered,
    )
  }

  if (drawTerminals) {
    val tRadius = (minOf(w, h) * 0.068f).coerceIn(4.5f, 7.2f)
    for (spec in type.terminals) {
      val center = Offset(spec.rx * w, spec.ry * h)
      drawScrewTerminal(
        center = center,
        radius = tRadius,
        tone = spec.tone,
        isHighlighted = highlightedTerminalId == spec.id,
        isEnergized = spec.id in energizedTerminals,
      )
    }
    if (drawTerminalLabels) {
      drawComponentTerminalLabels(
        type = type,
        compTopLeftPx = Offset.Zero,
        compWidthPx = w,
        compHeightPx = h,
        rotationDeg = 0,
        termRadiusPx = tRadius,
        measurer = measurer,
        pxPerDp = (w / type.widthDp).coerceIn(0.45f, 3.0f),
      )
    }
  }
}

private fun DrawScope.drawWallPlateDevice(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isEnergized: Boolean,
) {
  val plateColor = Color(0xFFF3EFE8)
  val borderColor = Color(0xFFBDB5A6)
  drawRoundRect(
    color = Color(0x33000000),
    topLeft = Offset(w * 0.08f, h * 0.08f),
    size = Size(w * 0.88f, h * 0.88f),
    cornerRadius = CornerRadius(8f, 8f),
  )
  drawRoundRect(
    color = plateColor,
    topLeft = Offset(w * 0.06f, h * 0.06f),
    size = Size(w * 0.88f, h * 0.88f),
    cornerRadius = CornerRadius(8f, 8f),
  )
  drawRoundRect(
    color = borderColor,
    topLeft = Offset(w * 0.06f, h * 0.06f),
    size = Size(w * 0.88f, h * 0.88f),
    cornerRadius = CornerRadius(8f, 8f),
    style = Stroke(width = 1.8f),
  )

  when (type) {
    ComponentType.ONE_WAY_SWITCH -> {
      // Realistic tilted wide rocker paddle with ON fluorescent LED indicator strip
      drawRoundRect(Color(0xFFD8D2C7), Offset(w * 0.22f, h * 0.22f), Size(w * 0.56f, h * 0.56f), CornerRadius(5f, 5f))
      drawRoundRect(
        color = if (isOn) Color(0xFFFFFFFF) else Color(0xFFE7E2D8),
        topLeft = Offset(w * 0.24f, if (isOn) h * 0.26f else h * 0.22f),
        size = Size(w * 0.52f, h * 0.50f),
        cornerRadius = CornerRadius(4f, 4f),
      )
      drawRoundRect(
        color = if (isOn) Color(0xFF16A34A) else Color(0xFF9CA3AF),
        topLeft = Offset(w * 0.36f, h * 0.62f),
        size = Size(w * 0.28f, h * 0.06f),
        cornerRadius = CornerRadius(2f, 2f),
      )
      drawCenteredLabel(measurer, if (isOn) "ON" else "OFF", Offset(w * 0.50f, h * 0.44f), Color(0xFF374151), 7.5f)
    }
    ComponentType.TWO_WAY_SWITCH -> {
      val pL = Offset(w * 0.50f, h * 0.14f)
      val pTarget = if (isOn) Offset(w * 0.72f, h * 0.86f) else Offset(w * 0.28f, h * 0.86f)
      drawLine(Color(0xFF2E7D32), pL, pTarget, strokeWidth = 3.2f, cap = StrokeCap.Round)
    }
    ComponentType.INTERMEDIATE_SWITCH -> {
      val t = type.terminals
      if (t.size >= 4) {
        val c1 = if (isOn) Offset(t[3].rx * w, t[3].ry * h) else Offset(t[2].rx * w, t[2].ry * h)
        val c2 = if (isOn) Offset(t[2].rx * w, t[2].ry * h) else Offset(t[3].rx * w, t[3].ry * h)
        drawLine(Color(0xFF2E7D32), Offset(t[0].rx * w, t[0].ry * h), c1, strokeWidth = 2.8f)
        drawLine(Color(0xFF2E7D32), Offset(t[1].rx * w, t[1].ry * h), c2, strokeWidth = 2.8f)
      }
    }
    ComponentType.DOUBLE_TWO_WAY_SWITCH -> {
      val t = type.terminals
      if (t.size >= 6) {
        val targetA = if (isOn) Offset(t[3].rx * w, t[3].ry * h) else Offset(t[2].rx * w, t[2].ry * h)
        val targetB = if (isOn) Offset(t[5].rx * w, t[5].ry * h) else Offset(t[4].rx * w, t[4].ry * h)
        drawLine(Color(0xFF2E7D32), Offset(t[0].rx * w, t[0].ry * h), targetA, strokeWidth = 2.8f)
        drawLine(Color(0xFF2E7D32), Offset(t[1].rx * w, t[1].ry * h), targetB, strokeWidth = 2.8f)
      }
    }
    ComponentType.SWITCHED_SOCKET, ComponentType.SOCKET -> {
      drawCircle(Color(0xFFD5A284), radius = w * 0.24f, center = Offset(w * 0.50f, h * 0.58f))
      drawRect(Color(0xFF263238), Offset(w * 0.34f, h * 0.54f), Size(w * 0.08f, h * 0.14f))
      drawRect(Color(0xFF263238), Offset(w * 0.58f, h * 0.54f), Size(w * 0.08f, h * 0.14f))
      drawRect(Color(0xFF263238), Offset(w * 0.46f, h * 0.42f), Size(w * 0.08f, h * 0.10f))
      if (type == ComponentType.SWITCHED_SOCKET) {
        drawRoundRect(
          color = if (isOn) Color(0xFF2E7D32) else Color(0xFF6B7280),
          topLeft = Offset(w * 0.33f, h * 0.23f),
          size = Size(w * 0.34f, h * 0.12f),
          cornerRadius = CornerRadius(3f, 3f),
        )
        drawCenteredLabel(
          measurer,
          if (isOn) "ON" else "OFF",
          Offset(w * 0.50f, h * 0.29f),
          Color.White,
          5.6f,
        )
      }
      if (isEnergized) {
        drawCircle(Color(0xFF00E676), radius = 4f, center = Offset(w * 0.78f, h * 0.34f))
      }
    }
    ComponentType.KEYCARD_SWITCH -> {
      drawRoundRect(
        color = Color(0xFFF3D5C0),
        topLeft = Offset(w * 0.18f, h * 0.16f),
        size = Size(w * 0.64f, h * 0.44f),
        cornerRadius = CornerRadius(4f, 4f),
      )
      drawCenteredLabel(
        measurer,
        if (isOn) "CARD IN" else "INSERT",
        Offset(w * 0.50f, h * 0.38f),
        if (isOn) Color(0xFF1B5E20) else Color(0xFF5D4037),
        7.5f,
      )
    }
    else -> Unit
  }
}

private fun DrawScope.drawNemaSwitchOrOutlet(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isEnergized: Boolean,
  isTripped: Boolean,
) {
  // Metal mounting yoke
  drawRect(Color(0xFFB0BEC5), Offset(w * 0.32f, h * 0.03f), Size(w * 0.36f, h * 0.94f))
  drawRoundRect(
    color = Color(0xFFF5EFE6),
    topLeft = Offset(w * 0.24f, h * 0.12f),
    size = Size(w * 0.52f, h * 0.76f),
    cornerRadius = CornerRadius(6f, 6f),
  )
  if (type == ComponentType.GFCI_OUTLET || type == ComponentType.OUTLET) {
    // Dual outlet faces
    for (cy in listOf(h * 0.34f, h * 0.66f)) {
      drawRoundRect(Color(0xFFE7BA9E), Offset(w * 0.32f, cy - h * 0.11f), Size(w * 0.36f, h * 0.22f), CornerRadius(6f, 6f))
      drawRect(Color(0xFF212121), Offset(w * 0.39f, cy - 5f), Size(4f, 10f))
      drawRect(Color(0xFF212121), Offset(w * 0.57f, cy - 5f), Size(4f, 10f))
    }
    if (type == ComponentType.GFCI_OUTLET) {
      val pillColor = when {
        isTripped -> Color(0xFFD92424)
        isOn -> Color(0xFF16A34A)
        else -> Color(0xFF6B7280)
      }
      drawRoundRect(pillColor, Offset(w * 0.35f, h * 0.455f), Size(w * 0.30f, h * 0.09f), CornerRadius(3f, 3f))
      drawCenteredLabel(
        measurer,
        if (isTripped) "TRIP" else if (isOn) "RESET" else "OFF",
        Offset(w * 0.50f, h * 0.50f),
        Color.White,
        4.6f,
      )
    }
    val ledColor = when {
      isTripped -> Color(0xFFFF1744)
      isEnergized -> Color(0xFF00E676)
      isOn && type == ComponentType.GFCI_OUTLET -> Color(0xFF81C784)
      else -> Color(0xFF9E9E9E)
    }
    drawCircle(ledColor, 3.6f, Offset(w * 0.50f, h * 0.20f))
  } else {
    drawRoundRect(
      color = if (isOn) Color(0xFF2E7D32) else Color(0xFF795548),
      topLeft = Offset(w * 0.42f, h * 0.36f),
      size = Size(w * 0.16f, h * 0.26f),
      cornerRadius = CornerRadius(3f, 3f),
    )
    drawCenteredLabel(measurer, if (isOn) "ON" else "OFF", Offset(w * 0.50f, h * 0.24f), Color(0xFF37474F), 6.5f)
  }
}

private fun DrawScope.drawPushbuttonOrSelector(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isPressed: Boolean,
  isEnergized: Boolean,
) {
  val active = isOn || isPressed
  val isIlluminated = type == ComponentType.CHINT_ILLUMINATED_PB
  val capColor = when (type) {
    ComponentType.E_STOP,
    ComponentType.PUSHBUTTON_MOMENTARY_RED,
    ComponentType.PUSHBUTTON_LATCHING_RED -> Color(0xFFD92424)
    ComponentType.PUSHBUTTON_MOMENTARY_GREEN,
    ComponentType.PUSHBUTTON_LATCHING_GREEN -> Color(0xFF28A745)
    ComponentType.CHINT_ILLUMINATED_PB -> if (isEnergized) Color(0xFF00E676) else Color(0xFF1E7E34)
    else -> Color(0xFF22262A)
  }

  // Contact block body (dark industrial CHINT NP2 housing)
  drawRoundRect(
    color = Color(0xFF14181C),
    topLeft = Offset(w * 0.12f, h * 0.40f),
    size = Size(w * 0.76f, h * 0.56f),
    cornerRadius = CornerRadius(7f, 7f),
  )

  // Plunger shaft + brushed-chrome panel collar bezel
  val plungerDrop = if (active) h * 0.075f else 0f
  drawRect(Color(0xFF9EA7B0), Offset(w * 0.39f, h * 0.24f + plungerDrop), Size(w * 0.22f, h * 0.18f))
  drawRoundRect(Color(0xFF94A3B8), Offset(w * 0.18f, h * 0.33f), Size(w * 0.64f, h * 0.085f), CornerRadius(3f, 3f))
  drawRoundRect(Color(0xFF475569), Offset(w * 0.18f, h * 0.33f), Size(w * 0.64f, h * 0.085f), CornerRadius(3f, 3f), style = Stroke(1.1f))

  if (isIlluminated && isEnergized) {
    drawCircle(Color(0xFF00E676).copy(alpha = 0.45f), radius = w * 0.38f, center = Offset(w * 0.50f, h * 0.18f + plungerDrop))
  }

  // Button cap or rotary knob with realistic 3D bevel highlight
  if (type == ComponentType.E_STOP) {
    drawOval(Color(0xFF7F1D1D), Offset(w * 0.15f, h * 0.10f + plungerDrop), Size(w * 0.70f, h * 0.23f))
    drawOval(capColor, Offset(w * 0.16f, h * 0.07f + plungerDrop), Size(w * 0.68f, h * 0.21f))
    drawOval(Color.White.copy(alpha = 0.22f), Offset(w * 0.24f, h * 0.09f + plungerDrop), Size(w * 0.36f, h * 0.07f))
    drawCenteredLabel(measurer, "E-STOP", Offset(w * 0.50f, h * 0.175f + plungerDrop), Color.White, 6.2f)
  } else if (type == ComponentType.SELECTOR_SWITCH) {
    drawCircle(Color(0xFF94A3B8), radius = w * 0.21f, center = Offset(w * 0.50f, h * 0.21f))
    drawCircle(Color(0xFF1F2429), radius = w * 0.18f, center = Offset(w * 0.50f, h * 0.21f))
    rotate(if (active) 38f else -38f, pivot = Offset(w * 0.50f, h * 0.21f)) {
      drawRoundRect(Color(0xFF334155), Offset(w * 0.44f, h * 0.07f), Size(w * 0.12f, h * 0.28f), CornerRadius(3f, 3f))
      drawLine(Color.White, Offset(w * 0.50f, h * 0.09f), Offset(w * 0.50f, h * 0.20f), strokeWidth = 2.4f, cap = StrokeCap.Round)
    }
  } else {
    drawRoundRect(
      color = capColor.copy(alpha = 0.7f),
      topLeft = Offset(w * 0.22f, h * 0.115f + plungerDrop),
      size = Size(w * 0.56f, h * 0.155f),
      cornerRadius = CornerRadius(6f, 6f),
    )
    drawRoundRect(
      color = capColor,
      topLeft = Offset(w * 0.22f, h * 0.085f + plungerDrop),
      size = Size(w * 0.56f, h * 0.15f),
      cornerRadius = CornerRadius(6f, 6f),
    )
    drawRoundRect(
      color = Color.White.copy(alpha = 0.24f),
      topLeft = Offset(w * 0.27f, h * 0.10f + plungerDrop),
      size = Size(w * 0.46f, h * 0.04f),
      cornerRadius = CornerRadius(3f, 3f),
    )
    if (isIlluminated) {
      drawCenteredLabel(measurer, "LED", Offset(w * 0.50f, h * 0.16f + plungerDrop), Color.White, 5.8f)
    }
  }

  // Internal contact lines
  val ncColor = if (!active) Color(0xFF2EE56B) else Color(0xFF6B7280)
  val noColor = if (active) Color(0xFF2EE56B) else Color(0xFF6B7280)
  drawLine(ncColor, Offset(w * 0.20f, h * (if (isIlluminated) 0.52f else 0.56f)), Offset(w * 0.80f, h * (if (isIlluminated) 0.52f else 0.56f)), strokeWidth = 2.5f)
  drawLine(noColor, Offset(w * 0.20f, h * (if (isIlluminated) 0.72f else 0.84f)), Offset(w * 0.80f, h * (if (isIlluminated) 0.72f else 0.84f)), strokeWidth = 2.5f)

  drawCenteredLabel(
    measurer,
    "CHINT NP2",
    Offset(w * 0.50f, h * (if (isIlluminated) 0.62f else 0.69f)),
    Color(0xFF93C5FD),
    6.2f,
    bold = true,
  )
}

private fun DrawScope.drawPushbuttonStation(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isPressed: Boolean,
  selectorPosition: Int,
) {
  drawRoundRect(Color(0xFF1F2429), Offset(w * 0.10f, h * 0.06f), Size(w * 0.80f, h * 0.88f), CornerRadius(8f, 8f))
  drawRoundRect(Color(0xFF37474F), Offset(w * 0.10f, h * 0.06f), Size(w * 0.80f, h * 0.88f), CornerRadius(8f, 8f), style = Stroke(2f))
  val btns = if (type == ComponentType.PUSHBUTTON_STATION_3) {
    listOf(
      Triple(Color(0xFFD92424), 0.25f, "STOP"),
      Triple(Color(0xFF28A745), 0.53f, "FWD"),
      Triple(Color(0xFF1E88E5), 0.81f, "REV"),
    )
  } else {
    listOf(
      Triple(Color(0xFFD92424), 0.33f, "STOP"),
      Triple(Color(0xFF28A745), 0.71f, "START"),
    )
  }
  btns.forEachIndexed { idx, (c, ry, text) ->
    val activeZone = selectorPosition == (idx + 1)
    val active = isPressed && (activeZone || (selectorPosition == 0 && idx == 0))
    drawCircle(
      color = if (active) c.copy(alpha = 0.38f) else Color.Transparent,
      radius = w * 0.20f,
      center = Offset(w * 0.65f, h * ry),
    )
    drawCircle(c, radius = w * 0.155f, center = Offset(w * 0.65f, h * ry))
    drawCenteredLabel(
      measurer,
      text,
      Offset(w * 0.65f, h * ry),
      if (active) Color.White else Color(0xFFE5E7EB),
      4.5f,
    )
  }
  drawLabelText(measurer, "PBS", Offset(w * 0.44f, h * 0.09f), Color(0xFFB0BEC5), 5.6f)
}

private fun DrawScope.drawLimitSwitch(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  active: Boolean,
) {
  // Lever + roller
  val leverAngle = if (active) 28f else -12f
  rotate(leverAngle, pivot = Offset(w * 0.50f, h * 0.24f)) {
    drawLine(Color(0xFFB0BEC5), Offset(w * 0.50f, h * 0.24f), Offset(w * 0.62f, h * 0.08f), strokeWidth = 4f)
    drawCircle(Color(0xFFCFD8DC), radius = w * 0.08f, center = Offset(w * 0.64f, h * 0.07f))
  }
  drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.14f, h * 0.24f), Size(w * 0.72f, h * 0.68f), CornerRadius(8f, 8f))
  drawRoundRect(
    color = Color(0xFF1976D2),
    topLeft = Offset(w * 0.24f, h * 0.48f),
    size = Size(w * 0.52f, h * 0.26f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  drawCenteredLabel(
    measurer,
    if (type == ComponentType.LIMIT_SWITCH_LATCHING) "Latch" else "Mom.",
    Offset(w * 0.50f, h * 0.61f),
    Color.White,
    6.8f,
  )
}

private fun DrawScope.drawFootSwitch(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  active: Boolean,
) {
  drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.22f, h * 0.48f), Size(w * 0.72f, h * 0.42f), CornerRadius(6f, 6f))
  val pedalAngle = if (active) 4f else -14f
  rotate(pedalAngle, pivot = Offset(w * 0.86f, h * 0.56f)) {
    drawRoundRect(Color(0xFFCFD8DC), Offset(w * 0.26f, h * 0.24f), Size(w * 0.64f, h * 0.28f), CornerRadius(6f, 6f))
  }
  drawCenteredLabel(
    measurer,
    if (type == ComponentType.FOOT_SWITCH_NO) "Foot(NO)" else "Foot(NC)",
    Offset(w * 0.58f, h * 0.70f),
    Color(0xFF263238),
    6.5f,
  )
}

private fun DrawScope.drawFwdRevSwitch(
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  selectorPosition: Int,
) {
  drawRoundRect(Color(0xFF1D242B), Offset(w * 0.08f, h * 0.08f), Size(w * 0.74f, h * 0.84f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFF1E88E5), Offset(w * 0.08f, h * 0.08f), Size(w * 0.74f, h * 0.84f), CornerRadius(6f, 6f), style = Stroke(3f))
  val posText = when (selectorPosition) {
    1 -> "FWD"
    2 -> "REV"
    else -> "OFF"
  }
  // Right lever handle
  val handleY = when (selectorPosition) {
    1 -> h * 0.26f
    2 -> h * 0.74f
    else -> h * 0.50f
  }
  drawLine(Color(0xFF90A4AE), Offset(w * 0.82f, h * 0.50f), Offset(w * 0.94f, handleY), strokeWidth = 5f, cap = StrokeCap.Round)
  drawCircle(Color(0xFF212121), radius = 6f, center = Offset(w * 0.94f, handleY))
  drawCenteredLabel(measurer, posText, Offset(w * 0.45f, h * 0.50f), Color(0xFFFFCA28), 9f)
}

private fun DrawScope.drawTimeSwitch(
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isEnergized: Boolean,
  isTimerTriggered: Boolean,
  timerProgress: Float,
  timerSeconds: Float,
) {
  drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.88f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFF90A4AE), Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.88f), CornerRadius(6f, 6f), style = Stroke(2f))
  drawRoundRect(Color(0xFF9EBF9E), Offset(w * 0.14f, h * 0.15f), Size(w * 0.72f, h * 0.30f), CornerRadius(4f, 4f))
  val stateTxt = when {
    isEnergized || isTimerTriggered -> if (isTimerTriggered) "ON ${(timerProgress * timerSeconds).let { String.format("%.1fs", it) }}" else "WAIT ${(timerProgress * timerSeconds).let { String.format("%.1fs", it) }}"
    isOn -> "AUTO ${timerSeconds.toInt()}s"
    else -> "PROG ${timerSeconds.toInt()}s"
  }
  drawCenteredLabel(measurer, stateTxt, Offset(w * 0.50f, h * 0.295f), Color(0xFF1B2B1B), 6.4f)
  drawCircle(
    color = if (isTimerTriggered) Color(0xFF00E676) else Color(0xFF64748B),
    radius = 4f,
    center = Offset(w * 0.26f, h * 0.58f),
  )
  drawCenteredLabel(
    measurer,
    if (isTimerTriggered) "OUT ●" else "TIMER",
    Offset(w * 0.56f, h * 0.58f),
    if (isTimerTriggered) Color(0xFF15803D) else Color(0xFF37474F),
    6.4f,
  )
}

private fun DrawScope.drawPilotLight(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isEnergized: Boolean,
) {
  val baseColor = when (type) {
    ComponentType.PILOT_LIGHT_GREEN -> Color(0xFF1E7E34)
    ComponentType.PILOT_LIGHT_RED -> Color(0xFFB71C1C)
    else -> Color(0xFFB78103)
  }
  val glowColor = when (type) {
    ComponentType.PILOT_LIGHT_GREEN -> Color(0xFF00E676)
    ComponentType.PILOT_LIGHT_RED -> Color(0xFFFF1744)
    else -> Color(0xFFFFD600)
  }

  // Body
  drawRoundRect(Color(0xFF212529), Offset(w * 0.22f, h * 0.44f), Size(w * 0.56f, h * 0.46f), CornerRadius(6f, 6f))
  if (isEnergized) {
    drawCircle(glowColor.copy(alpha = 0.40f), radius = w * 0.46f, center = Offset(w * 0.50f, h * 0.28f))
  }
  drawOval(
    color = if (isEnergized) glowColor else baseColor,
    topLeft = Offset(w * 0.20f, h * 0.08f),
    size = Size(w * 0.60f, h * 0.38f),
  )
  if (isEnergized) {
    drawOval(Color.White.copy(alpha = 0.5f), Offset(w * 0.34f, h * 0.14f), Size(w * 0.22f, h * 0.12f))
  }
  drawCenteredLabel(measurer, if (isEnergized) "ON" else "", Offset(w * 0.50f, h * 0.62f), Color.White, 7f)
}

private fun DrawScope.drawIncandescentLamp(w: Float, h: Float, isEnergized: Boolean) {
  if (isEnergized) {
    drawCircle(Color(0xFFFFEE58).copy(alpha = 0.45f), radius = w * 0.48f, center = Offset(w * 0.50f, h * 0.38f))
  }
  drawCircle(
    color = if (isEnergized) Color(0xFFFFF176) else Color(0xFFF5F7FA),
    radius = w * 0.34f,
    center = Offset(w * 0.50f, h * 0.36f),
  )
  drawCircle(
    color = Color(0xFF90A4AE),
    radius = w * 0.34f,
    center = Offset(w * 0.50f, h * 0.36f),
    style = Stroke(2f),
  )
  // Filament
  val fil = if (isEnergized) Color(0xFFFF6F00) else Color(0xFF78909C)
  drawLine(fil, Offset(w * 0.42f, h * 0.62f), Offset(w * 0.44f, h * 0.34f), 2f)
  drawLine(fil, Offset(w * 0.58f, h * 0.62f), Offset(w * 0.56f, h * 0.34f), 2f)
  drawLine(fil, Offset(w * 0.44f, h * 0.34f), Offset(w * 0.56f, h * 0.34f), 2f)
  // Screw base
  drawRoundRect(Color(0xFFC79B42), Offset(w * 0.34f, h * 0.66f), Size(w * 0.32f, h * 0.24f), CornerRadius(4f, 4f))
}

private fun DrawScope.drawFluorescentLamp(w: Float, h: Float, isEnergized: Boolean) {
  if (isEnergized) {
    drawRoundRect(Color(0xFFE0F7FA).copy(alpha = 0.65f), Offset(w * 0.08f, h * 0.22f), Size(w * 0.84f, h * 0.56f), CornerRadius(14f, 14f))
  }
  drawRoundRect(
    color = if (isEnergized) Color(0xFFFFFFFF) else Color(0xFFE5EAEE),
    topLeft = Offset(w * 0.12f, h * 0.34f),
    size = Size(w * 0.76f, h * 0.32f),
    cornerRadius = CornerRadius(6f, 6f),
  )
  drawRoundRect(Color(0xFF90A4AE), Offset(w * 0.12f, h * 0.34f), Size(w * 0.76f, h * 0.32f), CornerRadius(6f, 6f), style = Stroke(2f))
}

private fun DrawScope.drawBuzzer(w: Float, h: Float, measurer: TextMeasurer, isEnergized: Boolean) {
  drawRoundRect(Color(0xFF212529), Offset(w * 0.20f, h * 0.44f), Size(w * 0.60f, h * 0.46f), CornerRadius(6f, 6f))
  drawOval(if (isEnergized) Color(0xFFFF3D00) else Color(0xFF8E1B1B), Offset(w * 0.18f, h * 0.10f), Size(w * 0.64f, h * 0.38f))
  if (isEnergized) {
    drawArc(Color(0xFFFF9100), -140f, 100f, false, Offset(w * 0.06f, 0f), Size(w * 0.88f, h * 0.30f), style = Stroke(3f))
    drawCenteredLabel(measurer, "BEEP!", Offset(w * 0.50f, h * 0.62f), Color(0xFFFFD54F), 7.5f)
  } else {
    drawCenteredLabel(measurer, "BUZZ", Offset(w * 0.50f, h * 0.62f), Color(0xFFB0BEC5), 6.5f)
  }
}

private fun DrawScope.drawMotor(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  motorState: Int,
  motorAngleDeg: Float,
) {
  // Terminal box on top
  drawRoundRect(Color(0xFFCFD8DC), Offset(w * 0.38f, h * 0.08f), Size(w * 0.54f, h * 0.24f), CornerRadius(4f, 4f))
  // Motor stator housing
  drawRoundRect(Color(0xFF607D8B), Offset(w * 0.28f, h * 0.28f), Size(w * 0.66f, h * 0.54f), CornerRadius(10f, 10f))
  // Cooling fins
  for (i in 0..4) {
    val fy = h * (0.35f + i * 0.09f)
    drawLine(Color(0xFF455A64), Offset(w * 0.36f, fy), Offset(w * 0.90f, fy), 2.5f)
  }
  // Mounting feet
  drawRect(Color(0xFF37474F), Offset(w * 0.32f, h * 0.82f), Size(w * 0.58f, h * 0.08f))

  // Yellow rotating cooling fan on left shaft!
  val fanCenter = Offset(w * 0.22f, h * 0.55f)
  val fanR = w * 0.16f
  drawCircle(Color(0xFF263238), radius = fanR * 1.12f, center = fanCenter)
  val angle = if (motorState != 0) motorAngleDeg else 0f
  rotate(angle, pivot = fanCenter) {
    for (b in 0 until 4) {
      val rad = Math.toRadians((b * 90).toDouble())
      val ex = fanCenter.x + (fanR * 0.9f * cos(rad)).toFloat()
      val ey = fanCenter.y + (fanR * 0.9f * sin(rad)).toFloat()
      drawLine(Color(0xFFFFCA28), fanCenter, Offset(ex, ey), strokeWidth = 5f, cap = StrokeCap.Round)
    }
  }
  drawCircle(Color(0xFFCFD8DC), radius = fanR * 0.28f, center = fanCenter)

  val label = when {
    motorState == 1 -> "FWD ↻"
    motorState == -1 -> "REV ↺"
    motorState == 2 -> "HI ↻"
    motorState == -2 -> "HI ↺"
    type == ComponentType.DC_MOTOR -> "DC Motor"
    type == ComponentType.TWO_SPEED_MOTOR -> "2-Speed"
    else -> "3-Ph Motor"
  }
  drawCenteredLabel(
    measurer,
    label,
    Offset(w * 0.62f, h * 0.55f),
    if (motorState != 0) Color(0xFF69F0AE) else Color.White,
    7.5f,
  )
}

private fun DrawScope.drawWaterPump(
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  motorState: Int,
  motorAngleDeg: Float,
) {
  val running = motorState != 0
  // Cast-iron suction & top discharge brass ports on left pump volute head
  drawRoundRect(Color(0xFFC29B38), Offset(w * 0.16f, h * 0.06f), Size(w * 0.14f, h * 0.16f), CornerRadius(3f, 3f))
  drawRoundRect(Color(0xFF785B12), Offset(w * 0.16f, h * 0.06f), Size(w * 0.14f, h * 0.16f), CornerRadius(3f, 3f), style = Stroke(1.2f))
  drawRoundRect(Color(0xFFC29B38), Offset(w * 0.02f, h * 0.48f), Size(w * 0.12f, h * 0.18f), CornerRadius(3f, 3f))

  // Animated water jet flow at discharge port when running!
  if (running) {
    val phase = ((motorAngleDeg / 360f) % 1f)
    for (drop in 0..2) {
      val t = ((phase + drop * 0.33f) % 1f)
      drawCircle(
        color = Color(0xFF38BDF8).copy(alpha = 1f - t * 0.7f),
        radius = (3.4f - t * 1.2f).coerceAtLeast(1.5f),
        center = Offset(w * 0.23f, h * (0.05f - t * 0.10f)),
      )
    }
  }

  // Pump volute casing (dark slate cast iron) + teal Pedrollo electric motor barrel
  drawRoundRect(Color(0xFF334155), Offset(w * 0.09f, h * 0.22f), Size(w * 0.28f, h * 0.60f), CornerRadius(10f, 10f))
  drawRoundRect(Color(0xFF0E7490), Offset(w * 0.34f, h * 0.26f), Size(w * 0.54f, h * 0.52f), CornerRadius(8f, 8f))
  // Cooling fins on teal motor barrel
  for (i in 0..4) {
    val fy = h * (0.33f + i * 0.09f)
    drawLine(Color(0xFF155E75), Offset(w * 0.40f, fy), Offset(w * 0.84f, fy), 2.2f)
  }
  // Black terminal capacitor/connection box on top right (C, R, S)
  drawRoundRect(Color(0xFF1E293B), Offset(w * 0.38f, h * 0.05f), Size(w * 0.56f, h * 0.23f), CornerRadius(4f, 4f))
  drawRoundRect(Color(0xFF475569), Offset(w * 0.38f, h * 0.05f), Size(w * 0.56f, h * 0.23f), CornerRadius(4f, 4f), style = Stroke(1.2f))

  // Cast base feet
  drawRoundRect(Color(0xFF1E293B), Offset(w * 0.16f, h * 0.82f), Size(w * 0.66f, h * 0.10f), CornerRadius(3f, 3f))

  // Spinning impeller/fan wheel at rear (or volute center)
  val impCenter = Offset(w * 0.23f, h * 0.52f)
  val impR = minOf(w, h) * 0.13f
  drawCircle(Color(0xFF1E293B), radius = impR * 1.15f, center = impCenter)
  rotate(if (running) motorAngleDeg else 0f, pivot = impCenter) {
    for (b in 0 until 4) {
      val rad = Math.toRadians((b * 90).toDouble())
      drawLine(
        color = if (running) Color(0xFF38BDF8) else Color(0xFF94A3B8),
        start = impCenter,
        end = Offset(impCenter.x + (impR * 0.88f * cos(rad)).toFloat(), impCenter.y + (impR * 0.88f * sin(rad)).toFloat()),
        strokeWidth = 3.8f,
        cap = StrokeCap.Round,
      )
    }
  }
  drawCircle(Color(0xFFE2E8F0), radius = impR * 0.28f, center = impCenter)

  drawCenteredLabel(
    measurer,
    if (running) "PUMPING" else "220V PUMP",
    Offset(w * 0.61f, h * 0.52f),
    if (running) Color(0xFF69F0AE) else Color.White,
    6.4f,
  )
}

private fun DrawScope.drawRunCapacitor(
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isEnergized: Boolean,
) {
  // Bottom steel M8 mounting stud + hex nut
  drawRect(Color(0xFF94A3B8), Offset(w * 0.45f, h * 0.86f), Size(w * 0.10f, h * 0.11f))
  drawRoundRect(Color(0xFF64748B), Offset(w * 0.36f, h * 0.85f), Size(w * 0.28f, h * 0.06f), CornerRadius(2f, 2f))

  // Top molded epoxy cap with dual terminal wells
  drawRoundRect(Color(0xFFD6DCE2), Offset(w * 0.20f, h * 0.04f), Size(w * 0.60f, h * 0.16f), CornerRadius(5f, 5f))

  // White polypropylene cylindrical body with 3D side shading
  drawRoundRect(Color(0xFFF8FAFC), Offset(w * 0.16f, h * 0.14f), Size(w * 0.68f, h * 0.72f), CornerRadius(8f, 8f))
  drawRoundRect(Color(0xFFE2E8F0), Offset(w * 0.64f, h * 0.15f), Size(w * 0.18f, h * 0.70f), CornerRadius(6f, 6f))
  drawRoundRect(
    color = if (isEnergized) Color(0xFF16A34A) else Color(0xFF94A3B8),
    topLeft = Offset(w * 0.16f, h * 0.14f),
    size = Size(w * 0.68f, h * 0.72f),
    cornerRadius = CornerRadius(8f, 8f),
    style = Stroke(if (isEnergized) 2.0f else 1.4f),
  )

  // Signature blue spec label band
  drawRoundRect(Color(0xFF1D4ED8), Offset(w * 0.18f, h * 0.32f), Size(w * 0.64f, h * 0.34f), CornerRadius(3f, 3f))
  drawCenteredLabel(measurer, "CBB60", Offset(w * 0.50f, h * 0.40f), Color.White, 6.4f)
  drawCenteredLabel(measurer, "25µF", Offset(w * 0.50f, h * 0.51f), Color(0xFFFEF08A), 6.4f)
  drawCenteredLabel(measurer, "450V~", Offset(w * 0.50f, h * 0.61f), Color(0xFFDBEAFE), 5.0f)

  if (isEnergized) {
    drawCircle(Color(0xFF22C55E), radius = 4f, center = Offset(w * 0.50f, h * 0.75f))
  }
}

private fun DrawScope.drawDinFuse(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isTripped: Boolean,
) {
  val poles = when (type) {
    ComponentType.FUSE_1P -> 1
    ComponentType.FUSE_2P -> 2
    ComponentType.FUSE_3P -> 3
    else -> 4
  }
  drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.04f, h * 0.06f), Size(w * 0.92f, h * 0.88f), CornerRadius(5f, 5f))
  drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.04f, h * 0.06f), Size(w * 0.92f, h * 0.88f), CornerRadius(5f, 5f), style = Stroke(1.5f))
  val pw = (w * 0.84f) / poles
  for (i in 0 until poles) {
    val px = w * 0.08f + i * pw
    drawRect(Color(0xFFCFD8DC), Offset(px + 2f, h * 0.28f), Size(pw - 4f, h * 0.44f), style = Stroke(1.2f))
    drawCircle(
      color = if (isOn && !isTripped) Color(0xFFD32F2F) else Color(0xFF90A4AE),
      radius = 3f,
      center = Offset(px + pw / 2f, h * 0.36f),
    )
  }
  drawCenteredLabel(measurer, if (isTripped) "BLOWN" else "CHINT RT28", Offset(w * 0.50f, h * 0.56f), ChintBlue, 6f)
}

private fun DrawScope.drawDinBreaker(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isTripped: Boolean,
) {
  val isBlackNxb = type == ComponentType.MCB_1P ||
    type == ComponentType.MCB_2P ||
    type == ComponentType.MCB_3P ||
    type == ComponentType.MCB_4P
  val poles = when (type) {
    ComponentType.MCB_1P -> 1
    ComponentType.MCB_3P, ComponentType.RCD_3P -> 3
    ComponentType.MCB_4P, ComponentType.RCD_4P -> 4
    else -> 2
  }

  if (isBlackNxb) {
    // Sleek matte-black CHNT NXB-63 DIN breaker (matches real black NXB-63 1P..4P)
    drawRoundRect(Color(0xFF23272C), Offset(w * 0.03f, h * 0.02f), Size(w * 0.94f, h * 0.96f), CornerRadius(5f, 5f))
    drawRoundRect(Color(0xFF14171A), Offset(w * 0.03f, h * 0.02f), Size(w * 0.94f, h * 0.96f), CornerRadius(5f, 5f), style = Stroke(1.6f))
    // Top & bottom darker terminal wells
    drawRoundRect(Color(0xFF1A1E22), Offset(w * 0.05f, h * 0.03f), Size(w * 0.90f, h * 0.18f), CornerRadius(3f, 3f))
    drawRoundRect(Color(0xFF1A1E22), Offset(w * 0.05f, h * 0.79f), Size(w * 0.90f, h * 0.18f), CornerRadius(3f, 3f))
    // Raised center front escutcheon
    drawRoundRect(Color(0xFF2B3036), Offset(w * 0.03f, h * 0.22f), Size(w * 0.94f, h * 0.56f), CornerRadius(3f, 3f))

    val poleW = (w * 0.90f) / poles
    if (poles > 1) {
      for (i in 1 until poles) {
        val bx = w * 0.05f + i * poleW
        drawLine(Color(0xFF14171A), Offset(bx, h * 0.03f), Offset(bx, h * 0.97f), strokeWidth = 1.6f)
      }
    }

    // Crisp white CHNT/MCB brand stamp above toggle track
    drawCenteredLabel(
      measurer,
      "CHNT",
      Offset(if (poles == 1) w * 0.50f else w * 0.05f + poleW * 0.55f, h * 0.255f),
      Color(0xFFE5E7EB),
      if (poles == 1) 6.0f else 6.2f,
    )

    // Deep vertical toggle slot tracks per pole so UP (ON) vs DOWN (OFF) movement is crystal clear!
    val slotTop = h * 0.305f
    val slotH = h * 0.32f
    for (i in 0 until poles) {
      val pxCenter = w * 0.05f + (i + 0.5f) * poleW
      drawRoundRect(
        color = Color(0xFF111417),
        topLeft = Offset(pxCenter - poleW * 0.26f, slotTop),
        size = Size(poleW * 0.52f, slotH),
        cornerRadius = CornerRadius(3f, 3f),
      )
      // Status flag exposed in the uncovered portion of the real breaker track!
      if (isTripped) {
        drawRoundRect(Color(0xFFF59E0B), Offset(pxCenter - poleW * 0.18f, slotTop + slotH * 0.10f), Size(poleW * 0.36f, slotH * 0.80f), CornerRadius(2f, 2f))
      } else if (isOn) {
        // Lever flipped UP -> exposes bright RED "I ON" window at bottom of track
        drawRoundRect(Color(0xFFDC2626), Offset(pxCenter - poleW * 0.20f, slotTop + slotH * 0.52f), Size(poleW * 0.40f, slotH * 0.38f), CornerRadius(2f, 2f))
        drawCenteredLabel(measurer, "I ON", Offset(pxCenter, slotTop + slotH * 0.71f), Color.White, if (poles >= 3) 4.0f else 4.6f)
      } else {
        // Lever dropped DOWN -> exposes bright GREEN "O OFF" window at top of track
        drawRoundRect(Color(0xFF16A34A), Offset(pxCenter - poleW * 0.20f, slotTop + slotH * 0.08f), Size(poleW * 0.40f, slotH * 0.38f), CornerRadius(2f, 2f))
        drawCenteredLabel(measurer, "OFF", Offset(pxCenter, slotTop + slotH * 0.27f), Color.White, if (poles >= 3) 4.0f else 4.6f)
      }
    }

    // Unified 3D toggle bar physically moving UP (ON), CENTER (TRIP), or DOWN (OFF)
    val toggleTop = when {
      isTripped -> h * 0.405f
      isOn -> h * 0.295f
      else -> h * 0.505f
    }
    val barLeft = w * 0.07f
    val barW = w * 0.86f
    // Cast drop shadow under protruding lever
    drawRoundRect(
      color = Color(0x88000000),
      topLeft = Offset(barLeft, toggleTop + h * 0.025f),
      size = Size(barW, h * 0.125f),
      cornerRadius = CornerRadius(4f, 4f),
    )
    drawRoundRect(
      color = Color(0xFF474F58),
      topLeft = Offset(barLeft, toggleTop),
      size = Size(barW, h * 0.12f),
      cornerRadius = CornerRadius(4f, 4f),
    )
    // Bright top bevel rim so lever clearly stands out from the housing
    drawRoundRect(
      color = Color(0xFF94A3B8).copy(alpha = 0.55f),
      topLeft = Offset(barLeft + 2f, toggleTop + 1.5f),
      size = Size(barW - 4f, h * 0.028f),
      cornerRadius = CornerRadius(2f, 2f),
    )
    // Signature red right tip / ON-state indicator stripe
    drawRoundRect(
      color = if (isTripped) Color(0xFFF59E0B) else Color(0xFFE11D48),
      topLeft = Offset(barLeft + barW * 0.85f, toggleTop + h * 0.018f),
      size = Size(barW * 0.09f, h * 0.084f),
      cornerRadius = CornerRadius(1.5f, 1.5f),
    )

    val rating = if (poles >= 3) "NXB-63 C32" else "NXB-63 C16"
    drawCenteredLabel(
      measurer,
      if (isTripped) "TRIPPED" else rating,
      Offset(w * 0.50f, h * 0.715f),
      if (isTripped) Color(0xFFFF8A80) else Color(0xFFCBD5E1),
      if (poles == 1) 4.4f else 5.0f,
    )
    return
  }

  // Molded light-grey Schneider/ABB/CHINT housing for RCD / RCBO
  drawRoundRect(Color(0xFFF1F4F7), Offset(w * 0.03f, h * 0.02f), Size(w * 0.94f, h * 0.96f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFF9AA5B1), Offset(w * 0.03f, h * 0.02f), Size(w * 0.94f, h * 0.96f), CornerRadius(6f, 6f), style = Stroke(1.6f))
  // Top & bottom recessed terminal shrouds with vertical pole barriers
  drawRoundRect(Color(0xFFD8DFE6), Offset(w * 0.06f, h * 0.04f), Size(w * 0.88f, h * 0.16f), CornerRadius(4f, 4f))
  drawRoundRect(Color(0xFFD8DFE6), Offset(w * 0.06f, h * 0.80f), Size(w * 0.88f, h * 0.16f), CornerRadius(4f, 4f))
  if (poles > 1) {
    val poleW = (w * 0.88f) / poles
    for (i in 1 until poles) {
      val bx = w * 0.06f + i * poleW
      drawLine(Color(0xFF94A3B8), Offset(bx, h * 0.04f), Offset(bx, h * 0.22f), strokeWidth = 1.6f)
      drawLine(Color(0xFF94A3B8), Offset(bx, h * 0.78f), Offset(bx, h * 0.96f), strokeWidth = 1.6f)
    }
  }

  // Blue brand header band
  drawRoundRect(ChintBlue, Offset(w * 0.08f, h * 0.23f), Size(w * 0.84f, h * 0.105f), CornerRadius(2.5f, 2.5f))
  val seriesCode = if (type == ComponentType.CHINT_RCBO_1PN) "NXBLE RCBO" else "iID / NXL"
  drawCenteredLabel(measurer, seriesCode, Offset(w * 0.50f, h * 0.282f), Color.White, if (w < 60f) 4.6f else 5.4f)

  // Deep toggle travel track
  val rcdTrackTop = h * 0.355f
  val rcdTrackH = h * 0.32f
  drawRoundRect(Color(0xFFCBD5E1), Offset(w * 0.14f, rcdTrackTop), Size(w * 0.72f, rcdTrackH), CornerRadius(4f, 4f))

  // Status window in track
  if (isTripped) {
    drawRoundRect(Color(0xFFF59E0B), Offset(w * 0.32f, rcdTrackTop + rcdTrackH * 0.12f), Size(w * 0.36f, rcdTrackH * 0.76f), CornerRadius(2f, 2f))
  } else if (isOn) {
    drawRoundRect(Color(0xFFDC2626), Offset(w * 0.32f, rcdTrackTop + rcdTrackH * 0.58f), Size(w * 0.36f, rcdTrackH * 0.34f), CornerRadius(2f, 2f))
    drawCenteredLabel(measurer, "I ON", Offset(w * 0.50f, rcdTrackTop + rcdTrackH * 0.75f), Color.White, 4.8f)
  } else {
    drawRoundRect(Color(0xFF16A34A), Offset(w * 0.32f, rcdTrackTop + rcdTrackH * 0.08f), Size(w * 0.36f, rcdTrackH * 0.34f), CornerRadius(2f, 2f))
    drawCenteredLabel(measurer, "OFF", Offset(w * 0.50f, rcdTrackTop + rcdTrackH * 0.25f), Color.White, 4.8f)
  }

  // Blue toggle handle physically UP (ON) vs DOWN (OFF) vs CENTER (TRIP)
  val toggleTop = when {
    isTripped -> h * 0.445f
    isOn -> h * 0.355f
    else -> h * 0.535f
  }
  drawRoundRect(Color(0x44000000), Offset(w * 0.16f, toggleTop + h * 0.02f), Size(w * 0.68f, h * 0.135f), CornerRadius(4f, 4f))
  drawRoundRect(
    color = if (isTripped) Color(0xFFD32F2F) else ChintCyan,
    topLeft = Offset(w * 0.16f, toggleTop),
    size = Size(w * 0.68f, h * 0.13f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  val tag = if (isTripped) "TRIP" else if (isOn) "ON ▲" else "OFF ▼"
  drawCenteredLabel(measurer, tag, Offset(w * 0.50f, toggleTop + h * 0.065f), Color.White, 6.2f)

  if (type.name.startsWith("RCD") || type == ComponentType.CHINT_RCBO_1PN) {
    // Yellow/orange Test button
    drawRoundRect(Color(0xFFF59E0B), Offset(w * 0.68f, h * 0.69f), Size(w * 0.20f, h * 0.085f), CornerRadius(2f, 2f))
    drawCenteredLabel(measurer, "T", Offset(w * 0.78f, h * 0.732f), Color.White, 5.2f)
  }
}

private fun DrawScope.drawChintSpd(
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isHealthy: Boolean,
) {
  drawRoundRect(Color(0xFFF3F5F7), Offset(w * 0.04f, h * 0.06f), Size(w * 0.92f, h * 0.88f), CornerRadius(5f, 5f))
  drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.04f, h * 0.06f), Size(w * 0.92f, h * 0.88f), CornerRadius(5f, 5f), style = Stroke(1.5f))
  drawRoundRect(ChintBlue, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.14f), CornerRadius(2.5f, 2.5f))
  drawCenteredLabel(measurer, "CHINT NU6-II SPD", Offset(w * 0.50f, h * 0.25f), Color.White, 6f)
  val moduleW = (w * 0.84f) / 4f
  for (i in 0 until 4) {
    val mx = w * 0.08f + i * moduleW + 2f
    drawRoundRect(Color(0xFFDCE1E7), Offset(mx, h * 0.36f), Size(moduleW - 4f, h * 0.42f), CornerRadius(3f, 3f))
    drawRoundRect(
      color = if (isHealthy) Color(0xFF00C853) else Color(0xFFD32F2F),
      topLeft = Offset(mx + moduleW * 0.22f, h * 0.44f),
      size = Size(moduleW * 0.45f, h * 0.10f),
      cornerRadius = CornerRadius(2f, 2f),
    )
  }
  drawCenteredLabel(measurer, "40kA 4P", Offset(w * 0.50f, h * 0.70f), Color(0xFF37474F), 6.2f)
}

private fun DrawScope.drawUsBreaker(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isTripped: Boolean,
) {
  drawRoundRect(Color(0xFF1A1D20), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f), CornerRadius(5f, 5f))
  drawRoundRect(ChintBlue, Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, h * 0.10f), CornerRadius(2f, 2f))
  drawCenteredLabel(measurer, "CHINT", Offset(w * 0.50f, h * 0.21f), Color.White, 5.2f)
  val toggleTop = if (isOn && !isTripped) h * 0.29f else h * 0.53f
  drawRoundRect(
    color = if (isTripped) Color(0xFFD32F2F) else Color(0xFF37474F),
    topLeft = Offset(w * 0.20f, toggleTop),
    size = Size(w * 0.60f, h * 0.16f),
    cornerRadius = CornerRadius(3f, 3f),
  )
  drawCenteredLabel(measurer, if (isTripped) "TRIP" else if (isOn) "ON" else "OFF", Offset(w * 0.50f, toggleTop + h * 0.08f), Color.White, 6.8f)
}

private fun DrawScope.drawMoldedBreaker(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
  isTripped: Boolean,
) {
  val bg = if (type == ComponentType.MPCB) Color(0xFF263238) else Color(0xFFECEFF1)
  drawRoundRect(bg, Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f), CornerRadius(6f, 6f))
  drawRoundRect(
    color = if (type == ComponentType.MPCB) Color(0xFF111827) else Color(0xFF94A3B8),
    topLeft = Offset(w * 0.06f, h * 0.06f),
    size = Size(w * 0.88f, h * 0.88f),
    cornerRadius = CornerRadius(6f, 6f),
    style = Stroke(1.5f),
  )
  drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.17f), Size(w * 0.80f, h * 0.12f), CornerRadius(3f, 3f))
  drawCenteredLabel(measurer, if (type == ComponentType.MPCB) "GV2ME MPCB" else "NSX100 MCCB", Offset(w * 0.50f, h * 0.23f), Color.White, 5.4f)
  if (type == ComponentType.MPCB) {
    // Realistic GV2ME: left STOP (red, depressed when OFF) & right START (black, depressed when ON) + amp dial
    val startShift = if (isOn && !isTripped) 2.5f else 0f
    val stopShift = if (!isOn || isTripped) 2.5f else 0f
    drawRoundRect(Color(0xFFD32F2F), Offset(w * 0.24f, h * 0.34f + stopShift), Size(w * 0.23f, h * 0.19f), CornerRadius(3f, 3f))
    drawCenteredLabel(measurer, "O", Offset(w * 0.355f, h * 0.435f + stopShift), Color.White, 6.2f)
    drawRoundRect(Color(0xFF111827), Offset(w * 0.53f, h * 0.34f + startShift), Size(w * 0.23f, h * 0.19f), CornerRadius(3f, 3f))
    drawCenteredLabel(measurer, "I", Offset(w * 0.645f, h * 0.435f + startShift), Color.White, 6.2f)
    drawRoundRect(Color(0xFF0F172A), Offset(w * 0.24f, h * 0.58f), Size(w * 0.52f, h * 0.16f), CornerRadius(3f, 3f))
    drawCenteredLabel(
      measurer,
      if (isTripped) "TRIPPED" else if (isOn) "ON • RUN" else "OFF",
      Offset(w * 0.50f, h * 0.66f),
      if (isTripped) Color(0xFFFF8A80) else if (isOn) Color(0xFF4ADE80) else Color(0xFFCBD5E1),
      5.8f,
    )
  } else {
    // Deep recessed handle pocket moving UP (ON) vs DOWN (OFF) vs CENTER (TRIP)
    drawRoundRect(Color(0xFF1E293B), Offset(w * 0.28f, h * 0.33f), Size(w * 0.44f, h * 0.38f), CornerRadius(4f, 4f))
    if (isOn && !isTripped) {
      drawRoundRect(Color(0xFFDC2626), Offset(w * 0.34f, h * 0.58f), Size(w * 0.32f, h * 0.10f), CornerRadius(2f, 2f))
    } else if (!isTripped) {
      drawRoundRect(Color(0xFF16A34A), Offset(w * 0.34f, h * 0.36f), Size(w * 0.32f, h * 0.10f), CornerRadius(2f, 2f))
    }
    val leverTop = when {
      isTripped -> h * 0.44f
      isOn -> h * 0.34f
      else -> h * 0.55f
    }
    drawRoundRect(
      color = if (isTripped) Color(0xFFF59E0B) else if (isOn) Color(0xFF0F172A) else Color(0xFF475569),
      topLeft = Offset(w * 0.32f, leverTop),
      size = Size(w * 0.36f, h * 0.15f),
      cornerRadius = CornerRadius(4f, 4f),
    )
    drawCenteredLabel(measurer, if (isTripped) "TRIP" else if (isOn) "I ON" else "O OFF", Offset(w * 0.50f, h * 0.77f), Color(0xFF1F2937), 6.5f)
  }
}

private fun DrawScope.drawDisconnector(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isOn: Boolean,
) {
  drawRoundRect(Color(0xFFECEFF1), Offset(w * 0.04f, h * 0.06f), Size(w * 0.92f, h * 0.88f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFFB0BEC5), Offset(w * 0.04f, h * 0.06f), Size(w * 0.92f, h * 0.88f), CornerRadius(6f, 6f), style = Stroke(1.5f))
  drawRoundRect(ChintBlue, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.11f), CornerRadius(2f, 2f))
  drawCenteredLabel(measurer, "CHINT NH40", Offset(w * 0.50f, h * 0.235f), Color.White, 5.8f)
  val center = Offset(w * 0.52f, h * 0.54f)
  rotate(if (isOn) -25f else 35f, pivot = center) {
    drawRoundRect(ChintCyan, Offset(center.x - 7f, center.y - h * 0.24f), Size(14f, h * 0.36f), CornerRadius(4f, 4f))
  }
  drawCenteredLabel(measurer, if (isOn) "ON" else "OFF", Offset(w * 0.24f, h * 0.54f), Color(0xFF263238), 7f)
}

private fun DrawScope.drawOverloadRelay(
  type: ComponentType,
  w: Float,
  h: Float,
  measurer: TextMeasurer,
  isTripped: Boolean,
) {
  if (type == ComponentType.MOTOR_PROT_RELAY) {
    drawRoundRect(Color(0xFFCFD8DC), Offset(w * 0.04f, h * 0.04f), Size(w * 0.92f, h * 0.92f), CornerRadius(6f, 6f))
    drawRoundRect(ChintBlue, Offset(w * 0.12f, h * 0.22f), Size(w * 0.76f, h * 0.11f), CornerRadius(2.5f, 2.5f))
    drawCenteredLabel(measurer, "CHINT NJB1", Offset(w * 0.50f, h * 0.275f), Color.White, 5.8f)
    drawCircle(ChintCyan, radius = w * 0.09f, center = Offset(w * 0.36f, h * 0.44f))
    drawCircle(if (isTripped) Color(0xFFFF1744) else Color(0xFFFFEB3B), radius = w * 0.07f, center = Offset(w * 0.64f, h * 0.44f))
    drawCenteredLabel(measurer, if (isTripped) "TRIPPED" else "PHASE PROT", Offset(w * 0.50f, h * 0.66f), Color(0xFF1F2937), 5.8f)
    return
  }

  // Authentic CHINT NXR-25 Thermal Overload Relay (matches user hardware photo!)
  // 1. Top 3 copper prong pins + black molded base sleeves (L1, L2, L3)
  val prongXs = listOf(w * 0.22f, w * 0.50f, w * 0.78f)
  for (px in prongXs) {
    drawRoundRect(
      color = Color(0xFFD27D2D),
      topLeft = Offset(px - w * 0.025f, h * 0.03f),
      size = Size(w * 0.05f, h * 0.18f),
      cornerRadius = CornerRadius(2f, 2f),
    )
    drawRoundRect(
      color = Color(0xFF1F2429),
      topLeft = Offset(px - w * 0.055f, h * 0.13f),
      size = Size(w * 0.11f, h * 0.09f),
      cornerRadius = CornerRadius(2f, 2f),
    )
  }

  // 2. Upper dark charcoal faceplate (CHNT NXR-25 + amp dial + STOP / RESET)
  drawRoundRect(
    color = Color(0xFF282D33),
    topLeft = Offset(w * 0.04f, h * 0.20f),
    size = Size(w * 0.92f, h * 0.35f),
    cornerRadius = CornerRadius(5f, 5f),
  )
  drawRoundRect(
    color = Color(0xFF4B5563),
    topLeft = Offset(w * 0.04f, h * 0.20f),
    size = Size(w * 0.92f, h * 0.35f),
    cornerRadius = CornerRadius(5f, 5f),
    style = Stroke(1.3f),
  )
  // Blue CHNT badge + NXR-25 text
  drawRoundRect(ChintBlue, Offset(w * 0.08f, h * 0.22f), Size(w * 0.36f, h * 0.055f), CornerRadius(2f, 2f))
  drawCenteredLabel(measurer, "CHNT", Offset(w * 0.26f, h * 0.247f), Color.White, 5.2f)
  drawCenteredLabel(measurer, "NXR-25", Offset(w * 0.72f, h * 0.255f), Color.White, 6.2f)

  // Left recessed window with blue rotating amperage dial & red TEST slider
  drawRoundRect(Color(0xFF14181D), Offset(w * 0.08f, h * 0.295f), Size(w * 0.38f, h * 0.225f), CornerRadius(3f, 3f))
  val dialCenter = Offset(w * 0.27f, h * 0.385f)
  val dialR = minOf(w, h) * 0.11f
  drawCircle(Color(0xFF2E7BC4), radius = dialR, center = dialCenter)
  drawLine(Color(0xFF102A45), Offset(dialCenter.x - dialR * 0.55f, dialCenter.y - dialR * 0.55f), Offset(dialCenter.x + dialR * 0.55f, dialCenter.y + dialR * 0.55f), strokeWidth = 2.4f)
  drawLine(Color(0xFF102A45), Offset(dialCenter.x + dialR * 0.55f, dialCenter.y - dialR * 0.55f), Offset(dialCenter.x - dialR * 0.55f, dialCenter.y + dialR * 0.55f), strokeWidth = 2.4f)
  drawRect(Color(0xFFC62828), Offset(w * 0.25f, h * 0.485f), Size(w * 0.06f, h * 0.03f))
  drawCenteredLabel(measurer, "TEST", Offset(w * 0.16f, h * 0.495f), Color(0xFFD1D5DB), 4.6f)

  // Right STOP / RESET labels & hardware buttons
  drawCenteredLabel(measurer, "STOP  RESET", Offset(w * 0.71f, h * 0.32f), Color(0xFFE5E7EB), 4.8f)
  // Yellow STOP "T" button
  drawRoundRect(
    color = if (isTripped) Color(0xFFFF5252) else Color(0xFFF5C428),
    topLeft = Offset(w * 0.53f, h * 0.36f),
    size = Size(w * 0.16f, h * 0.12f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  drawCenteredLabel(measurer, "T", Offset(w * 0.61f, h * 0.42f), Color(0xFF854D0E), 6.2f)
  // Blue RESET cross button
  val rstCenter = Offset(w * 0.80f, h * 0.42f)
  drawCircle(Color(0xFF4285F4), radius = w * 0.085f, center = rstCenter)
  drawLine(Color(0xFF1E3A8A), Offset(rstCenter.x - w * 0.05f, rstCenter.y), Offset(rstCenter.x + w * 0.05f, rstCenter.y), strokeWidth = 2.2f)
  drawLine(Color(0xFF1E3A8A), Offset(rstCenter.x, rstCenter.y - w * 0.05f), Offset(rstCenter.x, rstCenter.y + w * 0.05f), strokeWidth = 2.2f)

  // 3. Middle grey auxiliary terminal ledge (95-96 NC, 97-98 NO)
  drawRoundRect(
    color = Color(0xFF8E9AA4),
    topLeft = Offset(w * 0.03f, h * 0.545f),
    size = Size(w * 0.94f, h * 0.225f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  drawRoundRect(
    color = Color(0xFF4B5563),
    topLeft = Offset(w * 0.03f, h * 0.545f),
    size = Size(w * 0.94f, h * 0.225f),
    cornerRadius = CornerRadius(4f, 4f),
    style = Stroke(1.2f),
  )
  // Visual contact continuity bridges so learners see 95-96 (NC) vs 97-98 (NO) live!
  if (!isTripped) {
    drawLine(Color(0xFF22C55E), Offset(w * 0.16f, h * 0.62f), Offset(w * 0.38f, h * 0.62f), strokeWidth = 3.0f, cap = StrokeCap.Round)
    drawLine(Color(0xFF6B7280), Offset(w * 0.62f, h * 0.62f), Offset(w * 0.69f, h * 0.62f), strokeWidth = 2.0f)
    drawLine(Color(0xFF6B7280), Offset(w * 0.77f, h * 0.62f), Offset(w * 0.84f, h * 0.62f), strokeWidth = 2.0f)
  } else {
    drawLine(Color(0xFFEF4444), Offset(w * 0.16f, h * 0.62f), Offset(w * 0.23f, h * 0.62f), strokeWidth = 2.2f)
    drawLine(Color(0xFFEF4444), Offset(w * 0.31f, h * 0.62f), Offset(w * 0.38f, h * 0.62f), strokeWidth = 2.2f)
    drawLine(Color(0xFF22C55E), Offset(w * 0.62f, h * 0.62f), Offset(w * 0.84f, h * 0.62f), strokeWidth = 3.0f, cap = StrokeCap.Round)
  }
  // Molded terminal barrier ribs
  for (rx in listOf(0.27f, 0.50f, 0.73f)) {
    drawLine(Color(0xFF5A6570), Offset(w * rx, h * 0.55f), Offset(w * rx, h * 0.76f), strokeWidth = 1.6f)
  }
  drawCenteredLabel(
    measurer,
    if (!isTripped) "95-96 NC ●" else "95-96 OPEN",
    Offset(w * 0.27f, h * 0.72f),
    if (!isTripped) Color(0xFFDCFCE7) else Color(0xFFFEE2E2),
    4.6f,
  )
  drawCenteredLabel(
    measurer,
    if (isTripped) "97-98 NO ●" else "97-98 NO",
    Offset(w * 0.73f, h * 0.72f),
    if (isTripped) Color(0xFFDCFCE7) else Color.White,
    4.6f,
  )
  drawCenteredLabel(
    measurer,
    if (isTripped) "TRIPPED" else "NORMAL",
    Offset(w * 0.71f, h * 0.515f),
    if (isTripped) Color(0xFFFF8A80) else Color(0xFF86EFAC),
    4.5f,
  )

  // 4. Bottom grey main power terminal ledge (2/T1, 4/T2, 6/T3)
  drawRoundRect(
    color = Color(0xFF7B8792),
    topLeft = Offset(w * 0.05f, h * 0.77f),
    size = Size(w * 0.90f, h * 0.21f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  drawRoundRect(
    color = Color(0xFF374151),
    topLeft = Offset(w * 0.05f, h * 0.77f),
    size = Size(w * 0.90f, h * 0.21f),
    cornerRadius = CornerRadius(4f, 4f),
    style = Stroke(1.2f),
  )
  for (rx in listOf(0.36f, 0.64f)) {
    drawLine(Color(0xFF4B5563), Offset(w * rx, h * 0.775f), Offset(w * rx, h * 0.975f), strokeWidth = 1.6f)
  }
}

private fun DrawScope.drawMainPanel(w: Float, h: Float, measurer: TextMeasurer, isOn: Boolean) {
  drawRoundRect(Color(0xFF94A3B8), Offset(w * 0.08f, h * 0.05f), Size(w * 0.84f, h * 0.90f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFF334155), Offset(w * 0.16f, h * 0.14f), Size(w * 0.68f, h * 0.72f), CornerRadius(4f, 4f))
  drawRoundRect(ChintBlue, Offset(w * 0.20f, h * 0.18f), Size(w * 0.60f, h * 0.14f), CornerRadius(2.5f, 2.5f))
  drawCenteredLabel(measurer, "CHINT NX3", Offset(w * 0.50f, h * 0.25f), Color.White, 6.2f)
  val toggleTop = if (isOn) h * 0.38f else h * 0.54f
  drawRoundRect(Color(0xFF1E293B), Offset(w * 0.30f, h * 0.37f), Size(w * 0.40f, h * 0.34f), CornerRadius(4f, 4f))
  drawRoundRect(
    color = if (isOn) Color(0xFFDC2626) else Color(0xFF16A34A),
    topLeft = Offset(w * 0.34f, toggleTop),
    size = Size(w * 0.32f, h * 0.14f),
    cornerRadius = CornerRadius(3f, 3f),
  )
  drawCenteredLabel(
    measurer,
    if (isOn) "ON" else "OFF",
    Offset(w * 0.50f, toggleTop + h * 0.07f),
    Color.White,
    6.0f,
  )
}
