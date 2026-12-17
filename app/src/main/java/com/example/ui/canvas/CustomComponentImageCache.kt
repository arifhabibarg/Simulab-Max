package com.example.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object CustomComponentImageStore {
  private val memoryCache = LruCache<String, ImageBitmap>(48)

  fun getCachedBitmap(path: String): ImageBitmap? {
    if (path.isBlank()) return null
    memoryCache.get(path)?.let { return it }
    val file = File(path)
    if (!file.exists()) return null
    val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return null
    val imgBitmap = decoded.asImageBitmap()
    memoryCache.put(path, imgBitmap)
    return imgBitmap
  }

  fun preloadIntoCache(path: String, bitmap: Bitmap) {
    if (path.isBlank()) return
    memoryCache.put(path, bitmap.asImageBitmap())
  }

  suspend fun decodeAndScaleFromUri(context: Context, uri: Uri, maxDimPx: Int = 960): Bitmap? =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      resolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, boundsOpts)
      }
      val srcW = boundsOpts.outWidth
      val srcH = boundsOpts.outHeight
      if (srcW <= 0 || srcH <= 0) return@withContext null

      var sample = 1
      while ((srcW / sample) > maxDimPx * 2 || (srcH / sample) > maxDimPx * 2) {
        sample *= 2
      }
      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
      val raw = resolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
      } ?: return@withContext null

      val orientation = runCatching {
        resolver.openInputStream(uri)?.use { exifStream ->
          ExifInterface(exifStream).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
          )
        }
      }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

      val rotated = applyExifOrientation(raw, orientation)
      if (rotated !== raw) raw.recycle()
      scaleBitmapDown(rotated, maxDimPx)
    }

  fun scaleBitmapDown(bitmap: Bitmap, maxDimPx: Int = 960): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxDimPx && h <= maxDimPx) return bitmap
    val ratio = minOf(maxDimPx.toFloat() / w, maxDimPx.toFloat() / h)
    val targetW = (w * ratio).toInt().coerceAtLeast(1)
    val targetH = (h * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
  }

  suspend fun cleanBackgroundAndCrop(bitmap: Bitmap): Bitmap = withContext(Dispatchers.Default) {
    val src = scaleBitmapDown(bitmap, 720)
    val argb = if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, false)
    val w = argb.width
    val h = argb.height
    if (w < 8 || h < 8) return@withContext argb

    val pixels = IntArray(w * h)
    argb.getPixels(pixels, 0, w, 0, 0, w, h)

    // Sample perimeter pixels to estimate dominant backdrop color via RGB histograms
    val histR = IntArray(256)
    val histG = IntArray(256)
    val histB = IntArray(256)
    var borderCount = 0
    var transparentBorderCount = 0
    fun sampleBorder(x: Int, y: Int) {
      val c = pixels[y * w + x]
      val a = (c ushr 24) and 0xFF
      if (a < 40) {
        transparentBorderCount++
        return
      }
      histR[(c ushr 16) and 0xFF]++
      histG[(c ushr 8) and 0xFF]++
      histB[c and 0xFF]++
      borderCount++
    }
    for (x in 0 until w) {
      sampleBorder(x, 0)
      sampleBorder(x, h - 1)
    }
    for (y in 1 until h - 1) {
      sampleBorder(0, y)
      sampleBorder(w - 1, y)
    }

    fun histMedian(hist: IntArray, total: Int): Int {
      if (total <= 0) return 255
      val target = total / 2
      var acc = 0
      for (i in 0..255) {
        acc += hist[i]
        if (acc >= target) return i
      }
      return 255
    }

    val medR = histMedian(histR, borderCount)
    val medG = histMedian(histG, borderCount)
    val medB = histMedian(histB, borderCount)

    fun colorDistSq(c: Int, r2: Int, g2: Int, b2: Int): Int {
      val dr = ((c ushr 16) and 0xFF) - r2
      val dg = ((c ushr 8) and 0xFF) - g2
      val db = (c and 0xFF) - b2
      return dr * dr + dg * dg + db * db
    }

    val isBg = BooleanArray(w * h)
    // Only run flood-fill background removal if image isn't already predominantly transparent
    if (transparentBorderCount < (w + h)) {
      val queue = IntArray(w * h)
      var head = 0
      var tail = 0

      fun trySeed(idx: Int) {
        if (isBg[idx]) return
        val c = pixels[idx]
        val a = (c ushr 24) and 0xFF
        if (a < 40 || colorDistSq(c, medR, medG, medB) <= 50 * 50) {
          isBg[idx] = true
          queue[tail++] = idx
        }
      }

      for (x in 0 until w) {
        trySeed(x)
        trySeed((h - 1) * w + x)
      }
      for (y in 1 until h - 1) {
        trySeed(y * w)
        trySeed(y * w + (w - 1))
      }

      while (head < tail) {
        val cur = queue[head++]
        val cx = cur % w
        val cy = cur / w
        val pColor = pixels[cur]
        val pr = (pColor ushr 16) and 0xFF
        val pg = (pColor ushr 8) and 0xFF
        val pb = pColor and 0xFF

        fun visit(nx: Int, ny: Int) {
          val nIdx = ny * w + nx
          if (isBg[nIdx]) return
          val nc = pixels[nIdx]
          val na = (nc ushr 24) and 0xFF
          if (na < 40) {
            isBg[nIdx] = true
            queue[tail++] = nIdx
            return
          }
          val dMedSq = colorDistSq(nc, medR, medG, medB)
          val dParentSq = colorDistSq(nc, pr, pg, pb)
          // Stop cleanly at object outlines while smoothly traversing shaded studio backdrops
          val accept = (dMedSq <= 34 * 34 && dParentSq <= 18 * 18) ||
            (dMedSq <= 54 * 54 && dParentSq <= 11 * 11)
          if (accept) {
            isBg[nIdx] = true
            queue[tail++] = nIdx
          }
        }

        if (cx > 0) visit(cx - 1, cy)
        if (cx + 1 < w) visit(cx + 1, cy)
        if (cy > 0) visit(cx, cy - 1)
        if (cy + 1 < h) visit(cx, cy + 1)
      }
    }

    // Measure remaining foreground bounds; abort bg wipe if flood fill ate > 94% of image
    var minX = w
    var minY = h
    var maxX = -1
    var maxY = -1
    var fgCount = 0
    for (y in 0 until h) {
      val rowOff = y * w
      for (x in 0 until w) {
        val idx = rowOff + x
        val a = (pixels[idx] ushr 24) and 0xFF
        if (!isBg[idx] && a >= 24) {
          fgCount++
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
      }
    }

    val fgW = maxX - minX + 1
    val fgH = maxY - minY + 1
    val validFg = maxX >= minX &&
      fgCount >= (w * h) / 30 &&
      fgW >= w / 8 &&
      fgH >= h / 8

    if (!validFg) {
      return@withContext argb
    }

    val outPixels = pixels.copyOf()
    for (y in 0 until h) {
      val rowOff = y * w
      for (x in 0 until w) {
        val idx = rowOff + x
        if (isBg[idx]) {
          outPixels[idx] = 0x00000000
        } else {
          // Soft-feather 1px border halo pixels that resemble the backdrop color
          val touchesBg = (x > 0 && isBg[idx - 1]) ||
            (x + 1 < w && isBg[idx + 1]) ||
            (y > 0 && isBg[idx - w]) ||
            (y + 1 < h && isBg[idx + w])
          if (touchesBg) {
            val c = outPixels[idx]
            val distSq = colorDistSq(c, medR, medG, medB)
            if (distSq <= 44 * 44) {
              val oldA = (c ushr 24) and 0xFF
              val newA = ((distSq * oldA) / (44 * 44)).coerceIn(40, oldA)
              outPixels[idx] = (newA shl 24) or (c and 0x00FFFFFF)
            }
          }
        }
      }
    }

    val pad = maxOf(3, minOf(fgW, fgH) / 48)
    val cropLeft = (minX - pad).coerceAtLeast(0)
    val cropTop = (minY - pad).coerceAtLeast(0)
    val cropRight = (maxX + pad).coerceAtMost(w - 1)
    val cropBottom = (maxY + pad).coerceAtMost(h - 1)
    val cropW = (cropRight - cropLeft + 1).coerceAtLeast(1)
    val cropH = (cropBottom - cropTop + 1).coerceAtLeast(1)

    val croppedPixels = IntArray(cropW * cropH)
    for (row in 0 until cropH) {
      System.arraycopy(
        outPixels,
        (cropTop + row) * w + cropLeft,
        croppedPixels,
        row * cropW,
        cropW,
      )
    }

    Bitmap.createBitmap(croppedPixels, cropW, cropH, Bitmap.Config.ARGB_8888)
  }

  suspend fun saveComponentBitmap(context: Context, defId: String, bitmap: Bitmap): String =
    withContext(Dispatchers.IO) {
      val dir = File(context.filesDir, "custom_components")
      if (!dir.exists()) dir.mkdirs()
      val outFile = File(dir, "$defId.png")
      val scaled = scaleBitmapDown(bitmap, 720)
      FileOutputStream(outFile).use { fos ->
        scaled.compress(Bitmap.CompressFormat.PNG, 100, fos)
      }
      memoryCache.put(outFile.absolutePath, scaled.asImageBitmap())
      outFile.absolutePath
    }

  fun deleteComponentImage(path: String) {
    if (path.isBlank()) return
    memoryCache.remove(path)
    runCatching { File(path).delete() }
  }

  private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
      else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }
}
