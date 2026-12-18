package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.CustomComponentRole
import com.example.model.CustomLinkPair
import com.example.model.TerminalSpec
import com.example.model.TerminalTone
import com.example.ui.canvas.CustomComponentImageStore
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
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "ComponentAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val IMAGE_GEN_FALLBACK_TIMEOUT_MS = 45_000L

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
      "detectedSchematicNotes" to Schema.string(
        description = "First inspect and summarize visible brand/type, coil terminals, printed wiring schematic, and every NO/NC/COM/Power pair seen on the housing",
      ),
      "displayName" to Schema.string(description = "Clear component title, e.g. CHINT NXC-65 Contactor or 8-Pin On-Delay Timer"),
      "modelLabel" to Schema.string(description = "Exact visible brand & model or rating, e.g. CHINT NC2-150 or AH3-3 0-30s"),
      "shortPrefix" to Schema.string(description = "1-3 uppercase letters for schematic tag, e.g. KM, QF, KA, KT, FR, SB, M, HL"),
      "role" to Schema.enumeration(
        values = CustomComponentRole.entries.map { it.name },
        description = "Best matching functional electrical role determined autonomously from hardware visuals and markings",
      ),
      "description" to Schema.string(description = "Brief helpful summary of terminal wiring, NC/NO behavior & electrical function"),
      "coilPinA" to Schema.string(description = "First coil power terminal id (e.g. A1 or 2) if coil exists", nullable = true),
      "coilPinB" to Schema.string(description = "Second coil power terminal id (e.g. A2 or 7) if coil exists", nullable = true),
      "timerSecondsDefault" to Schema.double(description = "Default delay seconds if TIMER, else 3.0"),
      "terminals" to Schema.array(
        items = terminalSchema,
        description = "Every visible electrical wire screw/lug/blade terminal in the final displayed image with accurate x1000/y1000 positions",
      ),
      "idleLinks" to Schema.array(
        items = linkSchema,
        description = "Terminal pairs internally connected when idle/unpowered/not-tripped (ALL NC contacts such as 21-22, 11-12, 15-16, 95-96, COM-NC)",
      ),
      "activeLinks" to Schema.array(
        items = linkSchema,
        description = "Terminal pairs internally connected when coil energized, timer triggered, or breaker/switch/button ON (power poles 1L1-2T1, 1-2 breaker, NO contacts 13-14, 23-24, 15-18, 97-98, COM-NO)",
      ),
    ),
    optionalProperties = listOf("coilPinA", "coilPinB", "timerSecondsDefault"),
  )

  private val sharedSystemInstruction = content {
    text(
      """
      You are an expert industrial electrical panel engineer & computer-vision specialist.
      Analyze real electrical hardware photos AUTONOMOUSLY — never assume the user typed any explanation.
      Even with ZERO text hint, you MUST accurately identify:
      1) Exactly what component it is (MCB, RCCB, MCCB, Contactor, Relay, On/Off-Delay Timer, Thermal Overload Relay, Pushbutton, Selector Switch, Toggle/Limit/Float Switch, Indicator Lamp, Motor, Sensor, Meter, Terminal Block).
      2) Every physical wire screw / terminal bore / blade pin visible on the device and its exact dead-center (x1000, y1000) coordinate on the target display image.
      3) The exact internal switching topology (coil pins + idle NC connections + active NO/power connections) based on printed schematics, IEC/NEMA terminal numbers, NO/NC labels, and standard hardware construction.

      CRITICAL RULES FOR TERMINAL COORDINATES (0..1000 PIXEL GRID):
      - Measure x1000 from 0 (very left pixel edge of target image) to 1000 (very right pixel edge of target image).
      - Measure y1000 from 0 (very top pixel edge of target image) to 1000 (very bottom pixel edge of target image).
      - Place EVERY (x1000, y1000) DEAD-CENTER on the physical circular metal screw head, dark cable-entry bore, or copper pin itself — NEVER on the printed silkscreen number printed beside/above/below the screw!
      - Check grid alignment carefully: terminals in the same horizontal screw bay share consistent y1000; columns align cleanly left-to-right.
      - Classify tone carefully: LINE for power L/T poles, COIL for A1/A2/coil pins 2 & 7 (or 2 & 10), NO for normally-open pins, NC for normally-closed pins, COMMON for COM/1/8/15/11, NEUTRAL for N, PE for earth/ground.

      STRICT AUTONOMOUS NO/NC & SWITCHING LINK RULES:
      - Read any printed schematic diagram or terminal legends ("NO", "NC", "COM", "C", "A1", "A2", "L1", "T1", "95", "96", "97", "98", "15", "16", "18") FIRST in detectedSchematicNotes.
      - Apply universal IEC 60947-5-1 & NEMA terminal pairing rules:
        * Never include coilPinA <-> coilPinB inside idleLinks or activeLinks (coil winding is a load, never a shorted wire!).
        * Pairs ending in `1-2` (e.g. `11-12`, `21-22`, `31-32`, `41-42`, `1-2` labeled NC) -> NC (`idleLinks`).
        * Pairs ending in `3-4` (e.g. `13-14`, `23-24`, `33-34`, `43-44`, `3-4` labeled NO) -> NO (`activeLinks`).
        * Changeover SPDT / Timers / Relays (`15-16-18`, `25-26-28`, `COM-NC-NO`, `C-NC-NO`):
          - `idleLinks`: `15->16`, `25->26`, `COM->NC`.
          - `activeLinks`: `15->18`, `25->28`, `COM->NO`.
        * 8-Pin Octal Relay/Timer (pins `1..8`): typically `coilPinA="2"`, `coilPinB="7"`, `idleLinks`: `1->4`, `8->5`, `activeLinks`: `1->3`, `8->6`.
        * 11-Pin Octal Relay/Timer: typically `coilPinA="2"`, `coilPinB="10"`, `idleLinks`: `1->4`, `6->5`, `11->8`, `activeLinks`: `1->3`, `6->7`, `11->9`.
        * BREAKER (MCB/MCCB/RCCB/Isolator): `idleLinks` MUST be `[]`; `activeLinks` bridge each input-to-output pole (`1->2`, `3->4`, `5->6`, `N->N`).
        * SWITCH_TOGGLE / Selector: `idleLinks` hold any NC pair if 3-terminal changeover (`COM->NC`) or `[]` for 2-pin SPST; `activeLinks` hold main NO switched pairs (`1->2`, `COM->NO`, etc.).
        * PUSHBUTTON_MOMENTARY: `idleLinks` hold NC (`11->12`, `1->2 NC`, `COM->NC`); `activeLinks` hold NO (`13->14`, `23->24`, `3->4 NO`, `COM->NO`). Do NOT swap NC and NO!
        * CONTACTOR: coil `A1-A2`; `idleLinks` hold NC aux (`21NC->22NC`, `11NC->12NC`); `activeLinks` hold main power poles (`1L1->2T1`, `3L2->4T2`, `5L3->6T3`) AND NO aux (`13NO->14NO`).
        * OVERLOAD_RELAY: `idleLinks` MUST keep main power (`1L1->2T1`, `3L2->4T2`, `5L3->6T3`) AND NC trip contact `95->96`; `activeLinks` (tripped) MUST keep main power AND open `95->96` AND close `97->98`.
        * PASS_THROUGH (Terminal block, socket, busbar): bridge paired terminals in `idleLinks`.
        * INDICATOR_LAMP / MOTOR_LOAD: both `idleLinks` and `activeLinks` MUST be `[]`.
      - Every `fromId` and `toId` MUST match an exact `terminals[].id`.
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

  private val imageBlockModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-nano-banana-2.1",
      generationConfig = generationConfig {
        responseModalities = listOf(ResponseModality.IMAGE)
      },
    )
  }

  private val imageBlockFallbackModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.1-flash-lite-image",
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
      val msg = e.message.orEmpty().lowercase()
      if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in msg }
    }
    return false
  }

  private fun isAppCheckFailure(e: Exception): Boolean {
    val msg = e.message.orEmpty().lowercase()
    return "app check" in msg || "appcheck" in msg
  }

  private suspend fun <T> withAppCheckRefreshRetry(
    block: suspend () -> T,
  ): T {
    return try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isAppCheckFailure(e)) throw e
      Log.w(TAG, "App Check error detected; forcing one token refresh before retry", e)
      try {
        FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
      } catch (refreshError: CancellationException) {
        throw refreshError
      } catch (refreshError: Exception) {
        Log.e(TAG, "Forced App Check token refresh failed", refreshError)
        throw e
      }
      block()
    }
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
      if (isAppCheckFailure(e)) {
        throw e
      }
      Log.w(TAG, "Primary model hit error (${e.javaClass.simpleName}); falling back", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
  }

  suspend fun generateCleanComponentBlock(
    inputBitmap: Bitmap,
    userHint: String = "",
  ): Result<Bitmap> {
    return try {
      val safeInput = CustomComponentImageStore.compositeOnWhite(inputBitmap)
      val hintNote = if (userHint.isNotBlank()) {
        "Optional note: ${userHint.trim()}."
      } else {
        "Identify the electrical device autonomously from the reference photo."
      }
      val prompt = content {
        image(safeInput)
        text(
          """
          Look carefully at the electrical component in this photo.
          $hintNote
          Generate a crisp, clean, front-facing flat 2D technical simulator product illustration of THIS EXACT SAME electrical component on a solid pure white (#FFFFFF) background.
          - Reproduce the exact housing geometry, color scheme, brand/model nameplate style, knobs/dials/rockers/pushbuttons/LEDs, printed wiring diagram, and EXACT same number and arrangement of terminal bays and screw ports as the photo.
          - Straighten any camera angle or tilt so the component stands 100% upright, flat, and orthographic from the front.
          - Draw every wire screw terminal / bore hole with sharp circular brass or steel screw heads and high-contrast legible printed terminal numbers (like 1/L1, 3/L2, 5/L3, A1, A2, 13NO, 14NO, 21NC, 22NC, 15, 16, 18, 95, 96, 97, 98, COM, NO, NC) matching the reference component.
          - Completely remove background tables, hands, loose wires, shadows, and reflections — ONLY the crisp clean component isolated on pure #FFFFFF white.
          """.trimIndent(),
        )
      }

      suspend fun invokeImageModel(model: GenerativeModel): Bitmap? {
        val response = model.generateContent(prompt)
        return response.candidates.firstOrNull()
          ?.content?.parts
          ?.filterIsInstance<ImagePart>()
          ?.firstOrNull()
          ?.image
      }

      val outBitmap = withAppCheckRefreshRetry {
        try {
          withTimeout(IMAGE_GEN_TIMEOUT_MS) { invokeImageModel(imageBlockModel) }
        } catch (e: TimeoutCancellationException) {
          currentCoroutineContext().ensureActive()
          Log.w(TAG, "Primary image block model timed out after ${IMAGE_GEN_TIMEOUT_MS}ms; trying fallback", e)
          withTimeout(IMAGE_GEN_FALLBACK_TIMEOUT_MS) { invokeImageModel(imageBlockFallbackModel) }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (!isTransientAiFailure(e) || isAppCheckFailure(e)) {
            throw e
          }
          Log.w(TAG, "Primary image block model hit transient error; trying fallback", e)
          withTimeout(IMAGE_GEN_FALLBACK_TIMEOUT_MS) { invokeImageModel(imageBlockFallbackModel) }
        }
      }

      if (outBitmap != null) {
        Result.success(outBitmap)
      } else {
        Result.failure(IllegalStateException("AI image generator did not return a component illustration."))
      }
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "AI block image generation timed out", e)
      Result.failure(IllegalStateException("AI component image generation timed out. You can retry or detect pins directly on your cropped photo.", e))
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
    referenceOriginalBitmap: Bitmap? = null,
  ): Result<AnalyzedComponentDraft> {
    return try {
      val safeTarget = CustomComponentImageStore.compositeOnWhite(bitmap)
      val safeReference = referenceOriginalBitmap
        ?.takeIf { it !== bitmap }
        ?.let { CustomComponentImageStore.compositeOnWhite(it) }
      val hintClause = if (userHint.isNotBlank()) {
        "Optional user note (verify visually against the component): ${userHint.trim()}."
      } else {
        "No user text was given — identify the component, its role, every terminal label, and its NO/NC internal wiring completely autonomously from the hardware visuals, printed numbers, and schematic markings."
      }
      val prompt = content {
        if (safeReference != null) {
          text("Image 1 (Reference Original Hardware Photo — use this to read all fine printed terminal numbers, NO/NC markings, coil ratings, and schematic diagrams):")
          image(safeReference)
          text("Image 2 (FINAL Target Simulator Component Graphic — measure EVERY terminal x1000 and y1000 coordinate ONLY on THIS Image 2 so wire screws align dead-center):")
          image(safeTarget)
        } else {
          image(safeTarget)
        }
        text(
          """
          Analyze this electrical component image autonomously.
          $hintClause
          1) First populate `detectedSchematicNotes` with the component identity, coil terminals (if any), and every NO, NC, COM, and main power contact pair shown on the device.
          2) Output `role`, `coilPinA`, `coilPinB`, and EVERY physical screw/lug/blade terminal in `terminals` with exact integer (x1000, y1000) coordinates DEAD-CENTER on the screw heads/holes of the final target image.
          3) Output complete `idleLinks` (NC / rest-connected pairs) and `activeLinks` (NO / energized / switched-ON pairs) so the component works realistically immediately without manual editing.
          """.trimIndent(),
        )
      }

      val jsonString = withAppCheckRefreshRetry {
        runWithFallback { model ->
          val buffer = StringBuilder()
          model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
              buffer.append(delta)
            }
          }
          buffer.toString()
        }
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
    val maxNudge = radius * 0.45f
    val targetX = (sumX / sumW).coerceIn((cx0 - maxNudge), (cx0 + maxNudge))
    val targetY = (sumY / sumW).coerceIn((cy0 - maxNudge), (cy0 + maxNudge))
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

        CustomComponentRole.BREAKER -> {
          val resolvedActive = if (cleanActive.isNotEmpty()) {
            cleanActive
          } else {
            synthesizeCustomLogic(role, terminals, coilPinA, coilPinB).activeLinks
          }
          emptyList<CustomLinkPair>() to resolvedActive
        }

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

        else -> {
          val nonCoilTerminals = terminals.filter { it.id !in coilSetSafe(coilPinA, coilPinB) }
          val inferred = inferIecContactLinks(nonCoilTerminals)
          val mergedIdle = (cleanIdle + inferred.first)
            .filterNot { pair -> cleanActive.any { setOf(it.fromId, it.toId) == setOf(pair.fromId, pair.toId) } }
            .distinctBy { setOf(it.fromId, it.toId) }
          val mergedActive = (cleanActive + inferred.second)
            .filterNot { pair -> mergedIdle.any { setOf(it.fromId, it.toId) == setOf(pair.fromId, pair.toId) } }
            .distinctBy { setOf(it.fromId, it.toId) }
          if (mergedIdle.isEmpty() && mergedActive.isEmpty()) {
            val synth = synthesizeCustomLogic(role, terminals, coilPinA, coilPinB)
            synth.idleLinks to synth.activeLinks
          } else {
            mergedIdle to mergedActive
          }
        }
      }
    }

    private fun coilSetSafe(coilPinA: String?, coilPinB: String?): Set<String> =
      setOfNotNull(coilPinA, coilPinB)

    /**
     * Infers unmistakable IEC 60947-5-1 & NEMA contact pairs from terminal IDs / printed labels:
     * - SPDT changeover groups: `15/16/18`, `25/26/28`, `COM/NC/NO`
     * - Dual-digit NC (`x1-x2`) & NO (`x3-x4`) pairs: `11-12`, `21-22`, `13-14`, `23-24`, etc.
     * - 3-phase power poles: `1/L1-2/T1`, `3/L2-4/T2`, `5/L3-6/T3`
     */
    internal fun inferIecContactLinks(
      terminals: List<TerminalSpec>,
    ): Pair<List<CustomLinkPair>, List<CustomLinkPair>> {
      val byNorm = terminals.associateBy {
        it.id.uppercase().replace("/", "").replace("NO", "").replace("NC", "")
      }
      val idle = mutableListOf<CustomLinkPair>()
      val active = mutableListOf<CustomLinkPair>()

      // 1. Changeover groups (e.g. 15-16-18, 25-26-28, 11-12-14)
      listOf(Triple("15", "16", "18"), Triple("25", "26", "28"), Triple("11", "12", "14")).forEach { (c, nc, no) ->
        val comSpec = byNorm[c]
        val ncSpec = byNorm[nc]
        val noSpec = byNorm[no]
        if (comSpec != null && ncSpec != null) idle += CustomLinkPair(comSpec.id, ncSpec.id)
        if (comSpec != null && noSpec != null) active += CustomLinkPair(comSpec.id, noSpec.id)
      }

      // Generic COM + NC + NO labels
      val genCom = terminals.firstOrNull { it.tone == TerminalTone.COMMON || it.label.equals("COM", true) || it.id.equals("COM", true) }
      val genNc = terminals.firstOrNull { it.tone == TerminalTone.NC && (it.label.equals("NC", true) || it.id.equals("NC", true)) }
      val genNo = terminals.firstOrNull { it.tone == TerminalTone.NO && (it.label.equals("NO", true) || it.id.equals("NO", true)) }
      if (genCom != null && genNc != null && genCom.id != genNc.id) {
        idle += CustomLinkPair(genCom.id, genNc.id)
      }
      if (genCom != null && genNo != null && genCom.id != genNo.id) {
        active += CustomLinkPair(genCom.id, genNo.id)
      }

      // 2. IEC contact pairs x1-x2 (NC) and x3-x4 (NO)
      listOf("11" to "12", "21" to "22", "31" to "32", "41" to "42").forEach { (a, b) ->
        val pa = byNorm[a]
        val pb = byNorm[b]
        val isChangeover11 = (a == "11" && byNorm["14"] != null)
        if (pa != null && pb != null && !isChangeover11) {
          idle += CustomLinkPair(pa.id, pb.id)
        }
      }
      listOf("13" to "14", "23" to "24", "33" to "34", "43" to "44").forEach { (a, b) ->
        val pa = byNorm[a]
        val pb = byNorm[b]
        if (pa != null && pb != null) active += CustomLinkPair(pa.id, pb.id)
      }

      // 3. Contactor power poles L1-T1 / 1L1-2T1
      listOf("1L1" to "2T1", "3L2" to "4T2", "5L3" to "6T3", "L1" to "T1", "L2" to "T2", "L3" to "T3").forEach { (a, b) ->
        val pa = byNorm[a]
        val pb = byNorm[b]
        if (pa != null && pb != null) active += CustomLinkPair(pa.id, pb.id)
      }

      return idle.distinctBy { setOf(it.fromId, it.toId) } to
        active.distinctBy { setOf(it.fromId, it.toId) }
    }

    data class SynthesizedLogic(
      val coilPinA: String?,
      val coilPinB: String?,
      val idleLinks: List<CustomLinkPair>,
      val activeLinks: List<CustomLinkPair>,
    )

    internal fun synthesizeCustomLogic(
      role: CustomComponentRole,
      terminals: List<TerminalSpec>,
      existingCoilA: String? = null,
      existingCoilB: String? = null,
    ): SynthesizedLogic {
      val validIds = terminals.map { it.id }.toSet()
      val needsCoil = role == CustomComponentRole.CONTACTOR ||
        role == CustomComponentRole.RELAY ||
        role == CustomComponentRole.TIMER

      var coilA = existingCoilA?.takeIf { it in validIds }
      var coilB = existingCoilB?.takeIf { it in validIds && it != coilA }

      if (needsCoil && (coilA == null || coilB == null)) {
        val coilCandidates = terminals.filter {
          it.tone == TerminalTone.COIL ||
            it.id.equals("A1", ignoreCase = true) ||
            it.id.equals("A2", ignoreCase = true) ||
            it.label.equals("A1", ignoreCase = true) ||
            it.label.equals("A2", ignoreCase = true) ||
            it.id == "2" || it.id == "7"
        }
        if (coilCandidates.size >= 2) {
          coilA = coilCandidates[0].id
          coilB = coilCandidates[1].id
        } else if (terminals.size >= 4) {
          // Reserve the last two terminals for coil if distinct contacts exist
          coilA = terminals[terminals.lastIndex - 1].id
          coilB = terminals[terminals.lastIndex].id
        } else if (terminals.size >= 2) {
          coilA = terminals[0].id
          coilB = terminals[1].id
        }
      }

      if (!needsCoil) {
        coilA = null
        coilB = null
      }

      val coilSet = setOfNotNull(coilA, coilB)
      val switchPins = terminals.filter { it.id !in coilSet }
      val topPins = switchPins.filter { it.ry < 0.5f }.sortedBy { it.rx }
      val bottomPins = switchPins.filter { it.ry >= 0.5f }.sortedBy { it.rx }

      val pairedColumns = if (topPins.isNotEmpty() && bottomPins.isNotEmpty()) {
        val count = minOf(topPins.size, bottomPins.size)
        (0 until count).map { idx -> CustomLinkPair(topPins[idx].id, bottomPins[idx].id) }
      } else {
        switchPins.chunked(2).mapNotNull { pair ->
          if (pair.size == 2) CustomLinkPair(pair[0].id, pair[1].id) else null
        }
      }

      val comPin = switchPins.firstOrNull { it.tone == TerminalTone.COMMON || it.id in setOf("COM", "15", "1", "8", "11") }
      val ncPin = switchPins.firstOrNull { it.tone == TerminalTone.NC || it.id in setOf("NC", "16", "4", "5", "12") }
      val noPin = switchPins.firstOrNull { it.tone == TerminalTone.NO || it.id in setOf("NO", "18", "3", "6", "14") }

      val rawIdle = when (role) {
        CustomComponentRole.INDICATOR_LAMP,
        CustomComponentRole.MOTOR_LOAD,
        CustomComponentRole.BREAKER,
        CustomComponentRole.SWITCH_TOGGLE -> emptyList()
        CustomComponentRole.PUSHBUTTON_MOMENTARY,
        CustomComponentRole.CONTACTOR,
        CustomComponentRole.RELAY,
        CustomComponentRole.TIMER -> {
          if (comPin != null && ncPin != null) listOf(CustomLinkPair(comPin.id, ncPin.id))
          else {
            val ncPair = switchPins.filter { it.tone == TerminalTone.NC }
            if (ncPair.size >= 2) listOf(CustomLinkPair(ncPair[0].id, ncPair[1].id)) else emptyList()
          }
        }
        CustomComponentRole.OVERLOAD_RELAY -> pairedColumns
        CustomComponentRole.PASS_THROUGH -> pairedColumns
      }

      val rawActive = when (role) {
        CustomComponentRole.INDICATOR_LAMP,
        CustomComponentRole.MOTOR_LOAD -> emptyList()
        CustomComponentRole.TIMER,
        CustomComponentRole.RELAY,
        CustomComponentRole.CONTACTOR -> {
          if (comPin != null && noPin != null) listOf(CustomLinkPair(comPin.id, noPin.id))
          else pairedColumns.ifEmpty {
            val noPair = switchPins.filter { it.tone == TerminalTone.NO }
            if (noPair.size >= 2) listOf(CustomLinkPair(noPair[0].id, noPair[1].id)) else emptyList()
          }
        }
        CustomComponentRole.BREAKER,
        CustomComponentRole.SWITCH_TOGGLE,
        CustomComponentRole.PUSHBUTTON_MOMENTARY,
        CustomComponentRole.PASS_THROUGH -> pairedColumns
        CustomComponentRole.OVERLOAD_RELAY -> emptyList()
      }

      val (idle, active) = sanitizeCustomComponentLinks(
        role = role,
        terminals = terminals,
        coilPinA = coilA,
        coilPinB = coilB,
        rawIdleLinks = rawIdle,
        rawActiveLinks = rawActive,
      )
      return SynthesizedLogic(coilA, coilB, idle, active)
    }

    internal fun createBlankComponentBitmap(
      title: String,
      terminalsCount: Int = 4,
    ): Bitmap {
      val w = 440
      val h = 480
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val canvas = android.graphics.Canvas(bmp)
      canvas.drawColor(android.graphics.Color.WHITE)

      val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
      // Molded industrial DIN housing
      paint.color = android.graphics.Color.rgb(236, 240, 244)
      canvas.drawRoundRect(24f, 18f, w - 24f, h - 18f, 22f, 22f, paint)
      paint.style = android.graphics.Paint.Style.STROKE
      paint.strokeWidth = 4f
      paint.color = android.graphics.Color.rgb(148, 163, 184)
      canvas.drawRoundRect(24f, 18f, w - 24f, h - 18f, 22f, 22f, paint)

      // Top & bottom dark terminal bays
      paint.style = android.graphics.Paint.Style.FILL
      paint.color = android.graphics.Color.rgb(34, 41, 47)
      canvas.drawRoundRect(34f, 26f, w - 34f, 108f, 14f, 14f, paint)
      canvas.drawRoundRect(34f, h - 108f, w - 34f, h - 26f, 14f, 14f, paint)

      // CHINT/Pro header band
      paint.color = android.graphics.Color.rgb(0, 91, 172)
      canvas.drawRoundRect(46f, 132f, w - 46f, 182f, 10f, 10f, paint)

      paint.color = android.graphics.Color.WHITE
      paint.textSize = 26f
      paint.textAlign = android.graphics.Paint.Align.CENTER
      paint.isFakeBoldText = true
      val cleanLabel = title.trim().ifBlank { "CUSTOM PART" }.take(18).uppercase()
      canvas.drawText(cleanLabel, w / 2f, 166f, paint)

      // Inner faceplate panel
      paint.color = android.graphics.Color.rgb(255, 255, 255)
      canvas.drawRoundRect(54f, 202f, w - 54f, h - 132f, 14f, 14f, paint)
      paint.style = android.graphics.Paint.Style.STROKE
      paint.strokeWidth = 2.5f
      paint.color = android.graphics.Color.rgb(203, 213, 225)
      canvas.drawRoundRect(54f, 202f, w - 54f, h - 132f, 14f, 14f, paint)

      paint.style = android.graphics.Paint.Style.FILL
      paint.color = android.graphics.Color.rgb(71, 85, 105)
      paint.textSize = 22f
      canvas.drawText("$terminalsCount-PIN MODULE", w / 2f, h / 2f + 18f, paint)
      paint.textSize = 17f
      paint.color = android.graphics.Color.rgb(100, 116, 139)
      canvas.drawText("TAP + PIN OR DRAG PINS", w / 2f, h / 2f + 50f, paint)

      return bmp
    }
  }
}
