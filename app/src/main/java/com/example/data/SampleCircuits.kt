package com.example.data

import com.example.model.ComponentType
import com.example.model.POWER_BUS_ID
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.Wire

data class SampleCircuitTemplate(
  val id: String,
  val title: String,
  val subtitle: String,
  val phaseSystem: PhaseSystem,
  val components: List<PlacedComponent>,
  val wires: List<Wire>,
)

object SampleCircuits {

  val templates: List<SampleCircuitTemplate> = listOf(
    // 1. Blank 380V Workbench (matches screenshot default)
    SampleCircuitTemplate(
      id = "tpl_blank_380",
      title = "New 380V Project",
      subtitle = "Empty 3-Phase L1/L2/L3/N/PE wiring workbench",
      phaseSystem = PhaseSystem.THREE_PHASE_380V,
      components = emptyList(),
      wires = emptyList(),
    ),
    // 2. DOL 3-Phase Motor Starter with Seal-in Latch
    SampleCircuitTemplate(
      id = "tpl_dol_starter",
      title = "DOL 3-Phase Motor Starter",
      subtitle = "3P MCB + AC Contactor + Stop/Start Pushbuttons + 3-Phase Motor",
      phaseSystem = PhaseSystem.THREE_PHASE_380V,
      components = listOf(
        PlacedComponent("qf1", ComponentType.MCB_3P, x = 50f, y = 125f, label = "QF1", isOn = true),
        PlacedComponent("sb_stop", ComponentType.PUSHBUTTON_MOMENTARY_RED, x = 250f, y = 125f, label = "SB1"),
        PlacedComponent("sb_start", ComponentType.PUSHBUTTON_MOMENTARY_GREEN, x = 250f, y = 250f, label = "SB2"),
        PlacedComponent("km1", ComponentType.AC_CONTACTOR, x = 50f, y = 300f, label = "KM1"),
        PlacedComponent("m1", ComponentType.THREE_PHASE_MOTOR, x = 50f, y = 450f, label = "M1"),
        PlacedComponent("hg1", ComponentType.PILOT_LIGHT_GREEN, x = 250f, y = 450f, label = "RUN"),
      ),
      wires = listOf(
        // Power bus -> 3P MCB
        Wire("w1", POWER_BUS_ID, "L1", "qf1", "IN1", 0xFF8B4513),
        Wire("w2", POWER_BUS_ID, "L2", "qf1", "IN2", 0xFF141414),
        Wire("w3", POWER_BUS_ID, "L3", "qf1", "IN3", 0xFF6E7378),
        // 3P MCB -> AC Contactor main poles
        Wire("w4", "qf1", "OUT1", "km1", "1L1", 0xFF8B4513),
        Wire("w5", "qf1", "OUT2", "km1", "3L2", 0xFF141414),
        Wire("w6", "qf1", "OUT3", "km1", "5L3", 0xFF6E7378),
        // Contactor -> 3-Phase Motor
        Wire("w7", "km1", "2T1", "m1", "U", 0xFF8B4513),
        Wire("w8", "km1", "4T2", "m1", "V", 0xFF141414),
        Wire("w9", "km1", "6T3", "m1", "W", 0xFF6E7378),
        // Control circuit: L1 -> Stop NC -> Start NO -> KM1 A1 -> N
        Wire("w10", "qf1", "OUT1", "sb_stop", "11", 0xFFF21616),
        Wire("w11", "sb_stop", "12", "sb_start", "23", 0xFFF21616),
        Wire("w12", "sb_start", "24", "km1", "A1", 0xFFF21616),
        Wire("w13", POWER_BUS_ID, "N", "km1", "A2", 0xFF2176FF),
        // Latching seal-in contact 13NO-14NO across Start button
        Wire("w14", "sb_start", "23", "km1", "13NO", 0xFFF39C12),
        Wire("w15", "km1", "14NO", "km1", "A1", 0xFFF39C12),
        // Run pilot light
        Wire("w16", "km1", "2T1", "hg1", "X1", 0xFF28A745),
        Wire("w17", POWER_BUS_ID, "N", "hg1", "X2", 0xFF2176FF),
      ),
    ),
    // 3. Forward / Reverse Interlocked Motor Control
    SampleCircuitTemplate(
      id = "tpl_fwd_rev",
      title = "Fwd / Rev 3-Phase Starter",
      subtitle = "Drum reversing switch + 3P MCB + 3-Phase Motor (CW & CCW)",
      phaseSystem = PhaseSystem.THREE_PHASE_380V,
      components = listOf(
        PlacedComponent("qf1", ComponentType.MCB_3P, x = 50f, y = 125f, label = "QF1", isOn = true),
        PlacedComponent("qs1", ComponentType.FWD_REV_SWITCH, x = 50f, y = 275f, label = "FWD/REV", selectorPosition = 1),
        PlacedComponent("m1", ComponentType.THREE_PHASE_MOTOR, x = 50f, y = 425f, label = "M1"),
        PlacedComponent("vm1", ComponentType.VOLTMETER_AC, x = 225f, y = 125f, label = "PV"),
      ),
      wires = listOf(
        Wire("w1", POWER_BUS_ID, "L1", "qf1", "IN1", 0xFF8B4513),
        Wire("w2", POWER_BUS_ID, "L2", "qf1", "IN2", 0xFF141414),
        Wire("w3", POWER_BUS_ID, "L3", "qf1", "IN3", 0xFF6E7378),
        Wire("w4", "qf1", "OUT1", "qs1", "L1", 0xFF8B4513),
        Wire("w5", "qf1", "OUT2", "qs1", "L2", 0xFF141414),
        Wire("w6", "qf1", "OUT3", "qs1", "L3", 0xFF6E7378),
        Wire("w7", "qs1", "T1", "m1", "U", 0xFF8B4513),
        Wire("w8", "qs1", "T2", "m1", "V", 0xFF141414),
        Wire("w9", "qs1", "T3", "m1", "W", 0xFF6E7378),
        Wire("w10", "qf1", "OUT1", "vm1", "V1", 0xFFF21616),
        Wire("w11", "qf1", "OUT2", "vm1", "V2", 0xFF141414),
      ),
    ),
    // 4. 2-Way Staircase Lighting Circuit
    SampleCircuitTemplate(
      id = "tpl_two_way",
      title = "2-Way Staircase Lighting",
      subtitle = "1P MCB + Two 2-Way Switches + Incandescent Lamp (220V)",
      phaseSystem = PhaseSystem.SINGLE_PHASE_220V,
      components = listOf(
        PlacedComponent("qf1", ComponentType.MCB_1P, x = 50f, y = 125f, label = "QF1", isOn = true),
        PlacedComponent("s1", ComponentType.TWO_WAY_SWITCH, x = 50f, y = 275f, label = "S1", isOn = false),
        PlacedComponent("s2", ComponentType.TWO_WAY_SWITCH, x = 175f, y = 275f, label = "S2", isOn = false),
        PlacedComponent("el1", ComponentType.LAMP, x = 125f, y = 425f, label = "LAMP"),
      ),
      wires = listOf(
        Wire("w1", POWER_BUS_ID, "L1", "qf1", "IN1", 0xFFF21616),
        Wire("w2", "qf1", "OUT1", "s1", "L", 0xFFF21616),
        Wire("w3", "s1", "L1", "s2", "L1", 0xFFF39C12),
        Wire("w4", "s1", "L2", "s2", "L2", 0xFFF7E600),
        Wire("w5", "s2", "L", "el1", "L", 0xFFF21616),
        Wire("w6", POWER_BUS_ID, "N", "el1", "N", 0xFF2176FF),
      ),
    ),
    // 5. On-Delay Timer + Float Switch Pump Control
    SampleCircuitTemplate(
      id = "tpl_timer_pump",
      title = "Timer & Float Pump Control",
      subtitle = "Float Switch + On-Delay Timer + Modular Contactor + Lamp & Buzzer",
      phaseSystem = PhaseSystem.SINGLE_PHASE_220V,
      components = listOf(
        PlacedComponent("qf1", ComponentType.MCB_2P, x = 50f, y = 125f, label = "QF1", isOn = true),
        PlacedComponent("fs1", ComponentType.FLOAT_SWITCH, x = 175f, y = 125f, label = "FLOAT", isOn = true),
        PlacedComponent("kt1", ComponentType.ON_DELAY_TIMER, x = 50f, y = 275f, label = "KT1", timerSeconds = 3.0f),
        PlacedComponent("hg1", ComponentType.PILOT_LIGHT_GREEN, x = 200f, y = 275f, label = "PUMP"),
        PlacedComponent("ha1", ComponentType.BUZZER, x = 200f, y = 425f, label = "WAIT"),
      ),
      wires = listOf(
        Wire("w1", POWER_BUS_ID, "L1", "qf1", "IN1", 0xFFF21616),
        Wire("w2", POWER_BUS_ID, "N", "qf1", "IN2", 0xFF2176FF),
        Wire("w3", "qf1", "OUT1", "fs1", "COM", 0xFFF21616),
        Wire("w4", "fs1", "NO", "kt1", "A1", 0xFFF21616),
        Wire("w5", "qf1", "OUT2", "kt1", "A2", 0xFF2176FF),
        Wire("w6", "fs1", "NO", "kt1", "15", 0xFFF39C12),
        Wire("w7", "kt1", "18", "hg1", "X1", 0xFF28A745),
        Wire("w8", "kt1", "16", "ha1", "X1", 0xFFF7E600),
        Wire("w9", "qf1", "OUT2", "hg1", "X2", 0xFF2176FF),
        Wire("w10", "qf1", "OUT2", "ha1", "X2", 0xFF2176FF),
      ),
    ),
  )
}
