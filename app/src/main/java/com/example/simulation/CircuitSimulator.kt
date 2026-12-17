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

  fun reset() {
    timerElapsed.clear()
    timerOffHoldRemaining.clear()
    twinPhaseState.clear()
    trippedByShort.clear()
    lastEnergizedCoils.clear()
    lastSmpsActive.clear()
    lastTransformerActive.clear()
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
    val compById = components.associateBy { it.id }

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

    // Seed iterative coil/source state from previous tick so self-holding (latching) NO contacts persist after momentary release
    val energizedCoils = lastEnergizedCoils.toMutableSet()
    val timerTriggered = mutableSetOf<String>()
    val timerProgress = mutableMapOf<String, Float>()
    val smpsActive = lastSmpsActive.toMutableSet()
    val transformerActive = lastTransformerActive.toMutableSet()

    var nodePotentials = mapOf<String, NodePotential>()
    var faultMessage: String? = null

    // Multi-pass fixed-point evaluation (resolves latching, interlocking, cascades)
    val maxPasses = 10
    for (pass in 0 until maxPasses) {
      val prevCoils = energizedCoils.toSet()
      val prevSmps = smpsActive.toSet()
      val prevXfmr = transformerActive.toSet()

      val adj = mutableMapOf<String, MutableSet<String>>()
      wireAdj.forEach { (k, v) -> adj[k] = v.toMutableSet() }

      // Add internal conductive edges for each component
      for (comp in components) {
        val isTripped = comp.id in trippedByShort
        val coilHot = comp.id in energizedCoils
        val tTriggered = comp.id in timerTriggered
        val edges = getInternalConductiveEdges(
          comp = comp,
          coilEnergized = coilHot,
          timerTriggered = tTriggered,
          isTripped = isTripped,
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

      if (shortDetected) {
        faultMessage = shortReason
        // Auto-trip the first closed protective breaker/fuse/RCD/MPCB in the circuit
        val activeBreaker = components.firstOrNull {
          it.id !in trippedByShort && it.isOn && isProtectiveBreaker(it, customDefs)
        }
        if (activeBreaker != null) {
          trippedByShort.add(activeBreaker.id)
          energizedCoils.clear()
          continue // Re-solve immediately after tripping!
        } else {
          energizedCoils.clear()
          smpsActive.clear()
          transformerActive.clear()
          break
        }
      }

      // Evaluate coils, SMPS, and control transformers
      energizedCoils.clear()
      smpsActive.clear()
      transformerActive.clear()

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
            if (p1 == PotentialSource.DC_POS_24V && p2 == PotentialSource.DC_NEG_0V) {
              energizedCoils.add(comp.id)
            }
          }
          ComponentType.SSR_AC,
          ComponentType.SSR_DC,
          ComponentType.THREE_PHASE_SSR -> {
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
          ComponentType.SMPS -> {
            val v = voltageBetween(
              nodePotentials[nodeKey(comp.id, "L")],
              nodePotentials[nodeKey(comp.id, "N")],
              phaseSystem,
            )
            if (v >= 100f) smpsActive.add(comp.id)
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
            if (v220 >= 100f || v380 >= 100f) transformerActive.add(comp.id)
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

      // Check timers on pass 0 before recomputing contacts if already timed out
      for (comp in components) {
        if (comp.type == ComponentType.ON_DELAY_TIMER ||
          comp.type == ComponentType.CHINT_STAR_DELTA_TIMER ||
          comp.type == ComponentType.TIMER_AH3_3 ||
          comp.resolvedDef(customDefs)?.role == CustomComponentRole.TIMER
        ) {
          val elapsed = timerElapsed[comp.id] ?: 0f
          if (comp.id in energizedCoils && elapsed >= comp.timerSeconds) {
            timerTriggered.add(comp.id)
          }
        } else if (comp.type == ComponentType.OFF_DELAY_TIMER) {
          val hold = timerOffHoldRemaining[comp.id] ?: 0f
          if (comp.id in energizedCoils || hold > 0f) {
            timerTriggered.add(comp.id)
          }
        } else if (comp.type == ComponentType.TWIN_TIMER_RELAY) {
          if (comp.id in energizedCoils && (twinPhaseState[comp.id] == true)) {
            timerTriggered.add(comp.id)
          }
        }
      }

      if (pass > 0 && energizedCoils == prevCoils && smpsActive == prevSmps && transformerActive == prevXfmr) {
        break
      }
    }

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
            var next = (timerElapsed[comp.id] ?: 0f) + dtSeconds
            if (next >= target) {
              next -= target
              twinPhaseState[comp.id] = !(twinPhaseState[comp.id] ?: false)
            }
            timerElapsed[comp.id] = next
            timerProgress[comp.id] = (next / target).coerceIn(0f, 1f)
            if (twinPhaseState[comp.id] == true) timerTriggered.add(comp.id)
          } else {
            timerElapsed[comp.id] = 0f
            timerProgress[comp.id] = 0f
            twinPhaseState[comp.id] = false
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
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "A1")],
            nodePotentials[nodeKey(comp.id, "A2")],
            phaseSystem,
          )
          if (v >= 12f) {
            energizedComponents.add(comp.id)
            totalLoadAmps += 0.5f
          }
        }
        ComponentType.THREE_PHASE_MOTOR,
        ComponentType.VIBRATION_MOTOR -> {
          val u = nodePotentials[nodeKey(comp.id, "U")]?.source
          val v = nodePotentials[nodeKey(comp.id, "V")]?.source
          val w = nodePotentials[nodeKey(comp.id, "W")]?.source
          val dir = threePhaseDirection(u, v, w)
          if (dir != 0) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = dir
            totalLoadAmps += 4.8f
          }
        }
        ComponentType.THREE_PHASE_MOTOR_6T -> {
          val u1 = nodePotentials[nodeKey(comp.id, "U1")]?.source
          val v1 = nodePotentials[nodeKey(comp.id, "V1")]?.source
          val w1 = nodePotentials[nodeKey(comp.id, "W1")]?.source
          val dir = threePhaseDirection(u1, v1, w1)
          // Also verify winding return (either W2/U2/V2 shorted together in Star, or fed opposite phase in Delta)
          val w2 = nodePotentials[nodeKey(comp.id, "W2")]?.source
          val u2 = nodePotentials[nodeKey(comp.id, "U2")]?.source
          val v2 = nodePotentials[nodeKey(comp.id, "V2")]?.source
          val isStarConnected = isTerminalClusterWired(comp.id, listOf("W2", "U2", "V2"), wires)
          val isDeltaConnected = (w2 != null && u2 != null && v2 != null && w2 != u2 && u2 != v2 && w2 != v2)
          if (dir != 0 && (isStarConnected || isDeltaConnected)) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = if (isDeltaConnected) dir * 2 else dir
            totalLoadAmps += if (isDeltaConnected) 7.4f else 2.8f
          }
        }
        ComponentType.TWO_SPEED_MOTOR -> {
          val dirLow = threePhaseDirection(
            nodePotentials[nodeKey(comp.id, "U1")]?.source,
            nodePotentials[nodeKey(comp.id, "V1")]?.source,
            nodePotentials[nodeKey(comp.id, "W1")]?.source,
          )
          val dirHigh = threePhaseDirection(
            nodePotentials[nodeKey(comp.id, "U2")]?.source,
            nodePotentials[nodeKey(comp.id, "V2")]?.source,
            nodePotentials[nodeKey(comp.id, "W2")]?.source,
          )
          if (dirHigh != 0) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = dirHigh * 2
            totalLoadAmps += 6.2f
          } else if (dirLow != 0) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = dirLow
            totalLoadAmps += 3.5f
          }
        }
        ComponentType.DC_MOTOR -> {
          val pos = nodePotentials[nodeKey(comp.id, "POS")]?.source
          val neg = nodePotentials[nodeKey(comp.id, "NEG")]?.source
          if (pos == PotentialSource.DC_POS_24V && neg == PotentialSource.DC_NEG_0V) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = 1
            totalLoadAmps += 2.2f
          } else if (pos == PotentialSource.DC_NEG_0V && neg == PotentialSource.DC_POS_24V) {
            energizedComponents.add(comp.id)
            motorStates[comp.id] = -1
            totalLoadAmps += 2.2f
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
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "V1")],
            nodePotentials[nodeKey(comp.id, "V2")],
            phaseSystem,
          )
          meterReadings[comp.id] = MeterReading(volts = v)
          if (v > 0f) energizedComponents.add(comp.id)
        }
        ComponentType.AMMETER_AC,
        ComponentType.CHINT_DIGITAL_AMMETER -> {
          val p1 = nodePotentials[nodeKey(comp.id, "A1")]
          val isLive = p1?.isHot == true && totalLoadAmps > 0f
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
          val loadPassed = nodePotentials[nodeKey(comp.id, "LOUT")]?.isHot == true
          val amps = if (loadPassed && totalLoadAmps > 0f) totalLoadAmps else 0f
          val prevKwh = kwhTotals[comp.id] ?: 0.0
          val nextKwh = prevKwh + (v * amps / 1000.0) * (dtSeconds / 3600.0) * 60.0 // Scaled slightly for visible counter
          kwhTotals[comp.id] = nextKwh
          meterReadings[comp.id] = MeterReading(volts = v, amps = amps, kwh = nextKwh)
          if (v > 0f) energizedComponents.add(comp.id)
        }
        ComponentType.ENERGY_METER_3PH -> {
          val v = voltageBetween(
            nodePotentials[nodeKey(comp.id, "L1IN")],
            nodePotentials[nodeKey(comp.id, "L2IN")],
            phaseSystem,
          )
          val loadPassed = nodePotentials[nodeKey(comp.id, "L1OUT")]?.isHot == true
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

    lastEnergizedCoils.clear()
    lastEnergizedCoils.addAll(energizedCoils)
    lastSmpsActive.clear()
    lastSmpsActive.addAll(smpsActive)
    lastTransformerActive.clear()
    lastTransformerActive.addAll(transformerActive)

    return SimulationSnapshot(
      isRunning = true,
      nodePotentials = nodePotentials,
      energizedWires = energizedWires,
      energizedComponents = energizedComponents,
      motorStates = motorStates,
      meterReadings = meterReadings,
      timerProgress = timerProgress,
      timerTriggered = timerTriggered,
      trippedComponents = trippedByShort.toSet(),
      faultMessage = faultMessage,
    )
  }

  private fun isTerminalClusterWired(compId: String, terminals: List<String>, wires: List<Wire>): Boolean {
    val targetNodes = terminals.map { nodeKey(compId, it) }.toSet()
    val adj = mutableMapOf<String, MutableSet<String>>()
    for (w in wires) {
      val a = nodeKey(w.fromComponentId, w.fromTerminalId)
      val b = nodeKey(w.toComponentId, w.toTerminalId)
      adj.getOrPut(a) { mutableSetOf() }.add(b)
      adj.getOrPut(b) { mutableSetOf() }.add(a)
    }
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
    customDefs: Map<String, CustomComponentDef> = emptyMap(),
  ): List<Pair<String, String>> {
    if (isTripped) {
      // Tripped overload relay opens 95-96 and closes 97-98
      if (comp.type == ComponentType.OVERLOAD_RELAY) {
        return listOf("97" to "98")
      }
      return emptyList()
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

      ComponentType.E_STOP,
      ComponentType.PUSHBUTTON_LATCHING_RED,
      ComponentType.PUSHBUTTON_LATCHING_GREEN,
      ComponentType.SELECTOR_SWITCH -> {
        val active = comp.isOn || comp.isPressed
        if (active) listOf("23" to "24") else listOf("11" to "12")
      }

      ComponentType.PUSHBUTTON_MOMENTARY_RED,
      ComponentType.PUSHBUTTON_MOMENTARY_GREEN,
      ComponentType.CHINT_ILLUMINATED_PB,
      ComponentType.PUSHBUTTON_STATION_2 -> {
        val active = comp.isPressed || comp.isOn
        if (active) listOf("23" to "24") else listOf("11" to "12")
      }

      ComponentType.PUSHBUTTON_STATION_3 -> {
        when (comp.selectorPosition) {
          1 -> listOf("11" to "12", "23" to "24")
          2 -> listOf("11" to "12", "33" to "34")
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

      ComponentType.TIME_SWITCH -> if (comp.isOn) listOf("L" to "L1", "N" to "N1") else listOf("N" to "N1")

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
        if (comp.isOn) base + ("97" to "98") else base + ("95" to "96") // isOn = manually tested/tripped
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
      ComponentType.NPN_PROX_NO, ComponentType.PNP_PROX_NO ->
        if (comp.isOn) listOf("POS" to "OUT") else emptyList()
      ComponentType.NPN_PROX_NC, ComponentType.PNP_PROX_NC ->
        if (!comp.isOn) listOf("POS" to "OUT") else emptyList()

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
      ComponentType.CHINT_RCBO_1PN,
      ComponentType.FUSE_1P, ComponentType.FUSE_2P, ComponentType.FUSE_3P, ComponentType.FUSE_4P,
      ComponentType.MCCB, ComponentType.MPCB -> true
      else -> false
    }
  }

  private fun isConflictingShort(a: PotentialSource, b: PotentialSource): Boolean {
    if (a == b || a == PotentialSource.NONE || b == PotentialSource.NONE) return false
    // N and PE touching is a trip-like ground fault or neutral-earth bond; treat L vs L, L vs N, L vs PE, DC+ vs DC- as short!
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
    if ((a.source in acPhases && b.source == PotentialSource.PE) ||
      (b.source in acPhases && a.source == PotentialSource.PE)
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
