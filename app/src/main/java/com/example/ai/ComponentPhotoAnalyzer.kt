package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.CustomComponentRole
import com.example.model.CustomLinkPair
import com.example.model.TerminalSpec
import com.example.model.TerminalTone
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "ComponentAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
  "unavailable",
  "overloaded",
  "high demand",
  "resource exhausted",
  "resource_exhausted",
  "quota",
  "rate limit",
  "too many requests",
  "deadline exceeded",
)

data class AnalyzedComponentDraft(
  val displayName: String,
  val modelLabel: String,
  val shortPrefix: String,
  val role: CustomComponentRole,
  val description: String,
  val terminals: List<TerminalSpec>,
  val coilPinA: String?,
  val coilPinB: String?,
  val idleLinks: List<CustomLinkPair>,
  val activeLinks: List<CustomLinkPair>,
  val timerSecondsDefault: Float,
)

class ComponentPhotoAnalyzer {

  private val linkSchema = Schema.obj(
    properties = mapOf(
      "fromId" to Schema.string(description = "First terminal id matching terminals[].id"),
      "toId" to Schema.string(description = "Second terminal id matching terminals[].id"),
    ),
  )

  private val terminalSchema = Schema.obj(
    properties = mapOf(
      "id" to Schema.string(description = "Unique short ID without slashes or spaces, e.g. 1L1, A1, 95, 1, 2"),
      "label" to Schema.string(description = "Silkscreen terminal label printed on hardware, e.g. 1/L1, A1, 13NO, 95, 1"),
      "rx" to Schema.double(description = "Normalized horizontal center 0.0 (left image edge) to 1.0 (right image edge) of this screw/lug terminal"),
      "ry" to Schema.double(description = "Normalized vertical center 0.0 (top image edge) to 1.0 (bottom image edge) of this screw/lug terminal"),
      "tone" to Schema.enumeration(
        values = listOf("LINE", "NEUTRAL", "PE", "NC", "NO", "COIL", "COMMON"),
        description = "Functional terminal color category",
      ),
    ),
  )

  private val analysisSchema = Schema.obj(
    properties = mapOf(
      "displayName" to Schema.string(description = "Clear component title, e.g. CHINT NXC-65 Contactor or 8-Pin Relay"),
      "modelLabel" to Schema.string(description = "Exact visible brand & model or rating, e.g. CHINT NC2-150 or AH3-3 0-30s"),
      "shortPrefix" to Schema.string(description = "1-3 uppercase letters for schematic tag, e.g. KM, QF, KA, KT, FR, SB, M, HL"),
      "role" to Schema.enumeration(
        values = CustomComponentRole.entries.map { it.name },
        description = "Best matching functional electrical role",
      ),
      "description" to Schema.string(description = "Brief helpful summary of terminal wiring & function"),
      "coilPinA" to Schema.string(description = "First coil power terminal id (e.g. A1 or 2) if coil exists", nullable = true),
      "coilPinB" to Schema.string(description = "Second coil power terminal id (e.g. A2 or 7) if coil exists", nullable = true),
      "timerSecondsDefault" to Schema.double(description = "Default delay seconds if TIMER, else 3.0"),
      "terminals" to Schema.array(
        items = terminalSchema,
        description = "Every visible electrical wire screw/lug/blade terminal in the image with accurate rx/ry positions",
      ),
      "idleLinks" to Schema.array(
        items = linkSchema,
        description = "Terminal pairs internally connected when idle/unpowered/not-tripped (e.g. NC contacts like 21NC-22NC or 95-96)",
      ),
      "activeLinks" to Schema.array(
        items = linkSchema,
        description = "Terminal pairs internally connected when coil energized or breaker/switch toggled ON (e.g. 1L1-2T1, 13NO-14NO)",
      ),
    ),
    optionalProperties = listOf("coilPinA", "coilPinB", "timerSecondsDefault"),
  )

  private val sharedSystemInstruction = content {
    text(
      """
      You are an expert industrial electrical panel engineer & computer-vision specialist.
      Analyze photos of real electrical hardware (MCBs, contactors, relays, timers, overload relays,
      pushbuttons, switches, pilot lamps, terminal blocks, meters, motors) so a wiring simulator can
      place interactive screw/wire connection points directly on the exact screw terminals visible in the photo.

      CRITICAL RULES FOR TERMINAL COORDINATES:
      - rx is normalized X from 0.0 (left edge of image) to 1.0 (right edge of image).
      - ry is normalized Y from 0.0 (top edge of image) to 1.0 (bottom edge of image).
      - Place every (rx, ry) precisely at the CENTER of the physical metal screw head / lug hole / wiring pin in the photo.
      - Include ALL functional wiring terminals visible (e.g. 1/L1, 3/L2, 5/L3, 2/T1, 4/T2, 6/T3, A1, A2, NO/NC auxiliary contacts, 95-98, or 8-pin octal numbers 1..8).
      - If duplicate coil pins appear top and bottom (like A1/A2 on NXC contactors), pick the primary clearly visible coil screws or expose top A1/A2 once cleanly.
      - Classify tone carefully: LINE for power L/T poles, COIL for A1/A2/X1/X2/coil pins 2 & 7, NO for normally-open pins, NC for normally-closed pins, COMMON for COM/1/8/15, NEUTRAL for N, PE for earth.
      - Ensure idleLinks and activeLinks only reference valid IDs present in terminals[].
      """.trimIndent(),
    )
  }

  private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
          thinkingLevel = level
        }
      },
      systemInstruction = sharedSystemInstruction,
    )

  private val primaryModel by lazy {
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

  private val fallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
  }

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(
    block: suspend (GenerativeModel) -> T,
  ): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(TAG, "Primary model hit transient error; falling back", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
  }

  suspend fun analyzePhoto(
    bitmap: Bitmap,
    userHint: String = "",
  ): Result<AnalyzedComponentDraft> {
    return try {
      val hintClause = if (userHint.isNotBlank()) {
        "User note/hint about this component: ${userHint.trim()}."
      } else {
        "Identify the electrical component automatically from the markings, screws, and shape."
      }
      val prompt = content {
        image(bitmap)
        text(
          """
          Analyze this electrical component photo.
          $hintClause
          Return the component metadata, exact normalized (rx, ry) terminal coordinates centered on every screw/lug/wire terminal visible in the image, and its internal switching logic (coilPinA/B, idleLinks, activeLinks).
          """.trimIndent(),
        )
      }

      val jsonString = runWithFallback { model ->
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
          val delta = chunk.text
          if (!delta.isNullOrEmpty()) {
            buffer.append(delta)
          }
        }
        buffer.toString()
      }

      if (jsonString.isBlank()) {
        return Result.failure(IllegalStateException("AI returned an empty analysis response."))
      }

      val obj = JSONObject(jsonString)
      val displayName = obj.optString("displayName").trim().ifBlank { "Custom Component" }.take(40)
      val modelLabel = obj.optString("modelLabel").trim().ifBlank { displayName }.take(40)
      val shortPrefix = obj.optString("shortPrefix").trim()
        .uppercase()
        .filter { it.isLetterOrDigit() }
        .ifBlank { "K" }
        .take(4)
      val roleName = obj.optString("role").trim()
      val role = enumValues<CustomComponentRole>().firstOrNull { it.name == roleName }
        ?: CustomComponentRole.PASS_THROUGH
      val description = obj.optString("description").trim()
        .ifBlank { "AI-analyzed custom electrical component." }
        .take(180)
      val timerSec = obj.optDouble("timerSecondsDefault", 3.0).toFloat().coerceIn(0.5f, 30f)

      val rawTerminals = obj.optJSONArray("terminals")
      val usedIds = mutableSetOf<String>()
      val terminals = buildList {
        if (rawTerminals != null) {
          for (i in 0 until rawTerminals.length()) {
            val t = rawTerminals.optJSONObject(i) ?: continue
            val baseId = t.optString("id").trim()
              .replace(Regex("[^A-Za-z0-9_\\-]"), "")
              .ifBlank { "T${i + 1}" }
            var uniqueId = baseId
            var suffix = 2
            while (uniqueId in usedIds) {
              uniqueId = "${baseId}_$suffix"
              suffix++
            }
            usedIds += uniqueId
            val label = t.optString("label").trim().ifBlank { uniqueId }.take(10)
            val rx = t.optDouble("rx", 0.5).toFloat().coerceIn(0.03f, 0.97f)
            val ry = t.optDouble("ry", 0.5).toFloat().coerceIn(0.03f, 0.97f)
            val tone = enumValues<TerminalTone>().firstOrNull { it.name == t.optString("tone") }
              ?: TerminalTone.LINE
            add(TerminalSpec(id = uniqueId, label = label, rx = rx, ry = ry, tone = tone))
          }
        }
      }

      if (terminals.isEmpty()) {
        return Result.failure(IllegalStateException("Could not detect any wiring terminals in this photo."))
      }

      val validIdSet = terminals.map { it.id }.toSet()
      val coilPinA = obj.optString("coilPinA").trim().takeIf { it in validIdSet }
      val coilPinB = obj.optString("coilPinB").trim().takeIf { it in validIdSet && it != coilPinA }

      fun parseLinks(key: String): List<CustomLinkPair> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        return buildList {
          for (i in 0 until arr.length()) {
            val l = arr.optJSONObject(i) ?: continue
            val a = l.optString("fromId").trim()
            val b = l.optString("toId").trim()
            if (a in validIdSet && b in validIdSet && a != b) {
              add(CustomLinkPair(a, b))
            }
          }
        }
      }

      val idleLinks = parseLinks("idleLinks")
      val activeLinks = parseLinks("activeLinks")

      Result.success(
        AnalyzedComponentDraft(
          displayName = displayName,
          modelLabel = modelLabel,
          shortPrefix = shortPrefix,
          role = role,
          description = description,
          terminals = terminals,
          coilPinA = coilPinA,
          coilPinB = coilPinB,
          idleLinks = idleLinks,
          activeLinks = activeLinks,
          timerSecondsDefault = timerSec,
        ),
      )
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "Component photo analysis timed out", e)
      Result.failure(IllegalStateException("Analysis timed out. Please check your connection and try again.", e))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Component photo analysis failed", e)
      Result.failure(e)
    }
  }
}
