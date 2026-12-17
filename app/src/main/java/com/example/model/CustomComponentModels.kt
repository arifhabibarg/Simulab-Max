package com.example.model

import org.json.JSONArray
import org.json.JSONObject

enum class CustomComponentRole(
  val title: String,
  val isInteractiveToggle: Boolean = false,
  val isMomentary: Boolean = false,
  val hasTimer: Boolean = false,
) {
  BREAKER("Breaker / MCB / RCD", isInteractiveToggle = true),
  CONTACTOR("Magnetic Contactor"),
  RELAY("Control Relay"),
  TIMER("On-Delay Timer Relay", hasTimer = true),
  SWITCH_TOGGLE("Toggle / Selector Switch", isInteractiveToggle = true),
  PUSHBUTTON_MOMENTARY("Momentary Pushbutton", isInteractiveToggle = true, isMomentary = true),
  OVERLOAD_RELAY("Thermal Overload Relay", isInteractiveToggle = true),
  INDICATOR_LAMP("Indicator / Pilot Lamp"),
  MOTOR_LOAD("Motor / Inductive Load"),
  PASS_THROUGH("Terminal Block / Socket / Passive"),
}

data class CustomLinkPair(
  val fromId: String,
  val toId: String,
)

data class CustomComponentDef(
  val id: String,
  val displayName: String,
  val modelLabel: String,
  val shortPrefix: String,
  val role: CustomComponentRole,
  val description: String,
  val widthDp: Float,
  val heightDp: Float,
  val imagePath: String,
  val terminals: List<TerminalSpec>,
  val coilPinA: String? = null,
  val coilPinB: String? = null,
  val idleLinks: List<CustomLinkPair> = emptyList(),
  val activeLinks: List<CustomLinkPair> = emptyList(),
  val timerSecondsDefault: Float = 3.0f,
  val createdAtMillis: Long = System.currentTimeMillis(),
) {
  fun encodeTerminalsJson(): String {
    val arr = JSONArray()
    terminals.forEach { t ->
      arr.put(
        JSONObject().apply {
          put("id", t.id)
          put("label", t.label)
          put("rx", t.rx.toDouble())
          put("ry", t.ry.toDouble())
          put("tone", t.tone.name)
        },
      )
    }
    return arr.toString()
  }

  fun encodeLinksJson(links: List<CustomLinkPair>): String {
    val arr = JSONArray()
    links.forEach { link ->
      arr.put(
        JSONObject().apply {
          put("fromId", link.fromId)
          put("toId", link.toId)
        },
      )
    }
    return arr.toString()
  }

  companion object {
    fun decodeTerminalsJson(json: String): List<TerminalSpec> = runCatching {
      val arr = JSONArray(json)
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.getJSONObject(i)
          val id = o.optString("id").trim().ifBlank { "T${i + 1}" }
          val label = o.optString("label").trim().ifBlank { id }
          val rx = o.optDouble("rx", 0.5).toFloat().coerceIn(0.02f, 0.98f)
          val ry = o.optDouble("ry", 0.5).toFloat().coerceIn(0.02f, 0.98f)
          val tone = enumValues<TerminalTone>().firstOrNull { it.name == o.optString("tone") }
            ?: TerminalTone.LINE
          add(TerminalSpec(id = id, label = label, rx = rx, ry = ry, tone = tone))
        }
      }
    }.getOrDefault(emptyList())

    fun decodeLinksJson(json: String): List<CustomLinkPair> = runCatching {
      val arr = JSONArray(json)
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.getJSONObject(i)
          val a = o.optString("fromId").trim()
          val b = o.optString("toId").trim()
          if (a.isNotBlank() && b.isNotBlank() && a != b) {
            add(CustomLinkPair(a, b))
          }
        }
      }
    }.getOrDefault(emptyList())
  }
}
