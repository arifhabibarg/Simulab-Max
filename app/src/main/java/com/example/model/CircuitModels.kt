package com.example.model

enum class PhaseSystem(val badgeLabel: String, val lineToLineV: Int, val lineToNeutralV: Int) {
  THREE_PHASE_380V("Phase System:380V", 380, 220),
  SINGLE_PHASE_220V("Phase System:220V", 220, 220),
}

data class WireColorOption(
  val id: String,
  val name: String,
  val colorHex: Long,
  val isPeStripe: Boolean = false,
)

val DEFAULT_WIRE_COLORS = listOf(
  WireColorOption("brown", "Brown (L1)", 0xFF8B4513),
  WireColorOption("black", "Black (L2)", 0xFF141414),
  WireColorOption("dark_gray", "Dark Gray (L3)", 0xFF6E7378),
  WireColorOption("blue", "Blue (N)", 0xFF2176FF),
  WireColorOption("white", "White", 0xFFF4F5F6),
  WireColorOption("red", "Red (Control)", 0xFFF21616),
  WireColorOption("pe_stripe", "Green/Yellow (PE)", 0xFF28A745, isPeStripe = true),
  WireColorOption("orange", "Orange", 0xFFF39C12),
  WireColorOption("light_gray", "Light Gray", 0xFFB8BDC2),
  WireColorOption("yellow", "Yellow", 0xFFF7E600),
)

data class PlacedComponent(
  val id: String,
  val type: ComponentType,
  val x: Float,
  val y: Float,
  val rotation: Int = 0, // 0, 90, 180, 270
  val label: String = type.shortPrefix,
  val isOn: Boolean = false,
  val isPressed: Boolean = false,
  val selectorPosition: Int = 0, // for Fwd/Rev (0=OFF, 1=FWD, 2=REV)
  val timerSeconds: Float = 3.0f,
  val customDefId: String? = null,
)

data class WirePoint(
  val x: Float,
  val y: Float,
)

data class Wire(
  val id: String,
  val fromComponentId: String,
  val fromTerminalId: String,
  val toComponentId: String,
  val toTerminalId: String,
  val colorHex: Long,
  val isPeStripe: Boolean = false,
  val waypoints: List<WirePoint> = emptyList(),
)

data class DraftWireStub(
  val id: String,
  val fromComponentId: String,
  val fromTerminalId: String,
  val colorHex: Long,
  val isPeStripe: Boolean = false,
  val waypoints: List<WirePoint> = emptyList(),
  val openEnd: WirePoint,
)

enum class PotentialSource {
  NONE,
  L1,
  L2,
  L3,
  NEUTRAL,
  PE,
  DC_POS_24V,
  DC_NEG_0V,
  AC_24V,
}

data class NodePotential(
  val source: PotentialSource = PotentialSource.NONE,
  val voltageLabel: String = "0V",
) {
  val isHot: Boolean
    get() = source == PotentialSource.L1 ||
      source == PotentialSource.L2 ||
      source == PotentialSource.L3 ||
      source == PotentialSource.DC_POS_24V ||
      source == PotentialSource.AC_24V

  val isReturn: Boolean
    get() = source == PotentialSource.NEUTRAL ||
      source == PotentialSource.DC_NEG_0V ||
      source == PotentialSource.PE
}

data class MeterReading(
  val volts: Float = 0f,
  val amps: Float = 0f,
  val kwh: Double = 0.0,
)

data class SimulationSnapshot(
  val isRunning: Boolean = false,
  val nodePotentials: Map<String, NodePotential> = emptyMap(),
  val energizedWires: Set<String> = emptySet(),
  val energizedComponents: Set<String> = emptySet(),
  val motorStates: Map<String, Int> = emptyMap(), // 0=stop, 1=CW, -1=CCW, 2=high-speed
  val meterReadings: Map<String, MeterReading> = emptyMap(),
  val timerProgress: Map<String, Float> = emptyMap(), // 0f..1f
  val timerTriggered: Set<String> = emptySet(),
  val trippedComponents: Set<String> = emptySet(),
  val faultMessage: String? = null,
  val hintMessage: String? = null,
)

const val POWER_BUS_ID = "POWER_BUS"

fun powerBusTerminals(phaseSystem: PhaseSystem): List<TerminalSpec> {
  return when (phaseSystem) {
    PhaseSystem.THREE_PHASE_380V -> listOf(
      TerminalSpec("L1", "L1", 0.27f, 0.50f, TerminalTone.LINE),
      TerminalSpec("L2", "L2", 0.34f, 0.50f, TerminalTone.LINE),
      TerminalSpec("L3", "L3", 0.41f, 0.50f, TerminalTone.LINE),
      TerminalSpec("N", "N", 0.48f, 0.50f, TerminalTone.NEUTRAL),
      TerminalSpec("PE", "PE", 0.55f, 0.50f, TerminalTone.PE),
    )
    PhaseSystem.SINGLE_PHASE_220V -> listOf(
      TerminalSpec("L1", "L", 0.34f, 0.50f, TerminalTone.LINE),
      TerminalSpec("N", "N", 0.42f, 0.50f, TerminalTone.NEUTRAL),
      TerminalSpec("PE", "PE", 0.50f, 0.50f, TerminalTone.PE),
    )
  }
}

const val WORKBENCH_GRID_STEP_DP = 12.5f

fun snapToWorkbenchGrid(value: Float): Float =
  kotlin.math.round(value / WORKBENCH_GRID_STEP_DP) * WORKBENCH_GRID_STEP_DP

fun PlacedComponent.resolvedDef(customDefs: Map<String, CustomComponentDef>): CustomComponentDef? =
  if (type == ComponentType.CUSTOM_PHOTO && !customDefId.isNullOrBlank()) customDefs[customDefId] else null

fun PlacedComponent.resolvedWidthDp(customDefs: Map<String, CustomComponentDef>): Float =
  resolvedDef(customDefs)?.widthDp ?: type.widthDp

fun PlacedComponent.resolvedHeightDp(customDefs: Map<String, CustomComponentDef>): Float =
  resolvedDef(customDefs)?.heightDp ?: type.heightDp

fun PlacedComponent.resolvedTerminals(customDefs: Map<String, CustomComponentDef>): List<TerminalSpec> =
  resolvedDef(customDefs)?.terminals ?: type.terminals

fun PlacedComponent.resolvedDisplayName(customDefs: Map<String, CustomComponentDef>): String =
  resolvedDef(customDefs)?.displayName ?: type.displayName

fun PlacedComponent.resolvedModelName(customDefs: Map<String, CustomComponentDef>): String =
  resolvedDef(customDefs)?.modelLabel ?: type.chintModel

fun PlacedComponent.resolvedDescription(customDefs: Map<String, CustomComponentDef>): String =
  resolvedDef(customDefs)?.description ?: type.description

fun PlacedComponent.resolvedShortPrefix(customDefs: Map<String, CustomComponentDef>): String =
  resolvedDef(customDefs)?.shortPrefix ?: type.shortPrefix

fun PlacedComponent.resolvedIsInteractive(customDefs: Map<String, CustomComponentDef>): Boolean =
  resolvedDef(customDefs)?.role?.isInteractiveToggle ?: type.isInteractive

fun PlacedComponent.resolvedIsMomentary(customDefs: Map<String, CustomComponentDef>): Boolean =
  resolvedDef(customDefs)?.role?.isMomentary ?: type.isMomentary

fun PlacedComponent.resolvedHasTimer(customDefs: Map<String, CustomComponentDef>): Boolean =
  resolvedDef(customDefs)?.role?.hasTimer ?: type.hasTimer

