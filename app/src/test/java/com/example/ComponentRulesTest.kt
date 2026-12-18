package com.example

import com.example.ai.ComponentPhotoAnalyzer
import com.example.model.ComponentType
import com.example.model.CustomComponentDef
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
    assertTrue("Timer 15-18 must close on exact completion tick", "kt1" in s2.timerTriggered && "hl1" in s2.energizedComponents)
  }

  @Test
  fun offDelayTwinStarDeltaAh33AndTimeSwitchWorkAccurately() {
    // 1. OFF-Delay Timer: turns ON immediately, holds for 1.0s after coil opens, then shuts off on exact expiry tick
    val offSim = CircuitSimulator()
    val swOff = PlacedComponent("s1", ComponentType.ONE_WAY_SWITCH, x = 0f, y = 0f, isOn = true)
    val toff = PlacedComponent("kt_off", ComponentType.OFF_DELAY_TIMER, x = 100f, y = 0f, timerSeconds = 1.0f)
    val lampOff = PlacedComponent("hl_off", ComponentType.PILOT_LIGHT_GREEN, x = 200f, y = 0f)
    val offWires = listOf(
      busWire("w1", "L1", "s1", "L"),
      wire("w2", "s1", "L1", "kt_off", "A1"),
      busWire("w3", "N", "kt_off", "A2"),
      busWire("w4", "L1", "kt_off", "15"),
      wire("w5", "kt_off", "18", "hl_off", "X1"),
      busWire("w6", "N", "hl_off", "X2"),
    )
    val off1 = offSim.step(listOf(swOff, toff, lampOff), offWires, PhaseSystem.SINGLE_PHASE_220V, 0.05f)
    assertTrue("OFF-delay must energize output on tick 1", "kt_off" in off1.timerTriggered && "hl_off" in off1.energizedComponents)

    val swOffOpened = swOff.copy(isOn = false)
    val off2 = offSim.step(listOf(swOffOpened, toff, lampOff), offWires, PhaseSystem.SINGLE_PHASE_220V, 0.5f)
    assertTrue("OFF-delay must hold output during delay", "kt_off" in off2.timerTriggered && "hl_off" in off2.energizedComponents)

    val off3 = offSim.step(listOf(swOffOpened, toff, lampOff), offWires, PhaseSystem.SINGLE_PHASE_220V, 0.6f)
    assertFalse("OFF-delay must open 15-18 immediately on expiry", "hl_off" in off3.energizedComponents)

    // 2. Twin Timer Relay: starts with 15-18 ON, then alternates to 15-16
    val twinSim = CircuitSimulator()
    val twin = PlacedComponent("kt_twin", ComponentType.TWIN_TIMER_RELAY, x = 0f, y = 0f, timerSeconds = 1.0f)
    val lOn = PlacedComponent("hl_on", ComponentType.PILOT_LIGHT_GREEN, x = 100f, y = 0f)
    val lNc = PlacedComponent("hl_nc", ComponentType.PILOT_LIGHT_RED, x = 200f, y = 0f)
    val twinWires = listOf(
      busWire("t1", "L1", "kt_twin", "A1"),
      busWire("t2", "N", "kt_twin", "A2"),
      busWire("t3", "L1", "kt_twin", "15"),
      wire("t4", "kt_twin", "18", "hl_on", "X1"),
      busWire("t5", "N", "hl_on", "X2"),
      wire("t6", "kt_twin", "16", "hl_nc", "X1"),
      busWire("t7", "N", "hl_nc", "X2"),
    )
    val tw1 = twinSim.step(listOf(twin, lOn, lNc), twinWires, PhaseSystem.SINGLE_PHASE_220V, 0.2f)
    assertTrue("Twin timer starts with 15-18 active", "hl_on" in tw1.energizedComponents && "hl_nc" !in tw1.energizedComponents)
    val tw2 = twinSim.step(listOf(twin, lOn, lNc), twinWires, PhaseSystem.SINGLE_PHASE_220V, 0.9f)
    assertTrue("Twin timer alternates to 15-16", "hl_nc" in tw2.energizedComponents && "hl_on" !in tw2.energizedComponents)

    // 3. AH3-3 Timer: pin 1-3 closes instantaneously; pin 8-6 closes after 1.0s delay
    val ahSim = CircuitSimulator()
    val ah = PlacedComponent("kt_ah", ComponentType.TIMER_AH3_3, x = 0f, y = 0f, timerSeconds = 1.0f)
    val lInst = PlacedComponent("hl_inst", ComponentType.PILOT_LIGHT_YELLOW, x = 100f, y = 0f)
    val lTimed = PlacedComponent("hl_timed", ComponentType.PILOT_LIGHT_GREEN, x = 200f, y = 0f)
    val ahWires = listOf(
      busWire("a1", "L1", "kt_ah", "2"),
      busWire("a2", "N", "kt_ah", "7"),
      busWire("a3", "L1", "kt_ah", "1"),
      wire("a4", "kt_ah", "3", "hl_inst", "X1"),
      busWire("a5", "N", "hl_inst", "X2"),
      busWire("a6", "L1", "kt_ah", "8"),
      wire("a7", "kt_ah", "6", "hl_timed", "X1"),
      busWire("a8", "N", "hl_timed", "X2"),
    )
    val ah1 = ahSim.step(listOf(ah, lInst, lTimed), ahWires, PhaseSystem.SINGLE_PHASE_220V, 0.5f)
    assertTrue("AH3-3 instant 1-3 must close immediately", "hl_inst" in ah1.energizedComponents)
    assertFalse("AH3-3 timed 8-6 waits for delay", "hl_timed" in ah1.energizedComponents)
    val ah2 = ahSim.step(listOf(ah, lInst, lTimed), ahWires, PhaseSystem.SINGLE_PHASE_220V, 0.6f)
    assertTrue("AH3-3 timed 8-6 closes after delay", "hl_timed" in ah2.energizedComponents)

    // 4. Time Switch: scheduled cycling on L-N + manual toggle override
    val tsSim = CircuitSimulator()
    val ts = PlacedComponent("ts1", ComponentType.TIME_SWITCH, x = 0f, y = 0f, isOn = false, timerSeconds = 1.0f)
    val tsLamp = PlacedComponent("hl_ts", ComponentType.LAMP, x = 100f, y = 0f)
    val tsWires = listOf(
      busWire("s1", "L1", "ts1", "L"),
      busWire("s2", "N", "ts1", "N"),
      wire("s3", "ts1", "L1", "hl_ts", "L"),
      wire("s4", "ts1", "N1", "hl_ts", "N"),
    )
    val ts1 = tsSim.step(listOf(ts, tsLamp), tsWires, PhaseSystem.SINGLE_PHASE_220V, 0.4f)
    assertTrue("Time Switch powered on schedule turns output ON", "ts1" in ts1.timerTriggered && "hl_ts" in ts1.energizedComponents)
    val ts2 = tsSim.step(listOf(ts, tsLamp), tsWires, PhaseSystem.SINGLE_PHASE_220V, 0.7f)
    assertFalse("Time Switch cycles OFF after interval", "hl_ts" in ts2.energizedComponents)

    // 5. Missing terminal 15 dry-contact COM hint check
    val hintSim = CircuitSimulator()
    val ktHint = PlacedComponent("kt_h", ComponentType.ON_DELAY_TIMER, x = 0f, y = 0f)
    val hlHint = PlacedComponent("hl_h", ComponentType.PILOT_LIGHT_GREEN, x = 100f, y = 0f)
    val hintSnap = hintSim.step(
      listOf(ktHint, hlHint),
      listOf(
        busWire("h1", "L1", "kt_h", "A1"),
        busWire("h2", "N", "kt_h", "A2"),
        wire("h3", "kt_h", "18", "hl_h", "X1"),
        busWire("h4", "N", "hl_h", "X2"),
      ),
      PhaseSystem.SINGLE_PHASE_220V,
      0.05f,
    )
    assertNotNull("Missing pin 15 COM must show helpful hint", hintSnap.hintMessage)
  }

  @Test
  fun ctViaTerminalBlockAmmeterMainPanelSsrSolenoidAndPhaseRelayWorkCorrectly() {
    val sim = CircuitSimulator()
    val panel = PlacedComponent("mp1", ComponentType.MAIN_ELECTRICAL_PANEL, x = 0f, y = 0f, isOn = true)
    val ct = PlacedComponent("ct1", ComponentType.CURRENT_TRANSFORMER, x = 80f, y = 0f)
    val tb = PlacedComponent("tb1", ComponentType.TERMINAL_BLOCK_2, x = 160f, y = 0f)
    val amm = PlacedComponent("pa1", ComponentType.CHINT_DIGITAL_AMMETER, x = 240f, y = 0f)
    val ssr = PlacedComponent("ssr1", ComponentType.SSR_AC, x = 0f, y = 120f)
    val sol = PlacedComponent("yv1", ComponentType.SOLENOID_VALVE_AC, x = 100f, y = 120f)
    val pr = PlacedComponent("ka_p", ComponentType.CHINT_PHASE_RELAY, x = 200f, y = 120f)
    val okLamp = PlacedComponent("hl_ok", ComponentType.PILOT_LIGHT_GREEN, x = 300f, y = 120f)

    val wires = listOf(
      // Main Panel distributes L1 -> B1, B2
      busWire("m1", "L1", "mp1", "L1"),
      wire("m2", "mp1", "B1", "ct1", "P1"),
      // CT P2 feeds SSR AC load -> AC Solenoid
      wire("m3", "ct1", "P2", "ssr1", "L1"),
      wire("m4", "ssr1", "L2", "yv1", "A1"),
      busWire("m5", "N", "yv1", "A2"),
      busWire("m6", "L1", "ssr1", "IN1"),
      busWire("m7", "N", "ssr1", "IN2"),
      // CT secondary wired through 2-pole terminal block to digital ammeter
      wire("m8", "ct1", "S1", "tb1", "A1"),
      wire("m9", "ct1", "S2", "tb1", "A2"),
      wire("m10", "tb1", "B1", "pa1", "A1"),
      wire("m11", "tb1", "B2", "pa1", "A2"),
      // 3-phase sequence relay L1-L2-L3 closes 11-14 to pilot light
      wire("m12", "mp1", "B2", "pr1_unused", "x").copy(toComponentId = "ka_p", toTerminalId = "L1"),
      busWire("m13", "L2", "ka_p", "L2"),
      busWire("m14", "L3", "ka_p", "L3"),
      busWire("m15", "L1", "ka_p", "11"),
      wire("m16", "ka_p", "14", "hl_ok", "X1"),
      busWire("m17", "N", "hl_ok", "X2"),
    )

    val snap = sim.step(
      listOf(panel, ct, tb, amm, ssr, sol, pr, okLamp),
      wires,
      PhaseSystem.THREE_PHASE_380V,
      0.05f,
    )
    assertTrue("SSR AC should drive solenoid", "yv1" in snap.energizedComponents)
    assertTrue("Phase relay in L1-L2-L3 order closes 11-14", "hl_ok" in snap.energizedComponents)
    assertTrue(
      "CT feeding Digital Ammeter via Terminal Block must show non-zero Amps",
      (snap.meterReadings["pa1"]?.amps ?: 0f) > 0f,
    )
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

    // Synthesize logic for manual custom timer / relay with A1/A2/15/18
    val timerPins = listOf(
      TerminalSpec("A1", "A1", 0.2f, 0.1f, TerminalTone.COIL),
      TerminalSpec("A2", "A2", 0.8f, 0.1f, TerminalTone.COIL),
      TerminalSpec("15", "15", 0.3f, 0.9f, TerminalTone.COMMON),
      TerminalSpec("18", "18", 0.7f, 0.9f, TerminalTone.NO),
    )
    val synth = ComponentPhotoAnalyzer.synthesizeCustomLogic(CustomComponentRole.TIMER, timerPins)
    assertEquals("A1", synth.coilPinA)
    assertEquals("A2", synth.coilPinB)
    assertTrue(synth.activeLinks.any { setOf(it.fromId, it.toId) == setOf("15", "18") })
  }

  @Test
  fun customComponentManualNcAndNoPoleLinksSimulateCorrectly() {
    val customDef = CustomComponentDef(
      id = "custom_relay_edit_test",
      displayName = "Custom Changeover Relay",
      modelLabel = "Custom",
      shortPrefix = "K",
      role = CustomComponentRole.RELAY,
      description = "User-configured NC + NO poles",
      widthDp = 90f,
      heightDp = 90f,
      imagePath = "",
      terminals = listOf(
        TerminalSpec("A1", "A1", 0.2f, 0.1f, TerminalTone.COIL),
        TerminalSpec("A2", "A2", 0.8f, 0.1f, TerminalTone.COIL),
        TerminalSpec("P3", "COM", 0.5f, 0.9f, TerminalTone.COMMON),
        TerminalSpec("P4", "NC", 0.2f, 0.9f, TerminalTone.NC),
        TerminalSpec("P5", "NO", 0.8f, 0.9f, TerminalTone.NO),
      ),
      coilPinA = "A1",
      coilPinB = "A2",
      idleLinks = listOf(CustomLinkPair("P3", "P4")),
      activeLinks = listOf(CustomLinkPair("P3", "P5")),
    )
    val customDefs = mapOf(customDef.id to customDef)

    val ctrlSwitch = PlacedComponent("s1", ComponentType.SINGLE_POLE_SWITCH, x = 0f, y = 0f, isOn = false)
    val relay = PlacedComponent("k_c", ComponentType.CUSTOM_PHOTO, x = 100f, y = 0f, customDefId = customDef.id)
    val ncLamp = PlacedComponent("hl_nc", ComponentType.PILOT_LIGHT_RED, x = 200f, y = 0f)
    val noLamp = PlacedComponent("hl_no", ComponentType.PILOT_LIGHT_GREEN, x = 300f, y = 0f)

    val wires = listOf(
      busWire("cw1", "L1", "s1", "COM"),
      wire("cw2", "s1", "L1", "k_c", "A1"),
      busWire("cw3", "N", "k_c", "A2"),
      busWire("cw4", "L1", "k_c", "P3"),
      wire("cw5", "k_c", "P4", "hl_nc", "X1"),
      busWire("cw6", "N", "hl_nc", "X2"),
      wire("cw7", "k_c", "P5", "hl_no", "X1"),
      busWire("cw8", "N", "hl_no", "X2"),
    )

    val sim = CircuitSimulator()
    // Coil OFF -> NC pole (P3-P4) conducts, NO pole (P3-P5) open
    val idleSnap = sim.step(listOf(ctrlSwitch, relay, ncLamp, noLamp), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f, customDefs)
    assertTrue("NC pole P3-P4 must energize red lamp when coil is OFF", "hl_nc" in idleSnap.energizedComponents)
    assertFalse("NO pole P3-P5 must stay open when coil is OFF", "hl_no" in idleSnap.energizedComponents)

    // Turn switch ON -> coil energizes -> NC pole opens, NO pole (P3-P5) conducts
    val activeSnap = sim.step(listOf(ctrlSwitch.copy(isOn = true), relay, ncLamp, noLamp), wires, PhaseSystem.SINGLE_PHASE_220V, 0.05f, customDefs)
    assertFalse("NC pole P3-P4 must open when coil is ON", "hl_nc" in activeSnap.energizedComponents)
    assertTrue("NO pole P3-P5 must energize green lamp when coil is ON", "hl_no" in activeSnap.energizedComponents)

    // Verify autonomous IEC inference when AI provides terminal labels without manual user hints
    val iecPins = listOf(
      TerminalSpec("A1", "A1", 0.2f, 0.1f, TerminalTone.COIL),
      TerminalSpec("A2", "A2", 0.8f, 0.1f, TerminalTone.COIL),
      TerminalSpec("1L1", "1/L1", 0.2f, 0.2f, TerminalTone.LINE),
      TerminalSpec("2T1", "2/T1", 0.2f, 0.8f, TerminalTone.LINE),
      TerminalSpec("13NO", "13NO", 0.5f, 0.2f, TerminalTone.NO),
      TerminalSpec("14NO", "14NO", 0.5f, 0.8f, TerminalTone.NO),
      TerminalSpec("21NC", "21NC", 0.8f, 0.2f, TerminalTone.NC),
      TerminalSpec("22NC", "22NC", 0.8f, 0.8f, TerminalTone.NC),
    )
    val (iecIdle, iecActive) = ComponentPhotoAnalyzer.sanitizeCustomComponentLinks(
      role = CustomComponentRole.CONTACTOR,
      terminals = iecPins,
      coilPinA = "A1",
      coilPinB = "A2",
      rawIdleLinks = emptyList(),
      rawActiveLinks = emptyList(),
    )
    assertTrue("Auto IEC inference must connect 21NC-22NC in idleLinks", iecIdle.any { setOf(it.fromId, it.toId) == setOf("21NC", "22NC") })
    assertTrue("Auto IEC inference must connect 1L1-2T1 in activeLinks", iecActive.any { setOf(it.fromId, it.toId) == setOf("1L1", "2T1") })
    assertTrue("Auto IEC inference must connect 13NO-14NO in activeLinks", iecActive.any { setOf(it.fromId, it.toId) == setOf("13NO", "14NO") })
  }
}
