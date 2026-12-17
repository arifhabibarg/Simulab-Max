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

  suspend fun saveComponentBitmap(context: Context, defId: String, bitmap: Bitmap): String =
    withContext(Dispatchers.IO) {
      val dir = File(context.filesDir, "custom_components")
      if (!dir.exists()) dir.mkdirs()
      val outFile = File(dir, "$defId.jpg")
      val scaled = scaleBitmapDown(bitmap, 720)
      FileOutputStream(outFile).use { fos ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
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
