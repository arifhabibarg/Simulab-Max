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
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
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
private const val IMAGE_GEN_TIMEOUT_MS = 50_000L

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
      "x1000" to Schema.integer(description = "Integer X coordinate 0 (left image edge) to 1000 (right image edge) at the exact center of the physical metal screw/hole/pin"),
      "y1000" to Schema.integer(description = "Integer Y coordinate 0 (top image edge) to 1000 (bottom image edge) at the exact center of the physical metal screw/hole/pin"),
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

      CRITICAL RULES FOR TERMINAL COORDINATES (0..1000 PIXEL GRID):
      - Measure x1000 from 0 (very left pixel edge of image) to 1000 (very right pixel edge of image).
      - Measure y1000 from 0 (very top pixel edge of image) to 1000 (very bottom pixel edge of image).
      - Place EVERY (x1000, y1000) DEAD-CENTER on the physical circular metal screw head, dark cable-entry hole, or copper prong/pin itself — NEVER on the printed silkscreen number/text printed above or below the screw!
      - Example: if screw heads sit at y1000=620 and printed labels "98 97 96 95" sit at y1000=740, you MUST output y1000=620 (the screws), NOT 740!
      - Check the alignment of each row of terminals carefully (evenly spaced left-to-right columns share exact x1000 alignment; top row shares similar y1000; bottom row shares similar y1000).
      - Include ALL functional wiring terminals visible (e.g. 1/L1, 3/L2, 5/L3, 2/T1, 4/T2, 6/T3, A1, A2, NO/NC auxiliary contacts, 95-98, or 8-pin octal pins).
      - If duplicate coil pins appear top and bottom (like A1/A2 on NXC contactors), expose primary clearly visible coil screws cleanly once.
      - Classify tone carefully: LINE for power L/T poles, COIL for A1/A2/X1/X2/coil pins 2 & 7, NO for normally-open pins, NC for normally-closed pins, COMMON for COM/1/8/15, NEUTRAL for N, PE for earth.
      - STRICT INTERNAL SWITCHING LINK RULES BY ROLE:
        * Never include coilPinA <-> coilPinB inside idleLinks or activeLinks (coil winding is not a dead short).
        * BREAKER: idleLinks MUST be empty `[]`; activeLinks contain input-to-output poles (`1->2`, `3->4`, `5->6`, `N->N`).
        * OVERLOAD_RELAY: idleLinks contain `L1->T1`, `L2->T2`, `L3->T3` AND NC contact `95->96`; activeLinks (tripped state) MUST STILL keep `L1->T1`, `L2->T2`, `L3->T3`, DROP `95->96`, and CLOSE NO contact `97->98`. Never link `95-97` or `96-98`!
        * CONTACTOR / RELAY: idleLinks hold ONLY NC pairs (e.g. `21NC->22NC`, `1->4`); activeLinks hold main NO poles & NO aux pairs (e.g. `1L1->2T1`, `13NO->14NO`, `1->3`).
        * TIMER: idleLinks hold `15->16` (or `8->5`); activeLinks hold `15->18` (or `8->6`).
        * PUSHBUTTON_MOMENTARY: idleLinks hold NC `11->12`; activeLinks hold NO `23->24` (do not invert them!).
        * INDICATOR_LAMP / MOTOR_LOAD: both idleLinks and activeLinks MUST be empty `[]`.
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
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.MEDIUM)
  }

  private val fallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
  }

  private val imageBlockModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-nano-banana-2.1",
      generationConfig = generationConfig {
        responseModalities = listOf(ResponseModality.IMAGE)
      },
    )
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

  suspend fun generateCleanComponentBlock(
    inputBitmap: Bitmap,
    userHint: String = "",
  ): Result<Bitmap> {
    return try {
      val hintNote = if (userHint.isNotBlank()) {
        "Component note: ${userHint.trim()}."
      } else {
        ""
      }
      val prompt = content {
        image(inputBitmap)
        text(
          """
          Look carefully at this electrical hardware component photo.
          $hintNote
          Create a clean, crisp, front-facing flat 2D technical/CAD block graphic illustration of this exact electrical component on a solid pure white (#FFFFFF) background.
          - Straighten any tilt, rotation, or angled perspective so the device stands perfectly upright, level, and orthographic from the front.
          - Apply a clean industrial simulator CAD block look (sharp molded housing lines, crisp smooth shading, legible printed labels and ratings, clear switches/dials/LEDs, and every screw terminal hole / brass terminal screw clearly visible in its exact real position).
          - Remove all background objects, hands, loose wires, desk textures, and cast shadows — ONLY the component isolated cleanly on solid #FFFFFF pure white background.
          """.trimIndent(),
        )
      }
      val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
        imageBlockModel.generateContent(prompt)
      }
      val outBitmap = response.candidates.firstOrNull()
        ?.content?.parts
        ?.filterIsInstance<ImagePart>()
        ?.firstOrNull()
        ?.image
      if (outBitmap != null) {
        Result.success(outBitmap)
      } else {
        Result.failure(IllegalStateException("AI image generator did not return a component block image."))
      }
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "AI block image generation timed out", e)
      Result.failure(IllegalStateException("AI block rendering timed out. You can retry or detect pins directly on your photo.", e))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "AI block image generation failed", e)
      Result.failure(e)
    }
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
          Analyze this cropped, upright electrical component image.
          $hintClause
          Return the component metadata, exact integer (x1000, y1000) coordinates (0..1000 across the cropped image width/height) centered DEAD-ON every physical screw head, wire bore hole, or metal terminal pin (not on nearby printed text labels), plus internal switching logic (coilPinA/B, idleLinks, activeLinks).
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
            val rawRx = if (t.has("x1000")) {
              (t.optDouble("x1000", 500.0) / 1000.0).toFloat()
            } else {
              t.optDouble("rx", 0.5).toFloat()
            }.coerceIn(0.03f, 0.97f)
            val rawRy = if (t.has("y1000")) {
              (t.optDouble("y1000", 500.0) / 1000.0).toFloat()
            } else {
              t.optDouble("ry", 0.5).toFloat()
            }.coerceIn(0.03f, 0.97f)
            val (rx, ry) = refineTerminalCenterOnBitmap(bitmap, rawRx, rawRy)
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

      val rawIdleLinks = parseLinks("idleLinks")
      val rawActiveLinks = parseLinks("activeLinks")
      val (idleLinks, activeLinks) = sanitizeCustomComponentLinks(
        role = role,
        terminals = terminals,
        coilPinA = coilPinA,
        coilPinB = coilPinB,
        rawIdleLinks = rawIdleLinks,
        rawActiveLinks = rawActiveLinks,
      )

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

  private fun refineTerminalCenterOnBitmap(
    bitmap: Bitmap,
    rx: Float,
    ry: Float,
  ): Pair<Float, Float> {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 40 || h < 40) return rx to ry

    val cx0 = (rx * w).toInt().coerceIn(0, w - 1)
    val cy0 = (ry * h).toInt().coerceIn(0, h - 1)
    val radius = (minOf(w, h) * 0.042f).toInt().coerceIn(5, 18)
    val xStart = (cx0 - radius).coerceAtLeast(0)
    val xEnd = (cx0 + radius).coerceAtMost(w - 1)
    val yStart = (cy0 - radius).coerceAtLeast(0)
    val yEnd = (cy0 + radius).coerceAtMost(h - 1)
    val boxW = xEnd - xStart + 1
    val boxH = yEnd - yStart + 1
    if (boxW < 4 || boxH < 4) return rx to ry

    val pixels = IntArray(boxW * boxH)
    bitmap.getPixels(pixels, 0, boxW, xStart, yStart, boxW, boxH)

    var totalLuma = 0f
    var opaqueCount = 0
    for (p in pixels) {
      val a = (p ushr 24) and 0xFF
      if (a < 64) continue
      val r = (p ushr 16) and 0xFF
      val g = (p ushr 8) and 0xFF
      val b = p and 0xFF
      totalLuma += (r * 0.30f + g * 0.59f + b * 0.11f)
      opaqueCount++
    }
    if (opaqueCount < 9) return rx to ry
    val meanLuma = totalLuma / opaqueCount

    val radSq = (radius * radius).toFloat().coerceAtLeast(1f)
    var sumW = 0f
    var sumX = 0f
    var sumY = 0f
    for (ly in 0 until boxH) {
      val py = yStart + ly
      val dy = (py - cy0).toFloat()
      for (lx in 0 until boxW) {
        val px = xStart + lx
        val c = pixels[ly * boxW + lx]
        val a = (c ushr 24) and 0xFF
        if (a < 64) continue
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        val luma = r * 0.30f + g * 0.59f + b * 0.11f
        val darkness = (meanLuma - luma).coerceAtLeast(0f)
        // Brass/copper metallic warmth boost for copper blades/screws
        val copperWarmth = ((r - b).coerceAtLeast(0) * 0.35f)
        val feature = darkness + copperWarmth
        if (feature < 14f) continue
        val dx = (px - cx0).toFloat()
        val falloff = 1f / (1f + (dx * dx + dy * dy) / (radSq * 0.55f))
        val weight = feature * falloff
        sumW += weight
        sumX += px * weight
        sumY += py * weight
      }
    }

    if (sumW <= 1f) return rx to ry
    val targetX = (sumX / sumW).coerceIn((cx0 - radius * 0.7f), (cx0 + radius * 0.7f))
    val targetY = (sumY / sumW).coerceIn((cy0 - radius * 0.7f), (cy0 + radius * 0.7f))
    val outRx = (targetX / w).coerceIn(0.03f, 0.97f)
    val outRy = (targetY / h).coerceIn(0.03f, 0.97f)
    return outRx to outRy
  }

  companion object {
    internal fun sanitizeCustomComponentLinks(
      role: CustomComponentRole,
      terminals: List<TerminalSpec>,
      coilPinA: String?,
      coilPinB: String?,
      rawIdleLinks: List<CustomLinkPair>,
      rawActiveLinks: List<CustomLinkPair>,
    ): Pair<List<CustomLinkPair>, List<CustomLinkPair>> {
      val validIds = terminals.map { it.id }.toSet()
      val coilPair = if (coilPinA != null && coilPinB != null) setOf(coilPinA, coilPinB) else null

      fun cleanList(list: List<CustomLinkPair>): List<CustomLinkPair> {
        val seen = mutableSetOf<Set<String>>()
        return list.filter { link ->
          if (link.fromId == link.toId) return@filter false
          if (link.fromId !in validIds || link.toId !in validIds) return@filter false
          val pairSet = setOf(link.fromId, link.toId)
          if (coilPair != null && pairSet == coilPair) return@filter false
          seen.add(pairSet)
        }
      }

      val cleanIdle = cleanList(rawIdleLinks)
      val cleanActive = cleanList(rawActiveLinks)

      return when (role) {
        CustomComponentRole.INDICATOR_LAMP,
        CustomComponentRole.MOTOR_LOAD -> emptyList<CustomLinkPair>() to emptyList()

        CustomComponentRole.BREAKER -> emptyList<CustomLinkPair>() to cleanActive

        CustomComponentRole.OVERLOAD_RELAY -> {
          val powerPairs = listOf("L1" to "T1", "L2" to "T2", "L3" to "T3", "1L1" to "2T1", "3L2" to "4T2", "5L3" to "6T3")
            .filter { (a, b) -> a in validIds && b in validIds }
            .map { (a, b) -> CustomLinkPair(a, b) }
          val has95 = "95" in validIds
          val has96 = "96" in validIds
          val has97 = "97" in validIds
          val has98 = "98" in validIds

          val fixedIdle = if (has95 && has96) {
            (cleanIdle.filterNot { setOf(it.fromId, it.toId) == setOf("97", "98") } + CustomLinkPair("95", "96") + powerPairs)
              .distinctBy { setOf(it.fromId, it.toId) }
          } else {
            (cleanIdle + powerPairs).distinctBy { setOf(it.fromId, it.toId) }
          }

          val fixedActive = if (has97 && has98) {
            (cleanActive.filterNot { setOf(it.fromId, it.toId) == setOf("95", "96") } + CustomLinkPair("97", "98") + powerPairs)
              .distinctBy { setOf(it.fromId, it.toId) }
          } else {
            (cleanActive.filterNot { setOf(it.fromId, it.toId) == setOf("95", "96") } + powerPairs)
              .distinctBy { setOf(it.fromId, it.toId) }
          }
          fixedIdle to fixedActive
        }

        else -> cleanIdle to cleanActive
      }
    }
  }
}
