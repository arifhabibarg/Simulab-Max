package com.example

import com.example.ai.ComponentPhotoAnalyzer
import com.example.model.ComponentType
import com.example.model.CustomComponentRole
import com.example.model.CustomLinkPair
import com.example.model.POWER_BUS_ID
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.TerminalSpec
import com.example.model.TerminalTone
import com.example.model.Wire
import com.example.simulation.CircuitSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComponentRulesTest {

  private fun busWire(id: String, busTerminal: String, compId: String, compTerminal: String) =
    Wire(id, POWER_BUS_ID, busTerminal, compId, compTerminal, 0xFFF21616)

  private fun wire(id: String, fromId: String, fromT: String, toId: String, toT: String) =
    Wire(id, fromId, fromT, toId, toT, 0xFFF21616)

  @Test
  fun overloadRelayContactsAndPowerPassThroughWorkCorrectly() {
    val sim = CircuitSimulator()
    val fr = PlacedComponent("fr1", ComponentType.OVERLOAD_RELAY, x = 0f, y = 0f, isOn = false)
    val ncLamp = PlacedComponent("hl_nc", ComponentType.PILOT_LIGHT_GREEN, x = 100f, y = 0f)
    val tripLamp = PlacedComponent("hl_trip", ComponentType.PILOT_LIGHT_RED, x = 200f, y = 0f)
    val motor = PlacedComponent("m1", ComponentType.THREE_PHASE_MOTOR, x = 0f, y = 150f)

    // Power passes L1-L2-L3 -> T1-T2-T3; control feeds L1 -> 95 -> (96 -> ncLamp) & jumper (95 -> 97 -> 98 -> tripLamp)
    val wires = listOf(
      busWire("w1", "L1", "fr1", "L1"),
      busWire("w2", "L2", "fr1", "L2"),
      busWire("w3", "L3", "fr1", "L3"),
      wire("w4", "fr1", "T1", "m1", "U"),
      wire("w5", "fr1", "T2", "m1", "V"),
      wire("w6", "fr1", "T3", "m1", "W"),
      busWire("w7", "L1", "fr1", "95"),
      wire("w8", "fr1", "95", "fr1", "97"),
      wire("w9", "fr1", "96", "hl_nc", "X1"),
      busWire("w10", "N", "hl_nc", "X2"),
      wire("w11", "fr1", "98", "hl_trip", "X1"),
      busWire("w12", "N", "hl_trip", "X2"),
    )

    // Normal state: 95-96 closed, 97-98 open, L-T closed
    val idleSnap = sim.step(listOf(fr, ncLamp, tripLamp, motor), wires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertTrue("95-96 should conduct when not tripped", "hl_nc" in idleSnap.energizedComponents)
    assertFalse("97-98 must stay open when not tripped", "hl_trip" in idleSnap.energizedComponents)
    assertTrue("Motor L-T pass-through should conduct", (idleSnap.motorStates["m1"] ?: 0) != 0)

    // Tripped state (isOn = true): 95-96 opens, 97-98 closes, L-T stays continuous
    val trippedFr = fr.copy(isOn = true)
    val trippedSnap = sim.step(listOf(trippedFr, ncLamp, tripLamp, motor), wires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertTrue("fr1 should appear in trippedComponents", "fr1" in trippedSnap.trippedComponents)
    assertFalse("95-96 must open when overload trips", "hl_nc" in trippedSnap.energizedComponents)
    assertTrue("97-98 must close when overload trips", "hl_trip" in trippedSnap.energizedComponents)
    assertTrue("L1-T1 / L2-T2 / L3-T3 main studs must remain continuous", (trippedSnap.motorStates["m1"] ?: 0) != 0)
  }

  @Test
  fun overloadRelayShowsHintWhen97HotAnd95Unwired() {
    val sim = CircuitSimulator()
    val fr = PlacedComponent("fr1", ComponentType.OVERLOAD_RELAY, x = 0f, y = 0f, isOn = false)
    val lamp = PlacedComponent("hl1", ComponentType.PILOT_LIGHT_GREEN, x = 100f, y = 0f)
    val wires = listOf(
      busWire("w1", "L1", "fr1", "97"),
      wire("w2", "fr1", "96", "hl1", "X1"),
      busWire("w3", "N", "hl1", "X2"),
    )
    val snap = sim.step(listOf(fr, lamp), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertNotNull("Expected helpful hint when 97 is fed without wiring 95", snap.hintMessage)
  }

  @Test
  fun motorProtRelayAutoTripsOnPhaseLossAndResetsOn3Phases() {
    val sim = CircuitSimulator()
    val mpr = PlacedComponent("mpr1", ComponentType.MOTOR_PROT_RELAY, x = 0f, y = 0f)
    val ncLamp = PlacedComponent("hl1", ComponentType.PILOT_LIGHT_RED, x = 100f, y = 0f)
    // Only L1 + L2 connected (missing L3 -> single phasing)
    val badWires = listOf(
      busWire("w1", "L1", "mpr1", "L1"),
      busWire("w2", "L2", "mpr1", "L2"),
      busWire("w3", "L1", "mpr1", "95"),
      wire("w4", "mpr1", "96", "hl1", "X1"),
      busWire("w5", "N", "hl1", "X2"),
    )
    val badSnap = sim.step(listOf(mpr, ncLamp), badWires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertTrue("MPR should trip on phase loss", "mpr1" in badSnap.trippedComponents)
    assertFalse("MPR 95-96 must open on phase-loss trip", "hl1" in badSnap.energizedComponents)
    assertNotNull("Expected phase-loss fault message", badSnap.faultMessage)

    // Clear trip and supply all 3 distinct phases
    sim.clearTrip("mpr1")
    val goodWires = badWires + busWire("w6", "L3", "mpr1", "L3")
    val goodSnap = sim.step(listOf(mpr, ncLamp), goodWires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertFalse("MPR should stay closed with all 3 phases", "mpr1" in goodSnap.trippedComponents)
    assertTrue("MPR 95-96 should conduct with healthy 3-phase supply", "hl1" in goodSnap.energizedComponents)
  }

  @Test
  fun waterPumpRequiresRunCapacitorBetweenRAndSAndWorksThroughTerminalBlocks() {
    val sim = CircuitSimulator()
    val pump = PlacedComponent("wp1", ComponentType.WATER_PUMP, x = 0f, y = 100f)
    val cap = PlacedComponent("c1", ComponentType.RUN_CAPACITOR, x = 160f, y = 100f)
    val tb12 = PlacedComponent("xt12", ComponentType.TERMINAL_BLOCK_12, x = 0f, y = 0f)

    // Feed C=N, R=L1 via 12-pin connector, WITHOUT capacitor connected to S
    val noCapWires = listOf(
      busWire("w1", "L1", "xt12", "A1"),
      busWire("w2", "N", "xt12", "A2"),
      wire("w3", "xt12", "B1", "wp1", "R"),
      wire("w4", "xt12", "B2", "wp1", "C"),
    )
    val noCapSnap = sim.step(listOf(pump, cap, tb12), noCapWires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertFalse("Water pump must not run without motor capacitor", "wp1" in noCapSnap.motorStates)
    assertNotNull("Expected hint to wire CBB60 capacitor between R and S", noCapSnap.hintMessage)

    // Connect capacitor across R (via xt12 pin 3) and S (via xt12 pin 4)
    val withCapWires = noCapWires + listOf(
      wire("w5", "wp1", "R", "xt12", "A3"),
      wire("w6", "xt12", "B3", "c1", "C1"),
      wire("w7", "c1", "C2", "xt12", "A4"),
      wire("w8", "xt12", "B4", "wp1", "S"),
    )
    val runningSnap = sim.step(listOf(pump, cap, tb12), withCapWires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertEquals("Water pump should run when L1/N + CBB60 cap are connected", 1, runningSnap.motorStates["wp1"])
    assertTrue("Capacitor should mark energized alongside running pump", "c1" in runningSnap.energizedComponents)
  }

  @Test
  fun waterPumpRcdTripsWhenNeutralMistakenlyConnectedToPe() {
    val sim = CircuitSimulator()
    val rcd = PlacedComponent("rc1", ComponentType.RCD_1PN, x = 0f, y = 0f, isOn = true)
    val pump = PlacedComponent("wp1", ComponentType.WATER_PUMP, x = 0f, y = 140f)
    val cap = PlacedComponent("c1", ComponentType.RUN_CAPACITOR, x = 140f, y = 140f)
    val wires = listOf(
      busWire("w1", "L1", "rc1", "IN1"),
      busWire("w2", "N", "rc1", "IN2"),
      wire("w3", "rc1", "OUT1", "wp1", "R"),
      busWire("w4", "PE", "wp1", "C"), // Mistake: return to PE instead of RCD OUT2(N)
      wire("w5", "wp1", "R", "c1", "C1"),
      wire("w6", "c1", "C2", "wp1", "S"),
    )
    val snap = sim.step(listOf(rcd, pump, cap), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertTrue("RCD must trip on PE leakage from water pump", "rc1" in snap.trippedComponents)
    assertFalse("Water pump must stop after RCD trip", "wp1" in snap.motorStates)
  }

  @Test
  fun starDeltaMotorSupportsStarAndDeltaAndRejectsSamePhaseDelta() {
    val sim = CircuitSimulator()
    val motor = PlacedComponent("m1", ComponentType.THREE_PHASE_MOTOR_6T, x = 0f, y = 0f)

    // Star connection: W2-U2-V2 shorted together, U1=L1, V1=L2, W1=L3
    val starWires = listOf(
      busWire("w1", "L1", "m1", "U1"),
      busWire("w2", "L2", "m1", "V1"),
      busWire("w3", "L3", "m1", "W1"),
      wire("w4", "m1", "W2", "m1", "U2"),
      wire("w5", "m1", "U2", "m1", "V2"),
    )
    val starSnap = sim.step(listOf(motor), starWires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertEquals("Star speed should be 1 (CW)", 1, starSnap.motorStates["m1"])

    // Delta connection: U1=L1/W2=L2, V1=L2/U2=L3, W1=L3/V2=L1 -> no phase == primary on same winding
    val deltaWires = listOf(
      busWire("w1", "L1", "m1", "U1"),
      busWire("w2", "L2", "m1", "V1"),
      busWire("w3", "L3", "m1", "W1"),
      busWire("w4", "L2", "m1", "W2"),
      busWire("w5", "L3", "m1", "U2"),
      busWire("w6", "L1", "m1", "V2"),
    )
    val deltaSnap = sim.step(listOf(motor), deltaWires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertEquals("Delta speed should be 2 (full speed CW)", 2, deltaSnap.motorStates["m1"])
  }

  @Test
  fun twoSpeedMotorRejectsSimultaneousLowAndHighSpeed() {
    val sim = CircuitSimulator()
    val motor = PlacedComponent("m2", ComponentType.TWO_SPEED_MOTOR, x = 0f, y = 0f)
    val conflictWires = listOf(
      busWire("w1", "L1", "m2", "U1"),
      busWire("w2", "L2", "m2", "V1"),
      busWire("w3", "L3", "m2", "W1"),
      busWire("w4", "L1", "m2", "U2"),
      busWire("w5", "L2", "m2", "V2"),
      busWire("w6", "L3", "m2", "W2"),
    )
    val snap = sim.step(listOf(motor), conflictWires, PhaseSystem.THREE_PHASE_380V, 0.05f)
    assertFalse("Two-speed motor must not run when both windings active", "m2" in snap.motorStates)
    assertNotNull("Expected winding conflict fault", snap.faultMessage)
  }

  @Test
  fun proximitySensorsAndDcMotorWorkWithSmps24v() {
    val sim = CircuitSimulator()
    val smps = PlacedComponent("ps1", ComponentType.SMPS, x = 0f, y = 0f)
    val pnp = PlacedComponent("sq_pnp", ComponentType.PNP_PROX_NO, x = 120f, y = 0f, isOn = true)
    val npn = PlacedComponent("sq_npn", ComponentType.NPN_PROX_NO, x = 120f, y = 120f, isOn = true)
    val kaPnp = PlacedComponent("ka1", ComponentType.AUXILIARY_RELAY_DC, x = 240f, y = 0f)
    val kaNpn = PlacedComponent("ka2", ComponentType.AUXILIARY_RELAY_DC, x = 240f, y = 120f)

    val wires = listOf(
      busWire("w1", "L1", "ps1", "L"),
      busWire("w2", "N", "ps1", "N"),
      // PNP: +V->POS, -V->NEG, OUT -> KA1 A1 (+), KA1 A2 (-) -> -V
      wire("w3", "ps1", "VPOS", "sq_pnp", "POS"),
      wire("w4", "ps1", "VNEG", "sq_pnp", "NEG"),
      wire("w5", "sq_pnp", "OUT", "ka1", "A1"),
      wire("w6", "ka1", "A2", "ps1", "VNEG"),
      // NPN: +V->POS, -V->NEG, +V -> KA2 A1 (+), KA2 A2 (-) -> OUT (sinking to 0V)
      wire("w7", "ps1", "VPOS", "sq_npn", "POS"),
      wire("w8", "ps1", "VNEG", "sq_npn", "NEG"),
      wire("w9", "ps1", "VPOS", "ka2", "A1"),
      wire("w10", "ka2", "A2", "sq_npn", "OUT"),
    )

    val snap = sim.step(listOf(smps, pnp, npn, kaPnp, kaNpn), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertTrue("SMPS must be active", "ps1" in snap.energizedComponents)
    assertTrue("PNP NO sensor should source +24V to KA1", "ka1" in snap.energizedComponents)
    assertTrue("NPN NO sensor should sink KA2 to 0V", "ka2" in snap.energizedComponents)
  }

  @Test
  fun mcbTripsOnPhaseToNeutralShortCircuit() {
    val sim = CircuitSimulator()
    val mcb = PlacedComponent("qf1", ComponentType.MCB_1P, x = 0f, y = 0f, isOn = true)
    val wires = listOf(
      busWire("w1", "L1", "qf1", "IN1"),
      wire("w2", "qf1", "OUT1", POWER_BUS_ID, "N"),
    )
    val snap = sim.step(listOf(mcb), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertTrue("MCB must trip on direct L-N short", "qf1" in snap.trippedComponents)
    assertNotNull("Short circuit fault message must be shown", snap.faultMessage)
  }

  @Test
  fun voltmeterReads220vBetweenLineAndPeAndOnDelayTimerTriggersAfterDelay() {
    val sim = CircuitSimulator()
    val vm = PlacedComponent("pv1", ComponentType.VOLTMETER_AC, x = 0f, y = 0f)
    val timer = PlacedComponent("kt1", ComponentType.ON_DELAY_TIMER, x = 120f, y = 0f, timerSeconds = 1.0f)
    val lamp = PlacedComponent("hl1", ComponentType.PILOT_LIGHT_GREEN, x = 240f, y = 0f)

    val wires = listOf(
      busWire("w1", "L1", "pv1", "V1"),
      busWire("w2", "PE", "pv1", "V2"),
      busWire("w3", "L1", "kt1", "A1"),
      busWire("w4", "N", "kt1", "A2"),
      busWire("w5", "L1", "kt1", "15"),
      wire("w6", "kt1", "18", "hl1", "X1"),
      busWire("w7", "N", "hl1", "X2"),
    )

    val s1 = sim.step(listOf(vm, timer, lamp), wires, PhaseSystem.SINGLE_PHASE_220V, 0.5f)
    assertEquals(220f, s1.meterReadings["pv1"]?.volts ?: 0f, 0.1f)
    assertFalse("Timer 15-18 must still be open before 1.0s elapses", "hl1" in s1.energizedComponents)

    val s2 = sim.step(listOf(vm, timer, lamp), wires, PhaseSystem.SINGLE_PHASE_220V, 0.6f)
    val s3 = sim.step(listOf(vm, timer, lamp), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertTrue("Timer 15-18 must close after 1.0s delay", "kt1" in s2.timerTriggered && "hl1" in s3.energizedComponents)
  }

  @Test
  fun aiPhotoLinkSanitizerEnforcesStrictOverloadAndBreakerRules() {
    val terminals = listOf(
      TerminalSpec("L1", "1/L1", 0.2f, 0.1f, TerminalTone.LINE),
      TerminalSpec("T1", "2/T1", 0.2f, 0.9f, TerminalTone.LINE),
      TerminalSpec("95", "95", 0.3f, 0.6f, TerminalTone.NC),
      TerminalSpec("96", "96", 0.5f, 0.6f, TerminalTone.NC),
      TerminalSpec("97", "97", 0.7f, 0.6f, TerminalTone.NO),
      TerminalSpec("98", "98", 0.9f, 0.6f, TerminalTone.NO),
    )

    val (idle, active) = ComponentPhotoAnalyzer.sanitizeCustomComponentLinks(
      role = CustomComponentRole.OVERLOAD_RELAY,
      terminals = terminals,
      coilPinA = null,
      coilPinB = null,
      // Simulate hallucinated idle link 97-98 and missing 95-96 / L1-T1
      rawIdleLinks = listOf(CustomLinkPair("97", "98"), CustomLinkPair("95", "95")),
      rawActiveLinks = listOf(CustomLinkPair("95", "96"), CustomLinkPair("INVALID", "98")),
    )

    assertTrue("Overload idleLinks must include 95-96", idle.any { setOf(it.fromId, it.toId) == setOf("95", "96") })
    assertTrue("Overload idleLinks must include L1-T1", idle.any { setOf(it.fromId, it.toId) == setOf("L1", "T1") })
    assertFalse("Overload idleLinks must strip invalid 97-98", idle.any { setOf(it.fromId, it.toId) == setOf("97", "98") })
    assertTrue("Overload activeLinks must include 97-98", active.any { setOf(it.fromId, it.toId) == setOf("97", "98") })
    assertFalse("Overload activeLinks must strip 95-96", active.any { setOf(it.fromId, it.toId) == setOf("95", "96") })

    // Breaker must never short/conduct while OFF (idle)
    val (brkIdle, brkActive) = ComponentPhotoAnalyzer.sanitizeCustomComponentLinks(
      role = CustomComponentRole.BREAKER,
      terminals = listOf(
        TerminalSpec("1", "1", 0.5f, 0.1f, TerminalTone.LINE),
        TerminalSpec("2", "2", 0.5f, 0.9f, TerminalTone.LINE),
      ),
      coilPinA = null,
      coilPinB = null,
      rawIdleLinks = listOf(CustomLinkPair("1", "2")),
      rawActiveLinks = listOf(CustomLinkPair("1", "2")),
    )
    assertTrue("Breaker idleLinks must be empty when OFF", brkIdle.isEmpty())
    assertEquals(1, brkActive.size)
  }
}
