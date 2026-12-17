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
        labelFontSp = 5.8f
        labelLocal = when {
          spec.ry < 0.25f -> Offset(tx, ty + termRadiusPx + 6.2f * pxPerDp)
          else -> Offset(tx, ty + termRadiusPx + 5.6f * pxPerDp)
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
  val pad = 3f
  drawRoundRect(
    color = Color(0xFFFFFFFF),
    topLeft = Offset(0f, 0f),
    size = Size(w, h),
    cornerRadius = CornerRadius(8f, 8f),
  )
  val borderColor = when {
    isTripped -> Color(0xFFD92424)
    isEnergized -> Color(0xFF138457)
    else -> Color(0xFFBFC8D0)
  }
  drawRoundRect(
    color = borderColor,
    topLeft = Offset(0f, 0f),
    size = Size(w, h),
    cornerRadius = CornerRadius(8f, 8f),
    style = Stroke(width = if (isEnergized || isTripped) 3.2f else 1.5f),
  )

  val img = CustomComponentImageStore.getCachedBitmap(def.imagePath)
  if (img != null) {
    drawImage(
      image = img,
      dstOffset = IntOffset(pad.roundToInt(), pad.roundToInt()),
      dstSize = IntSize((w - pad * 2f).roundToInt().coerceAtLeast(1), (h - pad * 2f).roundToInt().coerceAtLeast(1)),
    )
  } else {
    drawRoundRect(
      color = Color(0xFFE9EEF2),
      topLeft = Offset(pad, pad),
      size = Size(w - pad * 2f, h - pad * 2f),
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
    ComponentType.OUTLET -> drawNemaSwitchOrOutlet(type, w, h, measurer, isOn, isEnergized)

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

    ComponentType.TIME_SWITCH -> drawTimeSwitch(w, h, measurer, isOn, timerSeconds)

    // ── ELECTRICAL DEVICES ──────────────────────────────────────────────────
    ComponentType.PILOT_LIGHT_GREEN,
    ComponentType.PILOT_LIGHT_RED,
    ComponentType.PILOT_LIGHT_YELLOW -> drawPilotLight(type, w, h, measurer, isEnergized)

    ComponentType.LAMP -> drawIncandescentLamp(w, h, isEnergized)
    ComponentType.FLUORESCENT_LAMP -> drawFluorescentLamp(w, h, isEnergized)
    ComponentType.BUZZER -> drawBuzzer(w, h, measurer, isEnergized)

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
  val plateColor = Color(0xFFE7BA9E)
  val borderColor = Color(0xFFC49274)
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
    style = Stroke(width = 2f),
  )

  when (type) {
    ComponentType.ONE_WAY_SWITCH -> {
      val pL = Offset(w * 0.50f, h * 0.14f)
      val pEnd = if (isOn) Offset(w * 0.50f, h * 0.86f) else Offset(w * 0.28f, h * 0.72f)
      drawLine(Color(0xFF4CAF50), pL, pEnd, strokeWidth = 3.2f, cap = StrokeCap.Round)
      drawCenteredLabel(measurer, if (isOn) "ON" else "OFF", Offset(w * 0.50f, h * 0.50f), Color(0xFF4E342E), 7.5f)
    }
    ComponentType.TWO_WAY_SWITCH -> {
      val pL = Offset(w * 0.50f, h * 0.14f)
      val pTarget = if (isOn) Offset(w * 0.72f, h * 0.86f) else Offset(w * 0.28f, h * 0.86f)
      drawLine(Color(0xFF2E7D32), pL, pTarget, strokeWidth = 3.2f, cap = StrokeCap.Round)
    }
    ComponentType.INTERMEDIATE_SWITCH, ComponentType.DOUBLE_TWO_WAY_SWITCH -> {
      val t = type.terminals
      if (t.size >= 4) {
        val c1 = if (isOn) Offset(t[3].rx * w, t[3].ry * h) else Offset(t[2].rx * w, t[2].ry * h)
        val c2 = if (isOn) Offset(t[2].rx * w, t[2].ry * h) else Offset(t[3].rx * w, t[3].ry * h)
        drawLine(Color(0xFF2E7D32), Offset(t[0].rx * w, t[0].ry * h), c1, strokeWidth = 2.8f)
        drawLine(Color(0xFF2E7D32), Offset(t[1].rx * w, t[1].ry * h), c2, strokeWidth = 2.8f)
      }
    }
    ComponentType.SWITCHED_SOCKET, ComponentType.SOCKET -> {
      drawCircle(Color(0xFFD5A284), radius = w * 0.24f, center = Offset(w * 0.50f, h * 0.56f))
      drawRect(Color(0xFF263238), Offset(w * 0.34f, h * 0.52f), Size(w * 0.08f, h * 0.14f))
      drawRect(Color(0xFF263238), Offset(w * 0.58f, h * 0.52f), Size(w * 0.08f, h * 0.14f))
      drawRect(Color(0xFF263238), Offset(w * 0.46f, h * 0.40f), Size(w * 0.08f, h * 0.10f))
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
      drawRect(Color(0xFFD32F2F), Offset(w * 0.40f, h * 0.47f), Size(w * 0.20f, h * 0.05f))
    }
    if (isEnergized) drawCircle(Color(0xFF00E676), 4f, Offset(w * 0.50f, h * 0.20f))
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

  // Plunger shaft + collar
  val plungerDrop = if (active) h * 0.06f else 0f
  drawRect(Color(0xFF9EA7B0), Offset(w * 0.38f, h * 0.24f + plungerDrop), Size(w * 0.24f, h * 0.18f))
  drawRoundRect(Color(0xFF545E66), Offset(w * 0.20f, h * 0.34f), Size(w * 0.60f, h * 0.08f), CornerRadius(3f, 3f))

  if (isIlluminated && isEnergized) {
    drawCircle(Color(0xFF00E676).copy(alpha = 0.42f), radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.18f + plungerDrop))
  }

  // Button cap or rotary knob
  if (type == ComponentType.E_STOP) {
    drawOval(capColor, Offset(w * 0.16f, h * 0.08f + plungerDrop), Size(w * 0.68f, h * 0.22f))
    drawCenteredLabel(measurer, "E-STOP", Offset(w * 0.50f, h * 0.18f + plungerDrop), Color.White, 6.5f)
  } else if (type == ComponentType.SELECTOR_SWITCH) {
    drawRoundRect(Color(0xFF37474F), Offset(w * 0.26f, h * 0.10f), Size(w * 0.48f, h * 0.24f), CornerRadius(6f, 6f))
    rotate(if (active) 35f else -35f, pivot = Offset(w * 0.50f, h * 0.22f)) {
      drawRoundRect(Color.White, Offset(w * 0.46f, h * 0.10f), Size(w * 0.08f, h * 0.22f), CornerRadius(2f, 2f))
    }
  } else {
    drawRoundRect(
      color = capColor,
      topLeft = Offset(w * 0.22f, h * 0.10f + plungerDrop),
      size = Size(w * 0.56f, h * 0.16f),
      cornerRadius = CornerRadius(6f, 6f),
    )
    if (isIlluminated) {
      drawCenteredLabel(measurer, "LED", Offset(w * 0.50f, h * 0.18f + plungerDrop), Color.White, 6f)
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
    listOf(Color(0xFFD92424) to 0.24f, Color(0xFF28A745) to 0.52f, Color(0xFF1E88E5) to 0.80f)
  } else {
    listOf(Color(0xFFD92424) to 0.32f, Color(0xFF28A745) to 0.70f)
  }
  btns.forEachIndexed { idx, (c, ry) ->
    val active = (idx == 0 && isPressed) || (idx == 1 && selectorPosition == 1) || (idx == 2 && selectorPosition == 2)
    drawCircle(c, radius = w * 0.16f, center = Offset(w * 0.64f, h * ry))
    if (active) drawCircle(Color.White, radius = w * 0.07f, center = Offset(w * 0.64f, h * ry))
  }
  drawLabelText(measurer, "PBS", Offset(w * 0.30f, h * 0.10f), Color(0xFFB0BEC5), 6.5f)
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
  timerSeconds: Float,
) {
  drawRoundRect(Color(0xFFD5D8DC), Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.88f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFF90A4AE), Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.88f), CornerRadius(6f, 6f), style = Stroke(2f))
  drawRoundRect(Color(0xFF9EBF9E), Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.28f), CornerRadius(4f, 4f))
  drawCenteredLabel(measurer, if (isOn) "ON ${timerSeconds.toInt()}s" else "OFF", Offset(w * 0.50f, h * 0.30f), Color(0xFF1B2B1B), 8f)
  drawCenteredLabel(measurer, "TIMER", Offset(w * 0.50f, h * 0.58f), Color(0xFF37474F), 7f)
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

    // Crisp white CHNT stamp at upper-left
    drawCenteredLabel(
      measurer,
      "CHNT",
      Offset(if (poles == 1) w * 0.50f else w * 0.05f + poleW * 0.55f, h * 0.28f),
      Color(0xFFE5E7EB),
      if (poles == 1) 6.2f else 6.4f,
    )

    // Unified matte black toggle bar with signature red accent tip on right
    val toggleTop = if (isOn && !isTripped) h * 0.37f else h * 0.48f
    val barLeft = w * 0.07f
    val barW = w * 0.86f
    drawRoundRect(
      color = Color(0xFF393F46),
      topLeft = Offset(barLeft, toggleTop),
      size = Size(barW, h * 0.12f),
      cornerRadius = CornerRadius(3.5f, 3.5f),
    )
    drawRoundRect(
      color = Color(0xFF171A1D),
      topLeft = Offset(barLeft, toggleTop),
      size = Size(barW, h * 0.12f),
      cornerRadius = CornerRadius(3.5f, 3.5f),
      style = Stroke(1.2f),
    )
    // Red right-edge tip on toggle bar
    drawRoundRect(
      color = if (isTripped) Color(0xFFFF5252) else Color(0xFFD93829),
      topLeft = Offset(barLeft + barW * 0.86f, toggleTop + h * 0.015f),
      size = Size(barW * 0.08f, h * 0.09f),
      cornerRadius = CornerRadius(1.5f, 1.5f),
    )

    // Per-pole I-ON / O-OFF rocker tag + red/green indicator window
    for (i in 0 until poles) {
      val pxCenter = w * 0.05f + (i + 0.5f) * poleW
      drawRoundRect(
        color = Color(0xFF1D2126),
        topLeft = Offset(pxCenter - poleW * 0.34f, h * 0.51f),
        size = Size(poleW * 0.68f, h * 0.08f),
        cornerRadius = CornerRadius(2f, 2f),
      )
      drawCenteredLabel(
        measurer,
        if (isOn && !isTripped) "I-ON" else "OFF",
        Offset(pxCenter, h * 0.55f),
        Color(0xFFD1D5DB),
        if (poles >= 3) 4.4f else 5.0f,
      )
      drawRoundRect(
        color = if (isOn && !isTripped) Color(0xFFD93829) else Color(0xFF16A34A),
        topLeft = Offset(pxCenter - poleW * 0.16f, h * 0.635f),
        size = Size(poleW * 0.32f, h * 0.055f),
        cornerRadius = CornerRadius(1.5f, 1.5f),
      )
    }

    val rating = if (poles >= 3) "NXB-63 C32" else "NXB-63 C16"
    drawCenteredLabel(
      measurer,
      if (isTripped) "TRIP" else rating,
      Offset(if (poles == 1) w * 0.50f else w * 0.30f, h * 0.725f),
      if (isTripped) Color(0xFFFF8A80) else Color(0xFFCBD5E1),
      if (poles == 1) 4.6f else 5.0f,
    )
    return
  }

  // Molded light-grey CHINT NXL / NXBLE housing for RCD / RCBO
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

  // CHINT Blue brand header band
  drawRoundRect(ChintBlue, Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.12f), CornerRadius(2.5f, 2.5f))
  val seriesCode = when {
    type == ComponentType.CHINT_RCBO_1PN -> "CHINT NXBLE"
    else -> "CHINT NXL"
  }
  drawCenteredLabel(measurer, seriesCode, Offset(w * 0.50f, h * 0.30f), Color.White, if (w < 60f) 4.8f else 5.8f)

  // Contact state indicator window (green = OFF safe, red = ON live)
  drawRoundRect(
    color = if (isOn && !isTripped) Color(0xFFDC2626) else Color(0xFF16A34A),
    topLeft = Offset(w * 0.36f, h * 0.38f),
    size = Size(w * 0.28f, h * 0.055f),
    cornerRadius = CornerRadius(2f, 2f),
  )

  // Blue toggle handle (CHINT signature blue)
  val toggleTop = if (isOn && !isTripped) h * 0.45f else h * 0.57f
  drawRoundRect(
    color = if (isTripped) Color(0xFFD32F2F) else ChintCyan,
    topLeft = Offset(w * 0.14f, toggleTop),
    size = Size(w * 0.72f, h * 0.16f),
    cornerRadius = CornerRadius(4f, 4f),
  )
  val tag = if (isTripped) "TRIP" else if (isOn) "ON" else "OFF"
  drawCenteredLabel(measurer, tag, Offset(w * 0.50f, toggleTop + h * 0.08f), Color.White, 7f)

  if (type.name.startsWith("RCD") || type == ComponentType.CHINT_RCBO_1PN) {
    // Yellow/orange Test button on CHINT NXL / NXBLE
    drawRoundRect(Color(0xFFF59E0B), Offset(w * 0.66f, h * 0.69f), Size(w * 0.22f, h * 0.09f), CornerRadius(2f, 2f))
    drawCenteredLabel(measurer, "T", Offset(w * 0.77f, h * 0.735f), Color.White, 5.5f)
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
  drawRoundRect(ChintBlue, Offset(w * 0.10f, h * 0.17f), Size(w * 0.80f, h * 0.12f), CornerRadius(3f, 3f))
  drawCenteredLabel(measurer, if (type == ComponentType.MPCB) "CHINT NS2-25" else "CHINT NXM-125", Offset(w * 0.50f, h * 0.23f), Color.White, 5.8f)
  if (type == ComponentType.MPCB) {
    drawRoundRect(Color(0xFFD32F2F), Offset(w * 0.28f, h * 0.34f), Size(w * 0.44f, h * 0.16f), CornerRadius(3f, 3f))
    drawRoundRect(Color(0xFF37474F), Offset(w * 0.28f, h * 0.53f), Size(w * 0.44f, h * 0.16f), CornerRadius(3f, 3f))
    drawCenteredLabel(measurer, if (isTripped) "TRIP" else if (isOn) "ON" else "STOP", Offset(w * 0.50f, h * 0.42f), Color.White, 6.8f)
  } else {
    drawRoundRect(
      color = if (isTripped) Color(0xFFD32F2F) else if (isOn) ChintBlue else Color(0xFF78909C),
      topLeft = Offset(w * 0.34f, if (isOn) h * 0.36f else h * 0.52f),
      size = Size(w * 0.32f, h * 0.18f),
      cornerRadius = CornerRadius(4f, 4f),
    )
    drawCenteredLabel(measurer, if (isOn) "I" else "O", Offset(w * 0.50f, h * 0.74f), Color(0xFF263238), 7.5f)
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
  // Molded terminal barrier ribs
  for (rx in listOf(0.27f, 0.50f, 0.73f)) {
    drawLine(Color(0xFF5A6570), Offset(w * rx, h * 0.55f), Offset(w * rx, h * 0.76f), strokeWidth = 1.6f)
  }
  drawCenteredLabel(measurer, "NC", Offset(w * 0.27f, h * 0.69f), Color.White, 4.8f)
  drawCenteredLabel(measurer, "NO", Offset(w * 0.73f, h * 0.69f), Color.White, 4.8f)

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
  drawRoundRect(Color(0xFF90A4AE), Offset(w * 0.08f, h * 0.05f), Size(w * 0.84f, h * 0.90f), CornerRadius(6f, 6f))
  drawRoundRect(Color(0xFF37474F), Offset(w * 0.16f, h * 0.14f), Size(w * 0.68f, h * 0.72f), CornerRadius(4f, 4f))
  drawCenteredLabel(measurer, if (isOn) "CHINT NX3 ON" else "CHINT NX3", Offset(w * 0.50f, h * 0.50f), Color.White, 7f)
}
