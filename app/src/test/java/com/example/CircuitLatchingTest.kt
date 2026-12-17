package com.example

import com.example.model.ComponentType
import com.example.model.POWER_BUS_ID
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.Wire
import com.example.simulation.CircuitSimulator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircuitLatchingTest {

  @Test
  fun dolContactorSelfHoldsAfterMomentaryStartReleaseAndStopsOnStop() {
    val simulator = CircuitSimulator()

    val mcb = PlacedComponent("qf1", ComponentType.MCB_3P, x = 0f, y = 100f, isOn = true)
    val km = PlacedComponent("km1", ComponentType.CHINT_NXC_65, x = 0f, y = 240f)
    val motor = PlacedComponent("m1", ComponentType.THREE_PHASE_MOTOR, x = 0f, y = 420f)
    val sbStop = PlacedComponent("sb1", ComponentType.PUSHBUTTON_MOMENTARY_RED, x = 220f, y = 200f)
    val sbStart = PlacedComponent("sb2", ComponentType.PUSHBUTTON_MOMENTARY_GREEN, x = 220f, y = 320f)

    val wires = listOf(
      Wire("w1", POWER_BUS_ID, "L1", "qf1", "IN1", 0xFF8B4513),
      Wire("w2", POWER_BUS_ID, "L2", "qf1", "IN2", 0xFF141414),
      Wire("w3", POWER_BUS_ID, "L3", "qf1", "IN3", 0xFF6E7378),
      Wire("w4", "qf1", "OUT1", "km1", "1L1", 0xFF8B4513),
      Wire("w5", "qf1", "OUT2", "km1", "3L2", 0xFF141414),
      Wire("w6", "qf1", "OUT3", "km1", "5L3", 0xFF6E7378),
      Wire("w7", "km1", "2T1", "m1", "U", 0xFF8B4513),
      Wire("w8", "km1", "4T2", "m1", "V", 0xFF141414),
      Wire("w9", "km1", "6T3", "m1", "W", 0xFF6E7378),
      // Neutral to A1
      Wire("w10", POWER_BUS_ID, "N", "km1", "A1", 0xFF2176FF),
      // L3 -> Stop(11-12) -> Start(24) & Holding(14NO)
      Wire("w11", POWER_BUS_ID, "L3", "sb1", "11", 0xFFF21616),
      Wire("w12", "sb1", "12", "sb2", "24", 0xFFF21616),
      Wire("w13", "sb2", "24", "km1", "14NO", 0xFFF21616),
      // Start(23) -> A2 and Holding(13NO) -> A2
      Wire("w14", "sb2", "23", "km1", "A2", 0xFFF21616),
      Wire("w15", "km1", "13NO", "km1", "A2", 0xFFF21616),
    )

    // 1. Initial idle state: KM1 off, motor off
    val snapIdle = simulator.step(listOf(mcb, km, motor, sbStop, sbStart), wires, PhaseSystem.THREE_PHASE_380V, 0.06f)
    assertFalse("km1 should start de-energized", "km1" in snapIdle.energizedComponents)
    assertFalse("m1 should start stopped", "m1" in snapIdle.motorStates)

    // 2. Press momentary Start SB2
    val snapPressed = simulator.step(
      listOf(mcb, km, motor, sbStop, sbStart.copy(isPressed = true)),
      wires,
      PhaseSystem.THREE_PHASE_380V,
      0.06f,
    )
    assertTrue("km1 should energize when Start is pressed", "km1" in snapPressed.energizedComponents)
    assertTrue("m1 should run when Start is pressed", (snapPressed.motorStates["m1"] ?: 0) != 0)

    // 3. Release momentary Start SB2 — contactor MUST stay latched via 13NO-14NO
    val snapHeld = simulator.step(
      listOf(mcb, km, motor, sbStop, sbStart.copy(isPressed = false)),
      wires,
      PhaseSystem.THREE_PHASE_380V,
      0.06f,
    )
    assertTrue("km1 must stay latched after releasing momentary Start", "km1" in snapHeld.energizedComponents)
    assertTrue("m1 must keep running after releasing momentary Start", (snapHeld.motorStates["m1"] ?: 0) != 0)

    // 4. Press momentary Stop SB1 — breaks coil path, contactor drops out
    val snapStopped = simulator.step(
      listOf(mcb, km, motor, sbStop.copy(isPressed = true), sbStart.copy(isPressed = false)),
      wires,
      PhaseSystem.THREE_PHASE_380V,
      0.06f,
    )
    assertFalse("km1 must drop out when Stop is pressed", "km1" in snapStopped.energizedComponents)
    assertFalse("m1 must stop when Stop is pressed", "m1" in snapStopped.motorStates)

    // 5. Release Stop SB1 — stays OFF until Start is pressed again
    val snapAfterStop = simulator.step(
      listOf(mcb, km, motor, sbStop.copy(isPressed = false), sbStart.copy(isPressed = false)),
      wires,
      PhaseSystem.THREE_PHASE_380V,
      0.06f,
    )
    assertFalse("km1 must stay off after Stop is released", "km1" in snapAfterStop.energizedComponents)
  }
}
