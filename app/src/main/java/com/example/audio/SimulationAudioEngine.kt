package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesized zero-asset, zero-permission PCM audio engine for Simulab Pro.
 * Provides crisp switch clicks, contactor/relay clacks, wire terminal snaps,
 * continuous AC motor running hum, buzzer tone, and fault warning alarms.
 */
class SimulationAudioEngine(
  private val enabledBySystem: Boolean = true,
) {
  private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
    Thread(r, "SimulabAudio").apply { isDaemon = true }
  }

  @Volatile
  var isSoundEnabled: Boolean = true
    private set

  @Volatile
  private var released = false

  private var initialized = false
  private var switchOnTrack: AudioTrack? = null
  private var switchOffTrack: AudioTrack? = null
  private var contactorOnTrack: AudioTrack? = null
  private var contactorOffTrack: AudioTrack? = null
  private var wireSnapTrack: AudioTrack? = null
  private var uiTapTrack: AudioTrack? = null
  private var runOnTrack: AudioTrack? = null
  private var runOffTrack: AudioTrack? = null
  private var faultBurstTrack: AudioTrack? = null
  private var invalidTrack: AudioTrack? = null

  private var motorLoopTrack: AudioTrack? = null
  private var motorLoopActive = false
  private var motorHighSpeed = false

  private var warningLoopTrack: AudioTrack? = null
  private var warningLoopActive = false

  private var buzzerLoopTrack: AudioTrack? = null
  private var buzzerLoopActive = false

  fun setSoundEnabled(enabled: Boolean) {
    isSoundEnabled = enabled
    if (!enabled) {
      stopAllLoops()
    }
  }

  fun playSwitchClick(isOn: Boolean) {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(if (isOn) switchOnTrack else switchOffTrack)
    }
  }

  fun playContactorClack(energized: Boolean) {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(if (energized) contactorOnTrack else contactorOffTrack)
    }
  }

  fun playWireSnap() {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(wireSnapTrack)
    }
  }

  fun playUiTap() {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(uiTapTrack)
    }
  }

  fun playRunToggle(started: Boolean) {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(if (started) runOnTrack else runOffTrack)
    }
  }

  fun playFaultWarningBurst() {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(faultBurstTrack)
    }
  }

  fun playInvalidAction() {
    if (!canPlay()) return
    enqueue {
      ensureInitialized()
      replayStatic(invalidTrack)
    }
  }

  fun setMotorRunning(running: Boolean, highSpeed: Boolean = false) {
    if (released) return
    val shouldRun = running && canPlay()
    enqueue {
      if (shouldRun) {
        ensureInitialized()
        val track = motorLoopTrack ?: return@enqueue
        if (motorHighSpeed != highSpeed || !motorLoopActive) {
          motorHighSpeed = highSpeed
          runCatching {
            track.playbackRate = if (highSpeed) (SAMPLE_RATE * 1.22f).roundToInt() else SAMPLE_RATE
          }
        }
        if (!motorLoopActive) {
          startLoop(track, volume = 0.72f)
          motorLoopActive = true
        }
      } else if (motorLoopActive) {
        motorLoopTrack?.let { stopLoop(it) }
        motorLoopActive = false
      }
    }
  }

  fun setWarningAlarm(active: Boolean) {
    if (released) return
    val shouldRun = active && canPlay()
    enqueue {
      if (shouldRun) {
        ensureInitialized()
        val track = warningLoopTrack ?: return@enqueue
        if (!warningLoopActive) {
          startLoop(track, volume = 0.78f)
          warningLoopActive = true
        }
      } else if (warningLoopActive) {
        warningLoopTrack?.let { stopLoop(it) }
        warningLoopActive = false
      }
    }
  }

  fun setBuzzerActive(active: Boolean) {
    if (released) return
    val shouldRun = active && canPlay()
    enqueue {
      if (shouldRun) {
        ensureInitialized()
        val track = buzzerLoopTrack ?: return@enqueue
        if (!buzzerLoopActive) {
          startLoop(track, volume = 0.65f)
          buzzerLoopActive = true
        }
      } else if (buzzerLoopActive) {
        buzzerLoopTrack?.let { stopLoop(it) }
        buzzerLoopActive = false
      }
    }
  }

  fun stopAllLoops() {
    if (released) return
    enqueue {
      if (motorLoopActive) {
        motorLoopTrack?.let { stopLoop(it) }
        motorLoopActive = false
      }
      if (warningLoopActive) {
        warningLoopTrack?.let { stopLoop(it) }
        warningLoopActive = false
      }
      if (buzzerLoopActive) {
        buzzerLoopTrack?.let { stopLoop(it) }
        buzzerLoopActive = false
      }
    }
  }

  fun release() {
    if (released) return
    released = true
    runCatching {
      executor.execute {
        listOf(
          switchOnTrack,
          switchOffTrack,
          contactorOnTrack,
          contactorOffTrack,
          wireSnapTrack,
          uiTapTrack,
          runOnTrack,
          runOffTrack,
          faultBurstTrack,
          invalidTrack,
          motorLoopTrack,
          warningLoopTrack,
          buzzerLoopTrack,
        ).forEach { track ->
          runCatching {
            track?.pause()
            track?.flush()
            track?.release()
          }
        }
        executor.shutdown()
      }
    }
  }

  private fun canPlay(): Boolean = enabledBySystem && isSoundEnabled && !released

  private fun enqueue(block: () -> Unit) {
    if (released) return
    runCatching {
      executor.execute {
        if (!released) {
          runCatching(block)
        }
      }
    }
  }

  private fun ensureInitialized() {
    if (initialized || released) return
    initialized = true
    switchOnTrack = buildStaticTrack(synthSwitchClick(isOn = true), loop = false)
    switchOffTrack = buildStaticTrack(synthSwitchClick(isOn = false), loop = false)
    contactorOnTrack = buildStaticTrack(synthContactorClack(energized = true), loop = false)
    contactorOffTrack = buildStaticTrack(synthContactorClack(energized = false), loop = false)
    wireSnapTrack = buildStaticTrack(synthWireSnap(), loop = false)
    uiTapTrack = buildStaticTrack(synthUiTap(), loop = false)
    runOnTrack = buildStaticTrack(synthRunChime(started = true), loop = false)
    runOffTrack = buildStaticTrack(synthRunChime(started = false), loop = false)
    faultBurstTrack = buildStaticTrack(synthFaultBurst(), loop = false)
    invalidTrack = buildStaticTrack(synthInvalidChirp(), loop = false)

    motorLoopTrack = buildStaticTrack(synthMotorLoop(), loop = true)
    warningLoopTrack = buildStaticTrack(synthWarningLoop(), loop = true)
    buzzerLoopTrack = buildStaticTrack(synthBuzzerLoop(), loop = true)
  }

  private fun buildStaticTrack(samples: ShortArray, loop: Boolean): AudioTrack? {
    return runCatching {
      val byteCount = samples.size * 2
      val track = AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        )
        .setBufferSizeInBytes(byteCount)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()
      track.write(samples, 0, samples.size)
      if (loop) {
        track.setLoopPoints(0, samples.size, -1)
      }
      track
    }.getOrNull()
  }

  private fun replayStatic(track: AudioTrack?) {
    if (track == null) return
    runCatching {
      if (track.playState != AudioTrack.PLAYSTATE_STOPPED) {
        track.stop()
      }
      track.reloadStaticData()
      track.setVolume(0.85f)
      track.play()
    }
  }

  private fun startLoop(track: AudioTrack, volume: Float) {
    runCatching {
      track.setVolume(volume)
      if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
        track.play()
      }
    }
  }

  private fun stopLoop(track: AudioTrack) {
    runCatching {
      track.setVolume(0f)
      if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
        track.pause()
      }
    }
  }

  private fun synthSwitchClick(isOn: Boolean): ShortArray {
    val count = (SAMPLE_RATE * 0.036f).toInt()
    val rng = Random(if (isOn) 11 else 29)
    val out = ShortArray(count)
    val f1 = if (isOn) 2350f else 1750f
    val f2 = if (isOn) 1120f else 780f
    val bodyFreq = if (isOn) 680f else 470f
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val p1 = (sin(2.0 * PI * f1 * t) * 0.55 + sin(2.0 * PI * f2 * t) * 0.45 +
        (rng.nextFloat() * 2f - 1f) * 0.35) * exp(-t * 420.0)
      val t2 = t - 0.009f
      val p2 = if (t2 > 0f) {
        (sin(2.0 * PI * bodyFreq * t2) * 0.65 + sin(2.0 * PI * (bodyFreq * 2.1f) * t2) * 0.35) *
          exp(-t2 * 280.0) * 0.85
      } else {
        0.0
      }
      val envFadeOut = ((count - i).coerceAtMost(40) / 40.0)
      val v = (p1 + p2) * 0.72 * envFadeOut
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthContactorClack(energized: Boolean): ShortArray {
    val count = (SAMPLE_RATE * 0.048f).toInt()
    val rng = Random(if (energized) 53 else 67)
    val out = ShortArray(count)
    val fLow = if (energized) 155f else 115f
    val fMid = if (energized) 560f else 410f
    val fHigh = if (energized) 1420f else 980f
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val thump = (sin(2.0 * PI * fLow * t) * 0.55 +
        sin(2.0 * PI * fMid * t) * 0.35 +
        sin(2.0 * PI * fHigh * t) * 0.25 +
        (rng.nextFloat() * 2f - 1f) * 0.25) * exp(-t * 115.0)
      val bounce = if (t > 0.012f && energized) {
        val tb = t - 0.012f
        sin(2.0 * PI * 920.0 * tb) * exp(-tb * 240.0) * 0.35
      } else {
        0.0
      }
      val fadeOut = ((count - i).coerceAtMost(60) / 60.0)
      val v = (thump + bounce) * 0.78 * fadeOut
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthWireSnap(): ShortArray {
    val count = (SAMPLE_RATE * 0.025f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val v = (sin(2.0 * PI * 1880.0 * t) * 0.6 + sin(2.0 * PI * 890.0 * t) * 0.4) *
        exp(-t * 480.0) * 0.55
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthUiTap(): ShortArray {
    val count = (SAMPLE_RATE * 0.020f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val v = (sin(2.0 * PI * 1240.0 * t) * 0.7 + sin(2.0 * PI * 620.0 * t) * 0.3) *
        exp(-t * 520.0) * 0.38
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthRunChime(started: Boolean): ShortArray {
    val count = (SAMPLE_RATE * 0.095f).toInt()
    val out = ShortArray(count)
    val fA = if (started) 523.25 else 659.25
    val fB = if (started) 783.99 else 440.0
    val split = count / 2
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val isSecond = i >= split
      val localT = if (isSecond) (i - split).toFloat() / SAMPLE_RATE else t
      val freq = if (isSecond) fB else fA
      val env = (localT / 0.006f).coerceIn(0f, 1f) * exp(-localT * 32.0)
      val v = sin(2.0 * PI * freq * localT) * env * 0.45
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthFaultBurst(): ShortArray {
    // 3 urgent industrial fault beeps (~0.85s total)
    val count = (SAMPLE_RATE * 0.85f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val pulse = when {
        t in 0.01f..0.16f -> Triple(t - 0.01f, 0.15f, 980.0)
        t in 0.24f..0.39f -> Triple(t - 0.24f, 0.15f, 760.0)
        t in 0.47f..0.68f -> Triple(t - 0.47f, 0.21f, 980.0)
        else -> null
      }
      val v = if (pulse != null) {
        val (pt, dur, baseF) = pulse
        val env = (pt / 0.008f).coerceIn(0f, 1f) * ((dur - pt) / 0.012f).coerceIn(0f, 1f)
        val tone = sin(2.0 * PI * baseF * pt) * 0.55 +
          sin(2.0 * PI * (baseF * 1.5) * pt) * 0.30 +
          sin(2.0 * PI * (baseF * 2.0) * pt) * 0.15
        tone * env * 0.65
      } else {
        0.0
      }
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthInvalidChirp(): ShortArray {
    val count = (SAMPLE_RATE * 0.16f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val f = if (t < 0.07f) 340.0 else 250.0
      val lt = if (t < 0.07f) t else (t - 0.07f)
      val env = if (t in 0.06f..0.08f) 0.0 else (lt / 0.006f).coerceIn(0f, 1f) * exp(-lt * 28.0)
      val v = (sin(2.0 * PI * f * lt) * 0.7 + sin(2.0 * PI * (f * 1.5) * lt) * 0.3) * env * 0.48
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthMotorLoop(): ShortArray {
    // Exact 0.5s period so every even-Hz harmonic wraps cleanly with zero click at loop boundary.
    val count = SAMPLE_RATE / 2 // 11025 samples = 0.5s
    val out = ShortArray(count)
    val rng = Random(404)
    val fanHarmonics = List(14) { idx ->
      val freq = 340 + idx * 36 // all multiples of 2Hz -> integer cycles in 0.5s
      val phase = rng.nextDouble(0.0, 2.0 * PI)
      freq.toDouble() to phase
    }
    for (i in 0 until count) {
      val t = i.toDouble() / SAMPLE_RATE
      val stator = sin(2.0 * PI * 50.0 * t) * 0.20 +
        sin(2.0 * PI * 100.0 * t) * 0.24 +
        sin(2.0 * PI * 150.0 * t) * 0.14 +
        sin(2.0 * PI * 200.0 * t) * 0.09
      val rotor = sin(2.0 * PI * 296.0 * t) * 0.11 +
        sin(2.0 * PI * 348.0 * t) * 0.08 +
        sin(2.0 * PI * 592.0 * t) * 0.05
      var fanAir = 0.0
      for ((f, ph) in fanHarmonics) {
        fanAir += sin(2.0 * PI * f * t + ph)
      }
      fanAir = (fanAir / fanHarmonics.size) * 0.16
      val rotorMod = 0.90 + 0.10 * sin(2.0 * PI * 12.0 * t)
      val v = (stator + (rotor + fanAir) * rotorMod) * 0.52
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthWarningLoop(): ShortArray {
    // 0.6s periodic dual-tone panel alarm (harmonics are multiples of 5Hz)
    val count = (SAMPLE_RATE * 0.6f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toFloat() / SAMPLE_RATE
      val pulse = when {
        t in 0.02f..0.18f -> Triple(t - 0.02f, 0.16f, 960.0)
        t in 0.22f..0.38f -> Triple(t - 0.22f, 0.16f, 760.0)
        else -> null
      }
      val v = if (pulse != null) {
        val (pt, dur, baseF) = pulse
        val env = (pt / 0.01f).coerceIn(0f, 1f) * ((dur - pt) / 0.012f).coerceIn(0f, 1f)
        val tone = sin(2.0 * PI * baseF * pt) * 0.58 +
          sin(2.0 * PI * (baseF * 1.5) * pt) * 0.28 +
          sin(2.0 * PI * (baseF * 2.0) * pt) * 0.14
        tone * env * 0.55
      } else {
        0.0
      }
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  private fun synthBuzzerLoop(): ShortArray {
    // 0.4s periodic industrial buzzer (all frequencies multiples of 5Hz)
    val count = (SAMPLE_RATE * 0.4f).toInt()
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toDouble() / SAMPLE_RATE
      val pulseEnv = if ((i % (SAMPLE_RATE / 10)) < (SAMPLE_RATE / 14)) 1.0 else 0.15
      val v = (sin(2.0 * PI * 2200.0 * t) * 0.50 +
        sin(2.0 * PI * 1100.0 * t) * 0.35 +
        sin(2.0 * PI * 440.0 * t) * 0.15) * pulseEnv * 0.38
      out[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }
    return out
  }

  companion object {
    private const val SAMPLE_RATE = 22050
  }
}
