package com.example.simulation

import com.example.model.ComponentType
import com.example.model.CustomComponentDef
import com.example.model.CustomComponentRole
import com.example.model.MeterReading
import com.example.model.NodePotential
import com.example.model.POWER_BUS_ID
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.PotentialSource
import com.example.model.SimulationSnapshot
import com.example.model.Wire
import com.example.model.resolvedDef
import kotlin.math.abs

class CircuitSimulator {

  private val timerElapsed = mutableMapOf<String, Float>()
  private val timerOffHoldRemaining = mutableMapOf<String, Float>()
  private val twinPhaseState = mutableMapOf<String, Boolean>()
  private val kwhTotals = mutableMapOf<String, Double>()
  private val trippedByShort = mutableSetOf<String>()
  private val lastEnergizedCoils = mutableSetOf<String>()
  private val lastSmpsActive = mutableSetOf<String>()
  private val lastTransformerActive = mutableSetOf<String>()
  private val lastActiveSensors = mutableSetOf<String>()

  fun reset() {
    timerElapsed.clear()
    timerOffHoldRemaining.clear()
    twinPhaseState.clear()
    trippedByShort.clear()
    lastEnergizedCoils.clear()
    lastSmpsActive.clear()
    lastTransformerActive.clear()
    lastActiveSensors.clear()
  }

  fun clearTrip(componentId: String) {
    trippedByShort.remove(componentId)
  }

  fun step(
    components: List<PlacedComponent>,
    wires: List<Wire>,
    phaseSystem: PhaseSystem,
    dtSeconds: Float,
    customDefs: Map<String, CustomComponentDef> = emptyMap(),
  ): SimulationSnapshot {
    // 1. Build persistent wire adjacency graph
    val wireAdj = mutableMapOf<String, MutableSet<String>>()
    fun addEdge(adj: MutableMap<String, MutableSet<String>>, a: String, b: String) {
      adj.getOrPut(a) { mutableSetOf() }.add(b)
      adj.getOrPut(b) { mutableSetOf() }.add(a)
    }

    for (w in wires) {
      val a = nodeKey(w.fromComponentId, w.fromTerminalId)
      val b = nodeKey(w.toComponentId, w.toTerminalId)
      addEdge(wireAdj, a, b)
    }

    // Seed iterative coil/source/sensor state from previous tick so latching NO contacts & sensors resolve cleanly
    val energizedCoils = lastEnergizedCoils.toMutableSet()
    val timerTriggered = mutableSetOf<String>()
    val timerProgress = mutableMapOf<String, Float>()
    val smpsActive = lastSmpsActive.toMutableSet()
    val transformerActive = lastTransformerActive.toMutableSet()
    val activeSensors = lastActiveSensors.toMutableSet()

    var nodePotentials = mapOf<String, NodePotential>()
    var activeAdj = mutableMapOf<String, MutableSet<String>>()
    var faultMessage: String? = null
    var hintMessage: String? = null

    val acPhases = setOf(PotentialSource.L1, PotentialSource.L2, PotentialSource.L3)
    val loadComponentsForLeakage = setOf(
      ComponentType.PILOT_LIGHT_GREEN,
      ComponentType.PILOT_LIGHT_RED,
      ComponentType.PILOT_LIGHT_YELLOW,
      ComponentType.CHINT_ILLUMINATED_PB,
      ComponentType.BUZZER,
      ComponentType.LAMP,
      ComponentType.FLUORESCENT_LAMP,
      ComponentType.SOLENOID_VALVE_AC,
      ComponentType.AC_CONTACTOR,
      ComponentType.AC_CONTACTOR_AUX,
      ComponentType.CHINT_NXC_65,
      ComponentType.CHINT_NXC_100,
      ComponentType.CHINT_NC2_150,
      ComponentType.MODULAR_AC_CONTACTOR,
      ComponentType.AUXILIARY_RELAY_AC,
      ComponentType.RELAY_8PIN,
      ComponentType.ON_DELAY_TIMER,
      ComponentType.OFF_DELAY_TIMER,
      ComponentType.TWIN_TIMER_RELAY,
      ComponentType.TIMER_AH3_3,
      ComponentType.CHINT_STAR_DELTA_TIMER,
      ComponentType.LEVEL_CTRL_RELAY,
      ComponentType.WATER_PUMP,
      ComponentType.TIME_SWITCH,
      ComponentType.SMPS,
      ComponentType.CONTROL_TRANSFORMER,
    )

    // Multi-pass fixed-point evaluation (resolves latching, interlocking, cascades, sensors, phase-loss trips)
    val maxPasses = 12
    fun solvePasses(updateTimersDuringPass: Boolean) {
      for (pass in 0 until maxPasses) {
        val prevCoils = energizedCoils.toSet()
        val prevSmps = smpsActive.toSet()
        val prevXfmr = transformerActive.toSet()
        val prevSensors = activeSensors.toSet()
        val prevTriggered = timerTriggered.toSet()

      val adj = mutableMapOf<String, MutableSet<String>>()
      wireAdj.forEach { (k, v) -> adj[k] = v.toMutableSet() }

      // Add internal conductive edges for each component
      for (comp in components) {
        val isTripped = comp.id in trippedByShort
        val coilHot = comp.id in energizedCoils
        val tTriggered = comp.id in timerTriggered
        val sensorPowered = comp.id in activeSensors
        val edges = getInternalConductiveEdges(
          comp = comp,
          coilEnergized = coilHot,
          timerTriggered = tTriggered,
          isTripped = isTripped,
          sensorPowered = sensorPowered,
          customDefs = customDefs,
        )
        for ((t1, t2) in edges) {
          addEdge(adj, nodeKey(comp.id, t1), nodeKey(comp.id, t2))
        }
      }

      // Flood-fill potentials from POWER_BUS and active secondary sources (SMPS / Control Transformer)
      val potentials = mutableMapOf<String, NodePotential>()
      val seedNodes = mutableListOf<Pair<String, NodePotential>>()

      seedNodes += nodeKey(POWER_BUS_ID, "L1") to NodePotential(PotentialSource.L1, "220V")
      if (phaseSystem == PhaseSystem.THREE_PHASE_380V) {
        seedNodes += nodeKey(POWER_BUS_ID, "L2") to NodePotential(PotentialSource.L2, "220V")
        seedNodes += nodeKey(POWER_BUS_ID, "L3") to NodePotential(PotentialSource.L3, "220V")
      }
      seedNodes += nodeKey(POWER_BUS_ID, "N") to NodePotential(PotentialSource.NEUTRAL, "0V")
      seedNodes += nodeKey(POWER_BUS_ID, "PE") to NodePotential(PotentialSource.PE, "0V")

      for (id in smpsActive) {
        seedNodes += nodeKey(id, "VPOS") to NodePotential(PotentialSource.DC_POS_24V, "+24V")
        seedNodes += nodeKey(id, "VNEG") to NodePotential(PotentialSource.DC_NEG_0V, "0V")
      }
      for (id in transformerActive) {
        seedNodes += nodeKey(id, "S24") to NodePotential(PotentialSource.AC_24V, "24V~")
        seedNodes += nodeKey(id, "S0") to NodePotential(PotentialSource.NEUTRAL, "0V")
      }

      var shortDetected = false
      var shortReason: String? = null

      val queue = ArrayDeque<Pair<String, NodePotential>>()
      for ((seed, pot) in seedNodes) {
        val existing = potentials[seed]
        if (existing != null && isConflictingShort(existing.source, pot.source)) {
          shortDetected = true
          shortReason = "SHORT CIRCUIT: ${existing.source.name} shorted to ${pot.source.name}"
          break
        }
        potentials[seed] = pot
        queue.add(seed to pot)
      }

      while (queue.isNotEmpty() && !shortDetected) {
        val (curr, pot) = queue.removeFirst()
        val neighbors = adj[curr] ?: continue
        for (next in neighbors) {
          val existing = potentials[next]
          if (existing == null) {
            potentials[next] = pot
            queue.add(next to pot)
          } else if (isConflictingShort(existing.source, pot.source)) {
            shortDetected = true
            shortReason = "SHORT CIRCUIT: ${existing.source.name} connected directly to ${pot.source.name}!"
            break
          }
        }
      }

      nodePotentials = potentials
      activeAdj = adj

      if (shortDetected) {
        faultMessage = shortReason
        // Prefer tripping the most downstream energized breaker/RCD/fuse for selective coordination
        val activeBreaker = components.lastOrNull {
          it.id !in trippedByShort && it.isOn && isProtectiveBreaker(it, customDefs) && hasAnyPotentials(it, potentials)
        } ?: components.lastOrNull {
          it.id !in trippedByShort && it.isOn && isProtectiveBreaker(it, customDefs)
        }
        if (activeBreaker != null) {
          trippedByShort.add(activeBreaker.id)
          energizedCoils.clear()
          activeSensors.clear()
          continue // Re-solve immediately after tripping!
        } else {
          energizedCoils.clear()
          smpsActive.clear()
          transformerActive.clear()
          activeSensors.clear()
          break
        }
      }

      // Check Motor Protection Relay (NJB1-X2) automatic phase-loss / duplicate-phase trip when supply is energized
      var mprTrippedNow = false
      for (comp in components) {
        if (comp.type == ComponentType.MOTOR_PROT_RELAY && comp.id !in trippedByShort && !comp.isOn) {
          val l1 = nodePotentials[nodeKey(comp.id, "L1")]?.source
          val l2 = nodePotentials[nodeKey(comp.id, "L2")]?.source
          val l3 = nodePotentials[nodeKey(comp.id, "L3")]?.source
          val hotCount = listOf(l1, l2, l3).count { it in acPhases }
          if (hotCount > 0 && threePhaseDirection(l1, l2, l3) == 0) {
            trippedByShort.add(comp.id)
            faultMessage = "${comp.label} PHASE-LOSS TRIP: Supply requires 3 distinct phases (L1, L2, L3)."
            mprTrippedNow = true
          }
        }
      }
      if (mprTrippedNow) {
        energizedCoils.clear()
        continue
      }

      // Check Earth Leakage faults (AC Hot wired to return via PE instead of Neutral N)
      var earthLeakageTrippedNow = false
      var earthLeakageLabel: String? = null
      for (comp in components) {
        if (comp.type !in loadComponentsForLeakage) continue
        val pairs = when (comp.type) {
          ComponentType.RELAY_8PIN, ComponentType.TIMER_AH3_3 -> listOf("2" to "7")
          ComponentType.PILOT_LIGHT_GREEN, ComponentType.PILOT_LIGHT_RED,
          ComponentType.PILOT_LIGHT_YELLOW, ComponentType.CHINT_ILLUMINATED_PB,
          ComponentType.BUZZER, -> listOf("X1" to "X2")
          ComponentType.LAMP, ComponentType.FLUORESCENT_LAMP,
          ComponentType.SMPS, ComponentType.TIME_SWITCH -> listOf("L" to "N")
          ComponentType.WATER_PUMP -> listOf("R" to "C")
          ComponentType.CONTROL_TRANSFORMER -> listOf("P0" to "P220", "P0" to "P380")
          else -> listOf("A1" to "A2")
        }
        val leaksToPe = pairs.any { (a, b) ->
          val sa = nodePotentials[nodeKey(comp.id, a)]?.source
          val sb = nodePotentials[nodeKey(comp.id, b)]?.source
          (sa in acPhases && sb == PotentialSource.PE) || (sb in acPhases && sa == PotentialSource.PE)
        }
        if (leaksToPe) {
          earthLeakageLabel = comp.label
          break
        }
      }
      if (earthLeakageLabel != null) {
        val rcdOrGfci = components.lastOrNull {
          it.id !in trippedByShort && it.isOn && isEarthFaultProtectiveDevice(it.type) && hasAnyPotentials(it, potentials)
        }
        if (rcdOrGfci != null) {
          trippedByShort.add(rcdOrGfci.id)
          faultMessage = "${rcdOrGfci.label} EARTH LEAKAGE TRIP: $earthLeakageLabel return connected to PE instead of N!"
          energizedCoils.clear()
          smpsActive.clear()
          transformerActive.clear()
          activeSensors.clear()
          earthLeakageTrippedNow = true
        } else {
          faultMessage = "EARTH LEAKAGE FAULT: $earthLeakageLabel return connected to PE instead of Neutral (N)!"
        }
      }
      if (earthLeakageTrippedNow) {
        continue
      }

      // Evaluate coils, SMPS, control transformers, and 3-wire proximity sensors
      energizedCoils.clear()
      smpsActive.clear()
      transformerActive.clear()
      activeSensors.clear()

      for (comp in components) {
        when (comp.type) {
          ComponentType.AC_CONTACTOR,
          ComponentType.AC_CONTACTOR_AUX,
          ComponentType.CHINT_NXC_65,
          ComponentType.CHINT_NXC_100,
          ComponentType.CHINT_NC2_150,
          ComponentType.MODULAR_AC_CONTACTOR,
          ComponentType.AUXILIARY_RELAY_AC,
          ComponentType.ON_DELAY_TIMER,
          ComponentType.OFF_DELAY_TIMER,
          ComponentType.TWIN_TIMER_RELAY,
          ComponentType.CHINT_STAR_DELTA_TIMER,
          ComponentType.LEVEL_CTRL_RELAY -> {
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "A1")],
              nodePotentials[nodeKey(comp.id, "A2")],
              phaseSystem,
            )
            if (v >= 110f || v == 24f) {
              energizedCoils.add(comp.id)
            }
          }
          ComponentType.RELAY_8PIN,
          ComponentType.TIMER_AH3_3 -> {
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "2")],
              nodePotentials[nodeKey(comp.id, "7")],
              phaseSystem,
            )
            if (v >= 110f || v == 24f) {
              energizedCoils.add(comp.id)
            }
          }
          ComponentType.CHINT_PHASE_RELAY -> {
            val l1 = nodePotentials[nodeKey(comp.id, "L1")]?.source
            val l2 = nodePotentials[nodeKey(comp.id, "L2")]?.source
            val l3 = nodePotentials[nodeKey(comp.id, "L3")]?.source
            if (threePhaseDirection(l1, l2, l3) == 1) {
              energizedCoils.add(comp.id)
            }
          }
          ComponentType.AUXILIARY_RELAY_DC -> {
            val p1 = nodePotentials[nodeKey(comp.id, "A1")]?.source
            val p2 = nodePotentials[nodeKey(comp.id, "A2")]?.source
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "A1")],
              nodePotentials[nodeKey(comp.id, "A2")],
              phaseSystem,
            )
            if (p1 == PotentialSource.DC_POS_24V && p2 == PotentialSource.DC_NEG_0V) {
              energizedCoils.add(comp.id)
            } else if (v >= 100f) {
              faultMessage = "${comp.label} OVERVOLTAGE: DC Relay rated 24V DC, not ${v.toInt()}V AC!"
            } else if (p1 == PotentialSource.DC_NEG_0V && p2 == PotentialSource.DC_POS_24V && hintMessage == null) {
              hintMessage = "${comp.label}: Reverse DC polarity — connect +24V to A1(+) and 0V to A2(-)."
            }
          }
          ComponentType.SSR_AC -> {
            val p1 = nodePotentials[nodeKey(comp.id, "IN1")]?.source
            val p2 = nodePotentials[nodeKey(comp.id, "IN2")]?.source
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "IN1")],
              nodePotentials[nodeKey(comp.id, "IN2")],
              phaseSystem,
            )
            if (v >= 12f || (p1 == PotentialSource.DC_POS_24V && p2 == PotentialSource.DC_NEG_0V)) {
              energizedCoils.add(comp.id)
            }
          }
          ComponentType.SSR_DC,
          ComponentType.THREE_PHASE_SSR -> {
            val p1 = nodePotentials[nodeKey(comp.id, "IN1")]?.source
            val p2 = nodePotentials[nodeKey(comp.id, "IN2")]?.source
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "IN1")],
              nodePotentials[nodeKey(comp.id, "IN2")],
              phaseSystem,
            )
            if (p1 == PotentialSource.DC_POS_24V && p2 == PotentialSource.DC_NEG_0V) {
              energizedCoils.add(comp.id)
            } else if (v >= 100f) {
              faultMessage = "${comp.label} INPUT OVERVOLTAGE: DC-input SSR requires 3-32V DC on +/- (received ${v.toInt()}V AC)!"
            } else if (p1 == PotentialSource.DC_NEG_0V && p2 == PotentialSource.DC_POS_24V && hintMessage == null) {
              hintMessage = "${comp.label}: Reverse input polarity — connect +24V to (+) and 0V to (-)."
            }
          }
          ComponentType.SMPS -> {
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "L")],
              nodePotentials[nodeKey(comp.id, "N")],
              phaseSystem,
            )
            if (v >= 100f) smpsActive.add(comp.id)
          }
          ComponentType.TIME_SWITCH -> {
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "L")],
              nodePotentials[nodeKey(comp.id, "N")],
              phaseSystem,
            )
            if (v >= 100f) energizedCoils.add(comp.id)
          }
          ComponentType.CONTROL_TRANSFORMER -> {
            val v220 = voltageBetween(
              nodePotentials[nodeKey(comp.id, "P0")],
              nodePotentials[nodeKey(comp.id, "P220")],
              phaseSystem,
            )
            val v380 = voltageBetween(
              nodePotentials[nodeKey(comp.id, "P0")],
              nodePotentials[nodeKey(comp.id, "P380")],
              phaseSystem,
            )
            when {
              v220 >= 300f -> {
                faultMessage = "${comp.label} OVERVOLTAGE: 380V applied to 220V primary winding (use 0 & 380 for 380V)!"
              }
              v380 >= 300f || v220 in 170f..265f -> {
                transformerActive.add(comp.id)
              }
              v380 in 170f..265f -> {
                transformerActive.add(comp.id)
                if (hintMessage == null) {
                  hintMessage = "${comp.label}: 220V connected to 380V tap; connect 0 & 220 for full 24V output."
                }
              }
            }
          }
          ComponentType.NPN_PROX_NO,
          ComponentType.NPN_PROX_NC,
          ComponentType.PNP_PROX_NO,
          ComponentType.PNP_PROX_NC -> {
            val pos = nodePotentials[nodeKey(comp.id, "POS")]?.source
            val neg = nodePotentials[nodeKey(comp.id, "NEG")]?.source
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "POS")],
              nodePotentials[nodeKey(comp.id, "NEG")],
              phaseSystem,
            )
            if (pos == PotentialSource.DC_POS_24V && neg == PotentialSource.DC_NEG_0V) {
              activeSensors.add(comp.id)
            } else if (v >= 100f) {
              faultMessage = "${comp.label} OVERVOLTAGE: 3-wire sensors require 24V DC (+24V / 0V) from SMPS!"
            }
          }
          ComponentType.CUSTOM_PHOTO -> {
            val def = comp.resolvedDef(customDefs)
            if (def != null && !def.coilPinA.isNullOrBlank() && !def.coilPinB.isNullOrBlank()) {
              val v = voltageBetween(
                nodePotentials[nodeKey(comp.id, def.coilPinA)],
                nodePotentials[nodeKey(comp.id, def.coilPinB)],
                phaseSystem,
              )
              if (v >= 110f || v == 24f) {
                energizedCoils.add(comp.id)
              }
            }
          }
          else -> Unit
        }
      }

      // Evaluate current timer output contacts inside the pass loop
      if (updateTimersDuringPass) {
        for (comp in components) {
          val target = comp.timerSeconds.coerceAtLeast(0.5f)
          if (comp.type == ComponentType.ON_DELAY_TIMER ||
            comp.type == ComponentType.CHINT_STAR_DELTA_TIMER ||
            comp.type == ComponentType.TIMER_AH3_3 ||
            comp.resolvedDef(customDefs)?.role == CustomComponentRole.TIMER
          ) {
            val elapsed = timerElapsed[comp.id] ?: 0f
            if (comp.id in energizedCoils && elapsed >= target) {
              timerTriggered.add(comp.id)
            } else {
              timerTriggered.remove(comp.id)
            }
          } else if (comp.type == ComponentType.OFF_DELAY_TIMER) {
            val hold = timerOffHoldRemaining[comp.id] ?: 0f
            if (comp.id in energizedCoils || hold > 0f) {
              timerTriggered.add(comp.id)
            } else {
              timerTriggered.remove(comp.id)
            }
          } else if (comp.type == ComponentType.TWIN_TIMER_RELAY) {
            if (comp.id in energizedCoils) {
              val phase = twinPhaseState.getOrPut(comp.id) { true }
              if (phase) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
            } else {
              timerTriggered.remove(comp.id)
            }
          } else if (comp.type == ComponentType.TIME_SWITCH) {
            if (comp.id in energizedCoils) {
              val phase = twinPhaseState.getOrPut(comp.id) { true }
              if (phase != comp.isOn) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
            } else {
              if (comp.isOn) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
            }
          }
        }
      }

        if (pass > 0 &&
          energizedCoils == prevCoils &&
          smpsActive == prevSmps &&
          transformerActive == prevXfmr &&
          activeSensors == prevSensors &&
          timerTriggered == prevTriggered
        ) {
          break
        }
      }
    }

    solvePasses(updateTimersDuringPass = true)
    val triggeredBeforeAdvance = timerTriggered.toSet()

    // Advance timer accumulators using dtSeconds
    for (comp in components) {
      when (comp.type) {
        ComponentType.ON_DELAY_TIMER,
        ComponentType.CHINT_STAR_DELTA_TIMER,
        ComponentType.TIMER_AH3_3 -> {
          val target = comp.timerSeconds.coerceAtLeast(0.5f)
          if (comp.id in energizedCoils) {
            val next = ((timerElapsed[comp.id] ?: 0f) + dtSeconds).coerceAtMost(target)
            timerElapsed[comp.id] = next
            timerProgress[comp.id] = (next / target).coerceIn(0f, 1f)
            if (next >= target) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
          } else {
            timerElapsed[comp.id] = 0f
            timerProgress[comp.id] = 0f
            timerTriggered.remove(comp.id)
          }
        }
        ComponentType.OFF_DELAY_TIMER -> {
          val target = comp.timerSeconds.coerceAtLeast(0.5f)
          if (comp.id in energizedCoils) {
            timerOffHoldRemaining[comp.id] = target
            timerProgress[comp.id] = 1f
            timerTriggered.add(comp.id)
          } else {
            val rem = ((timerOffHoldRemaining[comp.id] ?: 0f) - dtSeconds).coerceAtLeast(0f)
            timerOffHoldRemaining[comp.id] = rem
            timerProgress[comp.id] = (rem / target).coerceIn(0f, 1f)
            if (rem > 0f) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
          }
        }
        ComponentType.TWIN_TIMER_RELAY -> {
          val target = comp.timerSeconds.coerceAtLeast(0.5f)
          if (comp.id in energizedCoils) {
            val curPhase = twinPhaseState.getOrPut(comp.id) { true }
            var next = (timerElapsed[comp.id] ?: 0f) + dtSeconds
            var phase = curPhase
            if (next >= target) {
              next -= target
              phase = !phase
              twinPhaseState[comp.id] = phase
            }
            timerElapsed[comp.id] = next
            timerProgress[comp.id] = (next / target).coerceIn(0f, 1f)
            if (phase) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
          } else {
            timerElapsed[comp.id] = 0f
            timerProgress[comp.id] = 0f
            twinPhaseState.remove(comp.id)
            timerTriggered.remove(comp.id)
          }
        }
        ComponentType.TIME_SWITCH -> {
          val target = comp.timerSeconds.coerceAtLeast(0.5f)
          if (comp.id in energizedCoils) {
            val curPhase = twinPhaseState.getOrPut(comp.id) { true }
            var next = (timerElapsed[comp.id] ?: 0f) + dtSeconds
            var phase = curPhase
            if (next >= target) {
              next -= target
              phase = !phase
              twinPhaseState[comp.id] = phase
            }
            timerElapsed[comp.id] = next
            timerProgress[comp.id] = (next / target).coerceIn(0f, 1f)
            if (phase != comp.isOn) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
          } else {
            timerElapsed[comp.id] = 0f
            timerProgress[comp.id] = 0f
            twinPhaseState.remove(comp.id)
            if (comp.isOn) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
          }
        }
        ComponentType.CUSTOM_PHOTO -> {
          if (comp.resolvedDef(customDefs)?.role == CustomComponentRole.TIMER) {
            val target = comp.timerSeconds.coerceAtLeast(0.5f)
            if (comp.id in energizedCoils) {
              val next = ((timerElapsed[comp.id] ?: 0f) + dtSeconds).coerceAtMost(target)
              timerElapsed[comp.id] = next
              timerProgress[comp.id] = (next / target).coerceIn(0f, 1f)
              if (next >= target) timerTriggered.add(comp.id) else timerTriggered.remove(comp.id)
            } else {
              timerElapsed[comp.id] = 0f
              timerProgress[comp.id] = 0f
              timerTriggered.remove(comp.id)
            }
          }
        }
        else -> Unit
      }
    }

    // Re-run circuit solver immediately if any timer output contact toggled on this tick (eliminates 1-tick output lag)
    if (timerTriggered != triggeredBeforeAdvance && faultMessage == null) {
      solvePasses(updateTimersDuringPass = false)
    }

    // Generate helpful educational wiring hints when common beginner mistakes happen
    for (comp in components) {
      if (hintMessage != null) break
      when (comp.type) {
        ComponentType.OVERLOAD_RELAY -> {
          val p97Hot = nodePotentials[nodeKey(comp.id, "97")]?.isHot == true
          val wired96 = wireAdj[nodeKey(comp.id, "96")].orEmpty().isNotEmpty()
          val wired95 = wireAdj[nodeKey(comp.id, "95")].orEmpty().isNotEmpty()
          if (p97Hot && wired96 && !wired95) {
            hintMessage = "${comp.label}: 95-96 (NC) & 97-98 (NO) are separate contacts — feed Line to 95 (jumper 95→97 for trip alarm on 98)."
          }
        }
        ComponentType.ON_DELAY_TIMER,
        ComponentType.OFF_DELAY_TIMER,
        ComponentType.TWIN_TIMER_RELAY,
        ComponentType.CHINT_STAR_DELTA_TIMER -> {
          val wiredA1 = wireAdj[nodeKey(comp.id, "A1")].orEmpty().isNotEmpty()
          val wiredA2 = wireAdj[nodeKey(comp.id, "A2")].orEmpty().isNotEmpty()
          val wired15 = wireAdj[nodeKey(comp.id, "15")].orEmpty().isNotEmpty()
          val wiredOut = wireAdj[nodeKey(comp.id, "18")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "16")].orEmpty().isNotEmpty()
          if (wiredA1 && !wiredA2) {
            hintMessage = "${comp.label}: Connect A2 to Neutral (N) so the timer coil can energize."
          } else if (wiredOut && !wired15) {
            hintMessage = "${comp.label}: Terminal 15 is the dry COM input — jumper Line (L1) to 15 so 18 (NO) / 16 (NC) can deliver output."
          }
        }
        ComponentType.TIMER_AH3_3 -> {
          val wired2 = wireAdj[nodeKey(comp.id, "2")].orEmpty().isNotEmpty()
          val wired7 = wireAdj[nodeKey(comp.id, "7")].orEmpty().isNotEmpty()
          val wired1 = wireAdj[nodeKey(comp.id, "1")].orEmpty().isNotEmpty()
          val wired1Out = wireAdj[nodeKey(comp.id, "3")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "4")].orEmpty().isNotEmpty()
          val wired8 = wireAdj[nodeKey(comp.id, "8")].orEmpty().isNotEmpty()
          val wired8Out = wireAdj[nodeKey(comp.id, "5")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "6")].orEmpty().isNotEmpty()
          if (wired2 && !wired7) {
            hintMessage = "${comp.label}: Connect pin 7 to Neutral (N) to power the AH3-3 coil (pins 2-7)."
          } else if (wired8Out && !wired8) {
            hintMessage = "${comp.label}: Pin 8 is dry COM for timed contacts 5 (NC) / 6 (NO) — connect Line to pin 8."
          } else if (wired1Out && !wired1) {
            hintMessage = "${comp.label}: Pin 1 is dry COM for instant contacts 3 (NO) / 4 (NC) — connect Line to pin 1."
          }
        }
        ComponentType.RELAY_8PIN -> {
          val wired2 = wireAdj[nodeKey(comp.id, "2")].orEmpty().isNotEmpty()
          val wired7 = wireAdj[nodeKey(comp.id, "7")].orEmpty().isNotEmpty()
          val wired1 = wireAdj[nodeKey(comp.id, "1")].orEmpty().isNotEmpty()
          val wired1Out = wireAdj[nodeKey(comp.id, "3")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "4")].orEmpty().isNotEmpty()
          val wired8 = wireAdj[nodeKey(comp.id, "8")].orEmpty().isNotEmpty()
          val wired8Out = wireAdj[nodeKey(comp.id, "5")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "6")].orEmpty().isNotEmpty()
          if (wired2 && !wired7) {
            hintMessage = "${comp.label}: Connect pin 7 to Neutral (N) to power the relay coil (pins 2-7)."
          } else if (wired1Out && !wired1) {
            hintMessage = "${comp.label}: Pin 1 is dry COM for contacts 3/4 — connect Line to pin 1."
          } else if (wired8Out && !wired8) {
            hintMessage = "${comp.label}: Pin 8 is dry COM for contacts 5/6 — connect Line to pin 8."
          }
        }
        ComponentType.AUXILIARY_RELAY_AC,
        ComponentType.AUXILIARY_RELAY_DC -> {
          val wiredA1 = wireAdj[nodeKey(comp.id, "A1")].orEmpty().isNotEmpty()
          val wiredA2 = wireAdj[nodeKey(comp.id, "A2")].orEmpty().isNotEmpty()
          val wiredCom = wireAdj[nodeKey(comp.id, "COM")].orEmpty().isNotEmpty()
          val wiredOut = wireAdj[nodeKey(comp.id, "NO")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "NC")].orEmpty().isNotEmpty()
          if (comp.type == ComponentType.AUXILIARY_RELAY_AC && wiredA1 && !wiredA2) {
            hintMessage = "${comp.label}: Connect A2 to Neutral (N) to energize the relay coil."
          } else if (wiredOut && !wiredCom) {
            hintMessage = "${comp.label}: Connect supply to COM terminal to feed NO/NC output."
          }
        }
        ComponentType.LEVEL_CTRL_RELAY -> {
          val wiredA1 = wireAdj[nodeKey(comp.id, "A1")].orEmpty().isNotEmpty()
          val wiredA2 = wireAdj[nodeKey(comp.id, "A2")].orEmpty().isNotEmpty()
          val wiredCom = wireAdj[nodeKey(comp.id, "COM")].orEmpty().isNotEmpty()
          val wiredNo = wireAdj[nodeKey(comp.id, "NO")].orEmpty().isNotEmpty()
          val wiredNc = wireAdj[nodeKey(comp.id, "NC")].orEmpty().isNotEmpty()
          if (wiredA1 && !wiredA2) {
            hintMessage = "${comp.label}: Connect A2 to Neutral (N) to power the Level Relay coil."
          } else if ((wiredNo || wiredNc) && !wiredCom) {
            hintMessage = "${comp.label}: Connect supply to COM terminal to feed NO/NC output."
          } else if (comp.id in energizedCoils && !comp.isOn && wiredNo) {
            hintMessage = "${comp.label}: Powered — tap Level Relay in Run mode to trigger water probe (closes COM→NO)."
          }
        }
        ComponentType.CHINT_PHASE_RELAY -> {
          val wired11 = wireAdj[nodeKey(comp.id, "11")].orEmpty().isNotEmpty()
          val wiredOut = wireAdj[nodeKey(comp.id, "14")].orEmpty().isNotEmpty() ||
            wireAdj[nodeKey(comp.id, "12")].orEmpty().isNotEmpty()
          if (wiredOut && !wired11) {
            hintMessage = "${comp.label}: Terminal 11 is dry COM — connect control Line to 11 for 14 (NO) / 12 (NC) output."
          }
        }
        ComponentType.SSR_AC,
        ComponentType.SSR_DC -> {
          val wiredL1 = wireAdj[nodeKey(comp.id, "L1")].orEmpty().isNotEmpty()
          val wiredL2 = wireAdj[nodeKey(comp.id, "L2")].orEmpty().isNotEmpty()
          if (wiredL2 && !wiredL1) {
            hintMessage = "${comp.label}: Connect load supply to L1 so output L2 receives power when triggered."
          }
        }
        ComponentType.TIME_SWITCH -> {
          val wiredL = wireAdj[nodeKey(comp.id, "L")].orEmpty().isNotEmpty()
          val wiredN = wireAdj[nodeKey(comp.id, "N")].orEmpty().isNotEmpty()
          if (wiredL && !wiredN) {
            hintMessage = "${comp.label}: Connect N to Neutral (N) so the Time Switch clock motor runs."
          }
        }
        ComponentType.ENERGY_METER_1PH,
        ComponentType.ELECTRICITY_METER -> {
          val wiredLin = wireAdj[nodeKey(comp.id, "LIN")].orEmpty().isNotEmpty()
          val wiredNin = wireAdj[nodeKey(comp.id, "NIN")].orEmpty().isNotEmpty()
          if (wiredLin && !wiredNin) {
            hintMessage = "${comp.label}: Connect NIN to Neutral (N) so the kWh meter powers on and measures voltage."
          }
        }
        ComponentType.NPN_PROX_NO,
        ComponentType.NPN_PROX_NC,
        ComponentType.PNP_PROX_NO,
        ComponentType.PNP_PROX_NC -> {
          val wiredPos = wireAdj[nodeKey(comp.id, "POS")].orEmpty().isNotEmpty()
          val wiredOut = wireAdj[nodeKey(comp.id, "OUT")].orEmpty().isNotEmpty()
          val wiredNeg = wireAdj[nodeKey(comp.id, "NEG")].orEmpty().isNotEmpty()
          if ((wiredPos || wiredOut) && !wiredNeg) {
            hintMessage = "${comp.label}: Connect (-) terminal to SMPS 0V (-V) to power this 3-wire 24V DC sensor."
          } else if (wiredNeg && wiredOut && !wiredPos) {
            hintMessage = "${comp.label}: Connect (+) terminal to SMPS +24V (+V) to power this 3-wire 24V DC sensor."
          }
        }
        else -> Unit
      }
    }

    // Evaluate energized loads & motors
    val energizedComponents = mutableSetOf<String>()
    energizedComponents.addAll(energizedCoils)
    energizedComponents.addAll(smpsActive)
    energizedComponents.addAll(transformerActive)

    val motorStates = mutableMapOf<String, Int>()
    var totalLoadAmps = 0f

    for (comp in components) {
      when (comp.type) {
        ComponentType.PILOT_LIGHT_GREEN,
        ComponentType.PILOT_LIGHT_RED,
        ComponentType.PILOT_LIGHT_YELLOW,
        ComponentType.CHINT_ILLUMINATED_PB,
        ComponentType.BUZZER -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "X1")],
            nodePotentials[nodeKey(comp.id, "X2")],
            phaseSystem,
          )
          if (v >= 20f) {
            energizedComponents.add(comp.id)
            totalLoadAmps += 0.15f
          }
        }
        ComponentType.CHINT_SPD_4P -> {
          val l1 = nodePotentials[nodeKey(comp.id, "L1")]?.isHot == true
          val pe = nodePotentials[nodeKey(comp.id, "PE")]?.source == PotentialSource.PE
          if (l1 && pe) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.LAMP,
        ComponentType.FLUORESCENT_LAMP -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L")],
            nodePotentials[nodeKey(comp.id, "N")],
            phaseSystem,
          )
          if (v >= 100f) {
            energizedComponents.add(comp.id)
            totalLoadAmps += 0.45f
          }
        }
        ComponentType.FLUOR_STARTER -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "T1")],
            nodePotentials[nodeKey(comp.id, "T2")],
            phaseSystem,
          )
          if (v >= 100f) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.GFCI_OUTLET -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "LINE_L")],
            nodePotentials[nodeKey(comp.id, "LINE_N")],
            phaseSystem,
          )
          if (comp.isOn && comp.id !in trippedByShort && v >= 100f) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.SWITCHED_SOCKET -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L")],
            nodePotentials[nodeKey(comp.id, "N")],
            phaseSystem,
          )
          if (comp.isOn && v >= 100f) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.SOCKET,
        ComponentType.OUTLET -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L")],
            nodePotentials[nodeKey(comp.id, "N")],
            phaseSystem,
          )
          if (v >= 100f) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.KEYCARD_SWITCH -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L")],
            nodePotentials[nodeKey(comp.id, "N")],
            phaseSystem,
          )
          if (comp.isOn && v >= 100f) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.TIME_SWITCH -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L")],
            nodePotentials[nodeKey(comp.id, "N")],
            phaseSystem,
          )
          if (comp.id in timerTriggered && v >= 100f) {
            energizedComponents.add(comp.id)
          }
        }
        ComponentType.SOLENOID_VALVE_AC -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "A1")],
            nodePotentials[nodeKey(comp.id, "A2")],
            phaseSystem,
          )
          if (v >= 100f) {
            energizedComponents.add(comp.id)
            totalLoadAmps += 0.6f
          }
        }
        ComponentType.SOLENOID_VALVE_DC -> {
          val p1 = nodePotentials[nodeKey(comp.id, "A1")]?.source
          val p2 = nodePotentials[nodeKey(comp.id, "A2")]?.source
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "A1")],
            nodePotentials[nodeKey(comp.id, "A2")],
            phaseSystem,
          )
          if ((p1 == PotentialSource.DC_POS_24V && p2 == PotentialSource.DC_NEG_0V) ||
            (p1 == PotentialSource.DC_NEG_0V && p2 == PotentialSource.DC_POS_24V)
          ) {
            energizedComponents.add(comp.id)
            totalLoadAmps += 0.5f
          } else if (v >= 100f && faultMessage == null) {
            faultMessage = "${comp.label} OVERVOLTAGE: 24V DC solenoid cannot run on ${v.toInt()}V AC!"
          }
        }
        ComponentType.WATER_PUMP -> {
          val potC = nodePotentials[nodeKey(comp.id, "C")]
          val potR = nodePotentials[nodeKey(comp.id, "R")]
          val vMain = voltageBetween(potR, potC, phaseSystem)
          if (vMain >= 100f) {
            val rNode = nodeKey(comp.id, "R")
            val sNode = nodeKey(comp.id, "S")
            val coupledCap = components.firstOrNull { cap ->
              if (cap.type != ComponentType.RUN_CAPACITOR) return@firstOrNull false
              val c1 = nodeKey(cap.id, "C1")
              val c2 = nodeKey(cap.id, "C2")
              (areNodesConnected(c1, rNode, activeAdj) && areNodesConnected(c2, sNode, activeAdj)) ||
                (areNodesConnected(c1, sNode, activeAdj) && areNodesConnected(c2, rNode, activeAdj))
            }
            if (coupledCap != null) {
              energizedComponents.add(comp.id)
              energizedComponents.add(coupledCap.id)
              motorStates[comp.id] = 1
              totalLoadAmps += 4.2f
            } else if (hintMessage == null) {
              hintMessage = "${comp.label}: Connect Motor Capacitor (CBB60) between R and S terminals to start Water Pump!"
            }
          }
        }
        ComponentType.THREE_PHASE_MOTOR,
        ComponentType.VIBRATION_MOTOR -> {
          val u = nodePotentials[nodeKey(comp.id, "U")]?.source
          val v = nodePotentials[nodeKey(comp.id, "V")]?.source
          val w = nodePotentials[nodeKey(comp.id, "W")]?.source
          val dir = threePhaseDirection(u, v, w)
          val hotCount = listOf(u, v, w).count { it in acPhases }
          if (dir != 0) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = dir
            totalLoadAmps += 4.8f
          } else if (hotCount > 0 && faultMessage == null) {
            faultMessage = "${comp.label} SINGLE-PHASING / PHASE FAULT: Needs 3 distinct phases (L1, L2, L3)!"
          }
        }
        ComponentType.THREE_PHASE_MOTOR_6T -> {
          val u1 = nodePotentials[nodeKey(comp.id, "U1")]?.source
          val v1 = nodePotentials[nodeKey(comp.id, "V1")]?.source
          val w1 = nodePotentials[nodeKey(comp.id, "W1")]?.source
          val dir = threePhaseDirection(u1, v1, w1)
          val w2 = nodePotentials[nodeKey(comp.id, "W2")]?.source
          val u2 = nodePotentials[nodeKey(comp.id, "U2")]?.source
          val v2 = nodePotentials[nodeKey(comp.id, "V2")]?.source
          val hotU1Count = listOf(u1, v1, w1).count { it in acPhases }

          val starBridged = isTerminalClusterConnected(comp.id, listOf("W2", "U2", "V2"), activeAdj)
          val isStarConnected = starBridged && (w2 == null || w2 == PotentialSource.NONE)
          val isDeltaConnected = w2 in acPhases &&
            u2 in acPhases &&
            v2 in acPhases &&
            w2 != u2 &&
            u2 != v2 &&
            w2 != v2 &&
            u2 != u1 &&
            v2 != v1 &&
            w2 != w1

          if (dir != 0 && (isStarConnected || isDeltaConnected)) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = if (isDeltaConnected) dir * 2 else dir
            totalLoadAmps += if (isDeltaConnected) 7.4f else 2.8f
          } else if (dir != 0 && u2 != null && (u2 == u1 || v2 == v1 || w2 == w1) && hintMessage == null) {
            hintMessage = "${comp.label}: In Delta, U2/V2/W2 must receive a DIFFERENT phase than U1/V1/W1 (shift secondaries by one phase)."
          } else if (hotU1Count in 1..2 || (hotU1Count == 3 && dir == 0)) {
            if (faultMessage == null) {
              faultMessage = "${comp.label} PHASE FAULT: U1/V1/W1 require 3 distinct phases (L1, L2, L3)!"
            }
          }
        }
        ComponentType.TWO_SPEED_MOTOR -> {
          val u1 = nodePotentials[nodeKey(comp.id, "U1")]?.source
          val v1 = nodePotentials[nodeKey(comp.id, "V1")]?.source
          val w1 = nodePotentials[nodeKey(comp.id, "W1")]?.source
          val u2 = nodePotentials[nodeKey(comp.id, "U2")]?.source
          val v2 = nodePotentials[nodeKey(comp.id, "V2")]?.source
          val w2 = nodePotentials[nodeKey(comp.id, "W2")]?.source
          val dirLow = threePhaseDirection(u1, v1, w1)
          val dirHigh = threePhaseDirection(u2, v2, w2)
          val lowHots = listOf(u1, v1, w1).count { it in acPhases }
          val highHots = listOf(u2, v2, w2).count { it in acPhases }
          when {
            lowHots > 0 && highHots > 0 -> {
              if (faultMessage == null) {
                faultMessage = "${comp.label} WINDING CONFLICT: Low-speed and High-speed windings energized together!"
              }
            }
            dirHigh != 0 -> {
              energizedComponents.add(comp.id)
              motorStates[comp.id] = dirHigh * 2
              totalLoadAmps += 6.2f
            }
            dirLow != 0 -> {
              energizedComponents.add(comp.id)
              motorStates[comp.id] = dirLow
              totalLoadAmps += 3.5f
            }
            (lowHots > 0 || highHots > 0) && faultMessage == null -> {
              faultMessage = "${comp.label} SINGLE-PHASING: Winding requires all 3 phases!"
            }
          }
        }
        ComponentType.DC_MOTOR -> {
          val pos = nodePotentials[nodeKey(comp.id, "POS")]?.source
          val neg = nodePotentials[nodeKey(comp.id, "NEG")]?.source
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "POS")],
            nodePotentials[nodeKey(comp.id, "NEG")],
            phaseSystem,
          )
          if (pos == PotentialSource.DC_POS_24V && neg == PotentialSource.DC_NEG_0V) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = 1
            totalLoadAmps += 2.2f
          } else if (pos == PotentialSource.DC_NEG_0V && neg == PotentialSource.DC_POS_24V) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = -1
            totalLoadAmps += 2.2f
          } else if (v >= 100f && faultMessage == null) {
            faultMessage = "${comp.label} OVERVOLTAGE: DC Motor rated 24V DC, not ${v.toInt()}V AC!"
          }
        }
        ComponentType.CUSTOM_PHOTO -> {
          val def = comp.resolvedDef(customDefs)
          if (def != null) {
            when (def.role) {
              CustomComponentRole.INDICATOR_LAMP -> {
                val p1 = def.terminals.getOrNull(0)?.id
                val p2 = def.terminals.getOrNull(1)?.id
                if (p1 != null && p2 != null) {
                  val v = voltageBetween(nodePotentials[nodeKey(comp.id, p1)], nodePotentials[nodeKey(comp.id, p2)], phaseSystem)
                  if (v >= 20f) {
                    energizedComponents.add(comp.id)
                    totalLoadAmps += 0.25f
                  }
                }
              }
              CustomComponentRole.MOTOR_LOAD -> {
                if (def.terminals.size >= 3) {
                  val dir = threePhaseDirection(
                    nodePotentials[nodeKey(comp.id, def.terminals[0].id)]?.source,
                    nodePotentials[nodeKey(comp.id, def.terminals[1].id)]?.source,
                    nodePotentials[nodeKey(comp.id, def.terminals[2].id)]?.source,
                  )
                  if (dir != 0) {
                    energizedComponents.add(comp.id)
                    motorStates[comp.id] = dir
                    totalLoadAmps += 4.5f
                  }
                } else if (def.terminals.size >= 2) {
                  val v = voltageBetween(
                    nodePotentials[nodeKey(comp.id, def.terminals[0].id)],
                    nodePotentials[nodeKey(comp.id, def.terminals[1].id)],
                    phaseSystem,
                  )
                  if (v >= 20f) {
                    energizedComponents.add(comp.id)
                    motorStates[comp.id] = 1
                    totalLoadAmps += 2.0f
                  }
                }
              }
              else -> Unit
            }
          }
        }
        else -> Unit
      }
    }

    // Compute live meter readings
    val meterReadings = mutableMapOf<String, MeterReading>()
    for (comp in components) {
      when (comp.type) {
        ComponentType.VOLTMETER_AC,
        ComponentType.CHINT_DIGITAL_VOLTMETER -> {
          val v = voltmeterVoltageBetween(
            nodePotentials[nodeKey(comp.id, "V1")],
            nodePotentials[nodeKey(comp.id, "V2")],
            phaseSystem,
          )
          meterReadings[comp.id] = MeterReading(volts = v)
          if (v > 0f) energizedComponents.add(comp.id)
        }
        ComponentType.AMMETER_AC,
        ComponentType.CHINT_DIGITAL_AMMETER -> {
          val a1Wired = wireAdj[nodeKey(comp.id, "A1")].orEmpty().isNotEmpty()
          val a2Wired = wireAdj[nodeKey(comp.id, "A2")].orEmpty().isNotEmpty()
          val p1 = nodePotentials[nodeKey(comp.id, "A1")]
          val p2 = nodePotentials[nodeKey(comp.id, "A2")]
          val bothHot = p1?.isHot == true && p2?.isHot == true
          val bothNeutral = p1?.source == PotentialSource.NEUTRAL && p2?.source == PotentialSource.NEUTRAL
          val directLive = a1Wired && a2Wired && (bothHot || bothNeutral) && totalLoadAmps > 0f
          val ctLive = isAmmeterFedByLiveCt(comp.id, components, nodePotentials, wireAdj, activeAdj, totalLoadAmps)
          val isLive = directLive || ctLive
          val amps = if (isLive) totalLoadAmps else 0f
          meterReadings[comp.id] = MeterReading(amps = amps)
          if (isLive) energizedComponents.add(comp.id)
        }
        ComponentType.ENERGY_METER_1PH,
        ComponentType.ELECTRICITY_METER -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "LIN")],
            nodePotentials[nodeKey(comp.id, "NIN")],
            phaseSystem,
          )
          val loutWired = wireAdj[nodeKey(comp.id, "LOUT")].orEmpty().isNotEmpty()
          val loadPassed = loutWired && nodePotentials[nodeKey(comp.id, "LOUT")]?.isHot == true
          val amps = if (loadPassed && totalLoadAmps > 0f) totalLoadAmps else 0f
          val prevKwh = kwhTotals[comp.id] ?: 0.0
          val nextKwh = prevKwh + (v * amps / 1000.0) * (dtSeconds / 3600.0) * 60.0
          kwhTotals[comp.id] = nextKwh
          meterReadings[comp.id] = MeterReading(volts = v, amps = amps, kwh = nextKwh)
          if (v > 0f) energizedComponents.add(comp.id)
        }
        ComponentType.ENERGY_METER_3PH -> {
          val vLine = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L1IN")],
            nodePotentials[nodeKey(comp.id, "L2IN")],
            phaseSystem,
          )
          val v = if (vLine > 0f) vLine else voltageBetween(
            nodePotentials[nodeKey(comp.id, "L1IN")],
            nodePotentials[nodeKey(comp.id, "NIN")],
            phaseSystem,
          )
          val l1OutWired = wireAdj[nodeKey(comp.id, "L1OUT")].orEmpty().isNotEmpty()
          val loadPassed = l1OutWired && nodePotentials[nodeKey(comp.id, "L1OUT")]?.isHot == true
          val amps = if (loadPassed && totalLoadAmps > 0f) totalLoadAmps else 0f
          val prevKwh = kwhTotals[comp.id] ?: 0.0
          val nextKwh = prevKwh + (1.732 * v * amps / 1000.0) * (dtSeconds / 3600.0) * 60.0
          kwhTotals[comp.id] = nextKwh
          meterReadings[comp.id] = MeterReading(volts = v, amps = amps, kwh = nextKwh)
          if (v > 0f) energizedComponents.add(comp.id)
        }
        else -> Unit
      }
    }

    // Mark energized wires
    val energizedWires = mutableSetOf<String>()
    for (w in wires) {
      val p1 = nodePotentials[nodeKey(w.fromComponentId, w.fromTerminalId)]
      val p2 = nodePotentials[nodeKey(w.toComponentId, w.toTerminalId)]
      if ((p1?.isHot == true) || (p2?.isHot == true)) {
        energizedWires.add(w.id)
      }
    }

    // Combine latched trips with manual Overload / Motor Prot Relay test-trips
    val allTripped = trippedByShort.toMutableSet()
    for (comp in components) {
      if ((comp.type == ComponentType.OVERLOAD_RELAY || comp.type == ComponentType.MOTOR_PROT_RELAY) && comp.isOn) {
        allTripped.add(comp.id)
      }
    }

    lastEnergizedCoils.clear()
    lastEnergizedCoils.addAll(energizedCoils)
    lastSmpsActive.clear()
    lastSmpsActive.addAll(smpsActive)
    lastTransformerActive.clear()
    lastTransformerActive.addAll(transformerActive)
    lastActiveSensors.clear()
    lastActiveSensors.addAll(activeSensors)

    return SimulationSnapshot(
      isRunning = true,
      nodePotentials = nodePotentials,
      energizedWires = energizedWires,
      energizedComponents = energizedComponents,
      motorStates = motorStates,
      meterReadings = meterReadings,
      timerProgress = timerProgress,
      timerTriggered = timerTriggered,
      trippedComponents = allTripped,
      faultMessage = faultMessage,
      hintMessage = if (faultMessage == null) hintMessage else null,
    )
  }

  private fun hasAnyPotentials(comp: PlacedComponent, potentials: Map<String, NodePotential>): Boolean {
    return comp.type.terminals.any { spec ->
      val p = potentials[nodeKey(comp.id, spec.id)]
      p != null && p.source != PotentialSource.NONE
    }
  }

  private fun isEarthFaultProtectiveDevice(type: ComponentType): Boolean = when (type) {
    ComponentType.RCD_1PN,
    ComponentType.RCD_2P,
    ComponentType.RCD_3P,
    ComponentType.RCD_4P,
    ComponentType.CHINT_RCBO_1PN,
    ComponentType.GFCI_OUTLET -> true
    else -> false
  }

  private fun isAmmeterFedByLiveCt(
    ammeterId: String,
    components: List<PlacedComponent>,
    potentials: Map<String, NodePotential>,
    wireAdj: Map<String, MutableSet<String>>,
    activeAdj: Map<String, MutableSet<String>>,
    totalLoadAmps: Float,
  ): Boolean {
    if (totalLoadAmps <= 0f) return false
    val a1 = nodeKey(ammeterId, "A1")
    val a2 = nodeKey(ammeterId, "A2")
    for (ct in components) {
      if (ct.type != ComponentType.CURRENT_TRANSFORMER) continue
      val p1Key = nodeKey(ct.id, "P1")
      val p2Key = nodeKey(ct.id, "P2")
      val p1Wired = wireAdj[p1Key].orEmpty().isNotEmpty()
      val p2Wired = wireAdj[p2Key].orEmpty().isNotEmpty()
      if (!p1Wired || !p2Wired) continue
      val pot1 = potentials[p1Key]
      val pot2 = potentials[p2Key]
      val bothHot = pot1?.isHot == true && pot2?.isHot == true
      val bothNeutral = pot1?.source == PotentialSource.NEUTRAL && pot2?.source == PotentialSource.NEUTRAL
      if (!bothHot && !bothNeutral) continue
      val s1 = nodeKey(ct.id, "S1")
      val s2 = nodeKey(ct.id, "S2")
      val direct = areNodesConnected(a1, s1, activeAdj) && areNodesConnected(a2, s2, activeAdj)
      val swapped = areNodesConnected(a1, s2, activeAdj) && areNodesConnected(a2, s1, activeAdj)
      if (direct || swapped) return true
    }
    return false
  }

  private fun areNodesConnected(a: String, b: String, adj: Map<String, MutableSet<String>>): Boolean {
    if (a == b) return true
    val visited = mutableSetOf(a)
    val queue = ArrayDeque<String>().apply { add(a) }
    while (queue.isNotEmpty()) {
      val c = queue.removeFirst()
      for (n in adj[c].orEmpty()) {
        if (n == b) return true
        if (visited.add(n)) queue.add(n)
      }
    }
    return false
  }

  private fun isTerminalClusterConnected(
    compId: String,
    terminals: List<String>,
    adj: Map<String, MutableSet<String>>,
  ): Boolean {
    val targetNodes = terminals.map { nodeKey(compId, it) }.toSet()
    val start = targetNodes.first()
    val visited = mutableSetOf(start)
    val queue = ArrayDeque<String>().apply { add(start) }
    while (queue.isNotEmpty()) {
      val c = queue.removeFirst()
      for (n in adj[c].orEmpty()) {
        if (visited.add(n)) queue.add(n)
      }
    }
    return targetNodes.all { it in visited }
  }

  private fun getInternalConductiveEdges(
    comp: PlacedComponent,
    coilEnergized: Boolean,
    timerTriggered: Boolean,
    isTripped: Boolean,
    sensorPowered: Boolean = false,
    customDefs: Map<String, CustomComponentDef> = emptyMap(),
  ): List<Pair<String, String>> {
    if (isTripped) {
      return when (comp.type) {
        // Main thermal power path L1-T1, L2-T2, L3-T3 remains continuous; 95-96 opens, 97-98 closes
        ComponentType.OVERLOAD_RELAY -> listOf("L1" to "T1", "L2" to "T2", "L3" to "T3", "97" to "98")
        ComponentType.MOTOR_PROT_RELAY -> listOf("L1" to "T1", "L2" to "T2", "L3" to "T3")
        else -> emptyList()
      }
    }

    return when (comp.type) {
      ComponentType.ONE_WAY_SWITCH,
      ComponentType.SINGLE_POLE_SWITCH -> if (comp.isOn) listOf("L" to "L1", "COM" to "L1") else emptyList()

      ComponentType.TWO_WAY_SWITCH -> if (comp.isOn) listOf("L" to "L2") else listOf("L" to "L1")
      ComponentType.THREE_WAY_SWITCH -> if (comp.isOn) listOf("COM" to "L2") else listOf("COM" to "L1")

      ComponentType.INTERMEDIATE_SWITCH,
      ComponentType.FOUR_WAY_SWITCH -> {
        val ids = comp.type.terminals.map { it.id }
        if (comp.isOn) listOf(ids[0] to ids[3], ids[1] to ids[2])
        else listOf(ids[0] to ids[2], ids[1] to ids[3])
      }

      ComponentType.DOUBLE_TWO_WAY_SWITCH -> if (comp.isOn) {
        listOf("LA" to "L12", "LB" to "L22")
      } else {
        listOf("LA" to "L11", "LB" to "L21")
      }

      ComponentType.KEYCARD_SWITCH -> if (comp.isOn) listOf("L" to "L1") else emptyList()

      ComponentType.GFCI_OUTLET ->
        if (comp.isOn) listOf("LINE_L" to "LOAD_L", "LINE_N" to "LOAD_N") else emptyList()

      ComponentType.E_STOP,
      ComponentType.PUSHBUTTON_LATCHING_RED,
      ComponentType.PUSHBUTTON_LATCHING_GREEN,
      ComponentType.SELECTOR_SWITCH -> {
        val active = comp.isOn || comp.isPressed
        if (active) listOf("23" to "24") else listOf("11" to "12")
      }

      ComponentType.PUSHBUTTON_MOMENTARY_RED,
      ComponentType.PUSHBUTTON_MOMENTARY_GREEN,
      ComponentType.CHINT_ILLUMINATED_PB -> {
        val active = comp.isPressed || comp.isOn
        if (active) listOf("23" to "24") else listOf("11" to "12")
      }

      ComponentType.PUSHBUTTON_STATION_2 -> {
        if (!comp.isPressed) {
          listOf("11" to "12")
        } else when (comp.selectorPosition) {
          1 -> emptyList() // Top Red STOP pressed: opens NC 11-12
          2 -> listOf("11" to "12", "23" to "24") // Bottom Green START pressed: keeps 11-12 closed, closes NO 23-24
          else -> listOf("23" to "24")
        }
      }

      ComponentType.PUSHBUTTON_STATION_3 -> {
        if (!comp.isPressed) {
          listOf("11" to "12")
        } else when (comp.selectorPosition) {
          1 -> emptyList() // Top Red STOP pressed: opens NC 11-12
          2 -> listOf("11" to "12", "23" to "24") // Mid Green FWD
          3 -> listOf("11" to "12", "33" to "34") // Bottom Blue REV
          else -> listOf("11" to "12")
        }
      }

      ComponentType.LIMIT_SWITCH_LATCHING,
      ComponentType.LIMIT_SWITCH_MOMENTARY -> {
        val active = comp.isOn || comp.isPressed
        if (active) listOf("NO1" to "NO2") else listOf("NC1" to "NC2")
      }

      ComponentType.FOOT_SWITCH_NO -> if (comp.isOn || comp.isPressed) listOf("COM" to "NO") else emptyList()
      ComponentType.FOOT_SWITCH_NC -> if (!(comp.isOn || comp.isPressed)) listOf("COM" to "NC") else emptyList()

      ComponentType.FWD_REV_SWITCH -> when (comp.selectorPosition) {
        1 -> listOf("L1" to "T1", "L2" to "T2", "L3" to "T3")
        2 -> listOf("L1" to "T3", "L2" to "T2", "L3" to "T1")
        else -> emptyList()
      }

      ComponentType.TIME_SWITCH -> if (timerTriggered) listOf("L" to "L1", "N" to "N1") else listOf("N" to "N1")

      // Protection devices (conduct when closed/ON)
      ComponentType.FUSE_1P, ComponentType.MCB_1P, ComponentType.MCB_1P_US ->
        if (comp.isOn) listOf("IN1" to "OUT1") else emptyList()

      ComponentType.FUSE_2P, ComponentType.MCB_2P, ComponentType.MCB_2P_US,
      ComponentType.RCD_1PN, ComponentType.RCD_2P, ComponentType.CHINT_RCBO_1PN ->
        if (comp.isOn) listOf("IN1" to "OUT1", "IN2" to "OUT2") else emptyList()

      ComponentType.FUSE_3P, ComponentType.MCB_3P, ComponentType.RCD_3P,
      ComponentType.MCCB, ComponentType.MPCB, ComponentType.DISCONNECTOR_3P ->
        if (comp.isOn) listOf("IN1" to "OUT1", "IN2" to "OUT2", "IN3" to "OUT3") else emptyList()

      ComponentType.FUSE_4P, ComponentType.MCB_4P, ComponentType.RCD_4P, ComponentType.DISCONNECTOR_4P ->
        if (comp.isOn) listOf("IN1" to "OUT1", "IN2" to "OUT2", "IN3" to "OUT3", "IN4" to "OUT4") else emptyList()

      ComponentType.OVERLOAD_RELAY -> {
        val base = listOf("L1" to "T1", "L2" to "T2", "L3" to "T3")
        if (comp.isOn) base + ("97" to "98") else base + ("95" to "96")
      }

      ComponentType.MOTOR_PROT_RELAY -> {
        val base = listOf("L1" to "T1", "L2" to "T2", "L3" to "T3")
        if (comp.isOn) base else base + ("95" to "96")
      }

      ComponentType.MAIN_ELECTRICAL_PANEL ->
        if (comp.isOn) listOf("L1" to "B1", "L1" to "B2", "L1" to "B3") else emptyList()

      // Contactors & Relays
      ComponentType.AC_CONTACTOR -> {
        if (coilEnergized) listOf("1L1" to "2T1", "3L2" to "4T2", "5L3" to "6T3", "13NO" to "14NO")
        else emptyList()
      }
      ComponentType.AC_CONTACTOR_AUX,
      ComponentType.CHINT_NXC_65 -> {
        if (coilEnergized) listOf("1L1" to "2T1", "3L2" to "4T2", "5L3" to "6T3", "13NO" to "14NO")
        else listOf("21NC" to "22NC")
      }
      ComponentType.CHINT_NXC_100 -> {
        if (coilEnergized) {
          listOf("1L1" to "2T1", "3L2" to "4T2", "5L3" to "6T3", "13NO" to "14NO", "33NO" to "34NO")
        } else {
          listOf("21NC" to "22NC", "41NC" to "42NC")
        }
      }
      ComponentType.CHINT_NC2_150 -> {
        if (coilEnergized) {
          listOf("1L1" to "2T1", "3L2" to "4T2", "5L3" to "6T3", "53NO" to "54NO", "83NO" to "84NO")
        } else {
          listOf("61NC" to "62NC", "71NC" to "72NC")
        }
      }
      ComponentType.MODULAR_AC_CONTACTOR -> {
        if (coilEnergized) listOf("1" to "2", "3" to "4") else emptyList()
      }
      ComponentType.AUXILIARY_RELAY_AC,
      ComponentType.AUXILIARY_RELAY_DC -> {
        if (coilEnergized) listOf("COM" to "NO") else listOf("COM" to "NC")
      }
      ComponentType.RELAY_8PIN -> {
        if (coilEnergized) listOf("1" to "3", "8" to "6") else listOf("1" to "4", "8" to "5")
      }
      ComponentType.LEVEL_CTRL_RELAY -> {
        if (coilEnergized && comp.isOn) listOf("COM" to "NO") else listOf("COM" to "NC")
      }
      ComponentType.ON_DELAY_TIMER,
      ComponentType.OFF_DELAY_TIMER,
      ComponentType.TWIN_TIMER_RELAY -> {
        if (timerTriggered) listOf("15" to "18") else listOf("15" to "16")
      }
      ComponentType.TIMER_AH3_3 -> {
        val inst = if (coilEnergized) ("1" to "3") else ("1" to "4")
        val timed = if (coilEnergized && timerTriggered) ("8" to "6") else ("8" to "5")
        listOf(inst, timed)
      }
      ComponentType.CHINT_STAR_DELTA_TIMER -> {
        if (!coilEnergized) emptyList()
        else if (timerTriggered) listOf("15" to "18") else listOf("15" to "16")
      }
      ComponentType.CHINT_PHASE_RELAY -> {
        if (coilEnergized) listOf("11" to "14") else listOf("11" to "12")
      }
      ComponentType.SSR_AC,
      ComponentType.SSR_DC -> {
        if (coilEnergized) listOf("L1" to "L2") else emptyList()
      }
      ComponentType.THREE_PHASE_SSR -> {
        if (coilEnergized) listOf("A1" to "A2", "B1" to "B2", "C1" to "C2") else emptyList()
      }
      ComponentType.MAGNETIC_BALLAST -> listOf("IN" to "OUT")
      ComponentType.E_BALLAST -> listOf("L" to "OUT1", "N" to "OUT2")

      // Sensors
      ComponentType.FLOAT_SWITCH,
      ComponentType.PRESSURE_GAUGE -> if (comp.isOn) listOf("COM" to "NO") else listOf("COM" to "NC")

      ComponentType.PROXIMITY_NO -> if (comp.isOn) listOf("IN" to "OUT") else emptyList()
      ComponentType.PROXIMITY_NC -> if (!comp.isOn) listOf("IN" to "OUT") else emptyList()
      ComponentType.NPN_PROX_NO ->
        if (sensorPowered && comp.isOn) listOf("NEG" to "OUT") else emptyList()
      ComponentType.NPN_PROX_NC ->
        if (sensorPowered && !comp.isOn) listOf("NEG" to "OUT") else emptyList()
      ComponentType.PNP_PROX_NO ->
        if (sensorPowered && comp.isOn) listOf("POS" to "OUT") else emptyList()
      ComponentType.PNP_PROX_NC ->
        if (sensorPowered && !comp.isOn) listOf("POS" to "OUT") else emptyList()

      // Metering pass-throughs
      ComponentType.AMMETER_AC,
      ComponentType.CHINT_DIGITAL_AMMETER -> listOf("A1" to "A2")
      ComponentType.CURRENT_TRANSFORMER -> listOf("P1" to "P2")
      ComponentType.ENERGY_METER_1PH,
      ComponentType.ELECTRICITY_METER -> listOf("LIN" to "LOUT", "NIN" to "NOUT")
      ComponentType.ENERGY_METER_3PH -> listOf("L1IN" to "L1OUT", "L2IN" to "L2OUT", "L3IN" to "L3OUT", "NIN" to "NOUT")

      // Passive distribution / terminal blocks
      ComponentType.EARTH_BAR_V,
      ComponentType.EARTH_BAR_H -> listOf("PE1" to "PE2", "PE2" to "PE3", "PE3" to "PE4", "PE4" to "PE5")
      ComponentType.NEUTRAL_BAR_V,
      ComponentType.NEUTRAL_BAR_H -> listOf("N1" to "N2", "N2" to "N3", "N3" to "N4", "N4" to "N5")
      ComponentType.TERMINAL_BLOCK_2 -> listOf("A1" to "B1", "A2" to "B2")
      ComponentType.TERMINAL_BLOCK_3 -> listOf("A1" to "B1", "A2" to "B2", "A3" to "B3")
      ComponentType.TERMINAL_BLOCK_4 -> listOf("A1" to "B1", "A2" to "B2", "A3" to "B3", "A4" to "B4")
      ComponentType.TERMINAL_BLOCK_6 -> listOf("A1" to "B1", "A2" to "B2", "A3" to "B3", "A4" to "B4", "A5" to "B5", "A6" to "B6")
      ComponentType.TERMINAL_BLOCK_12 -> (1..12).map { "A$it" to "B$it" }

      ComponentType.CUSTOM_PHOTO -> {
        val def = comp.resolvedDef(customDefs) ?: return emptyList()
        when (def.role) {
          CustomComponentRole.BREAKER,
          CustomComponentRole.SWITCH_TOGGLE -> {
            if (comp.isOn) def.activeLinks.map { it.fromId to it.toId }
            else def.idleLinks.map { it.fromId to it.toId }
          }
          CustomComponentRole.PUSHBUTTON_MOMENTARY -> {
            if (comp.isOn || comp.isPressed) def.activeLinks.map { it.fromId to it.toId }
            else def.idleLinks.map { it.fromId to it.toId }
          }
          CustomComponentRole.CONTACTOR,
          CustomComponentRole.RELAY -> {
            if (coilEnergized) def.activeLinks.map { it.fromId to it.toId }
            else def.idleLinks.map { it.fromId to it.toId }
          }
          CustomComponentRole.TIMER -> {
            if (coilEnergized && timerTriggered) def.activeLinks.map { it.fromId to it.toId }
            else def.idleLinks.map { it.fromId to it.toId }
          }
          CustomComponentRole.OVERLOAD_RELAY -> {
            if (comp.isOn) def.activeLinks.map { it.fromId to it.toId }
            else def.idleLinks.map { it.fromId to it.toId }
          }
          CustomComponentRole.PASS_THROUGH -> {
            (def.idleLinks + def.activeLinks).map { it.fromId to it.toId }
          }
          CustomComponentRole.INDICATOR_LAMP,
          CustomComponentRole.MOTOR_LOAD -> emptyList()
        }
      }

      else -> emptyList()
    }
  }

  private fun isProtectiveBreaker(
    comp: PlacedComponent,
    customDefs: Map<String, CustomComponentDef>,
  ): Boolean {
    if (comp.type == ComponentType.CUSTOM_PHOTO) {
      return comp.resolvedDef(customDefs)?.role == CustomComponentRole.BREAKER
    }
    return when (comp.type) {
      ComponentType.MCB_1P, ComponentType.MCB_2P, ComponentType.MCB_3P, ComponentType.MCB_4P,
      ComponentType.MCB_1P_US, ComponentType.MCB_2P_US,
      ComponentType.RCD_1PN, ComponentType.RCD_2P, ComponentType.RCD_3P, ComponentType.RCD_4P,
      ComponentType.CHINT_RCBO_1PN, ComponentType.GFCI_OUTLET,
      ComponentType.FUSE_1P, ComponentType.FUSE_2P, ComponentType.FUSE_3P, ComponentType.FUSE_4P,
      ComponentType.MCCB, ComponentType.MPCB, ComponentType.MAIN_ELECTRICAL_PANEL -> true
      else -> false
    }
  }

  private fun isConflictingShort(a: PotentialSource, b: PotentialSource): Boolean {
    if (a == b || a == PotentialSource.NONE || b == PotentialSource.NONE) return false
    val acHots = setOf(PotentialSource.L1, PotentialSource.L2, PotentialSource.L3)
    val acReturns = setOf(PotentialSource.NEUTRAL, PotentialSource.PE)
    if (a in acHots && b in acHots) return true
    if ((a in acHots && b in acReturns) || (b in acHots && a in acReturns)) return true
    if ((a == PotentialSource.DC_POS_24V && b == PotentialSource.DC_NEG_0V) ||
      (b == PotentialSource.DC_POS_24V && a == PotentialSource.DC_NEG_0V)
    ) return true
    if ((a == PotentialSource.AC_24V && b in acReturns) || (b == PotentialSource.AC_24V && a in acReturns)) return true
    return false
  }

  private fun voltageBetween(a: NodePotential?, b: NodePotential?, phaseSystem: PhaseSystem): Float {
    if (a == null || b == null) return 0f
    if (a.source == PotentialSource.NONE || b.source == PotentialSource.NONE) return 0f
    if (a.source == b.source) return 0f

    val acPhases = setOf(PotentialSource.L1, PotentialSource.L2, PotentialSource.L3)
    if (a.source in acPhases && b.source in acPhases) {
      return phaseSystem.lineToLineV.toFloat()
    }
    if ((a.source in acPhases && b.source == PotentialSource.NEUTRAL) ||
      (b.source in acPhases && a.source == PotentialSource.NEUTRAL)
    ) {
      return phaseSystem.lineToNeutralV.toFloat()
    }
    if ((a.source == PotentialSource.DC_POS_24V && b.source == PotentialSource.DC_NEG_0V) ||
      (b.source == PotentialSource.DC_POS_24V && a.source == PotentialSource.DC_NEG_0V)
    ) {
      return 24f
    }
    if ((a.source == PotentialSource.AC_24V && b.source == PotentialSource.NEUTRAL) ||
      (b.source == PotentialSource.AC_24V && a.source == PotentialSource.NEUTRAL)
    ) {
      return 24f
    }
    return 0f
  }

  private fun voltmeterVoltageBetween(a: NodePotential?, b: NodePotential?, phaseSystem: PhaseSystem): Float {
    val base = voltageBetween(a, b, phaseSystem)
    if (base > 0f) return base
    if (a == null || b == null) return 0f
    val acPhases = setOf(PotentialSource.L1, PotentialSource.L2, PotentialSource.L3)
    if ((a.source in acPhases && b.source == PotentialSource.PE) ||
      (b.source in acPhases && a.source == PotentialSource.PE)
    ) {
      return phaseSystem.lineToNeutralV.toFloat()
    }
    return 0f
  }

  private fun threePhaseDirection(u: PotentialSource?, v: PotentialSource?, w: PotentialSource?): Int {
    val acPhases = setOf(PotentialSource.L1, PotentialSource.L2, PotentialSource.L3)
    if (u !in acPhases || v !in acPhases || w !in acPhases) return 0
    if (u == v || v == w || u == w) return 0
    val seq = listOf(u, v, w)
    return if (
      seq == listOf(PotentialSource.L1, PotentialSource.L2, PotentialSource.L3) ||
      seq == listOf(PotentialSource.L2, PotentialSource.L3, PotentialSource.L1) ||
      seq == listOf(PotentialSource.L3, PotentialSource.L1, PotentialSource.L2)
    ) 1 else -1
  }

  companion object {
    fun nodeKey(componentId: String, terminalId: String): String = "$componentId:$terminalId"
    fun clampVoltage(v: Float): Float = abs(v)
  }
}
