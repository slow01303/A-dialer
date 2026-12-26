package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CropBounds(
  val baseScale: Float,
  val totalScale: Float,
  val maxOffsetX: Float,
  val maxOffsetY: Float,
)

object ImageCropUtils {

  fun computeCropBounds(
    bitmapWidth: Int,
    bitmapHeight: Int,
    rotationDegrees: Int,
    cropDiameterPx: Float,
    zoom: Float,
  ): CropBounds {
    if (bitmapWidth <= 0 || bitmapHeight <= 0 || cropDiameterPx <= 0f) {
      return CropBounds(baseScale = 1f, totalScale = 1f, maxOffsetX = 0f, maxOffsetY = 0f)
    }
    val normalizedRot = ((rotationDegrees % 360) + 360) % 360
    val swapAxes = normalizedRot == 90 || normalizedRot == 270
    val rotW = (if (swapAxes) bitmapHeight else bitmapWidth).toFloat()
    val rotH = (if (swapAxes) bitmapWidth else bitmapHeight).toFloat()

    val baseScale = max(cropDiameterPx / rotW, cropDiameterPx / rotH)
    val clampedZoom = zoom.coerceIn(1f, 5f)
    val totalScale = baseScale * clampedZoom
    val drawnW = rotW * totalScale
    val drawnH = rotH * totalScale
    val maxOffsetX = ((drawnW - cropDiameterPx) / 2f).coerceAtLeast(0f)
    val maxOffsetY = ((drawnH - cropDiameterPx) / 2f).coerceAtLeast(0f)
    return CropBounds(
      baseScale = baseScale,
      totalScale = totalScale,
      maxOffsetX = maxOffsetX,
      maxOffsetY = maxOffsetY,
    )
  }

  fun cropToSquareBitmap(
    source: Bitmap,
    cropDiameterPx: Float,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    rotationDegrees: Int,
    outputSize: Int = 512,
  ): Bitmap {
    val safeSize = outputSize.coerceAtLeast(64)
    val safeCropDiameter = cropDiameterPx.coerceAtLeast(1f)
    val bounds =
      computeCropBounds(
        bitmapWidth = source.width,
        bitmapHeight = source.height,
        rotationDegrees = rotationDegrees,
        cropDiameterPx = safeCropDiameter,
        zoom = zoom,
      )
    val clampedX = offsetX.coerceIn(-bounds.maxOffsetX, bounds.maxOffsetX)
    val clampedY = offsetY.coerceIn(-bounds.maxOffsetY, bounds.maxOffsetY)

    val outScale = safeSize.toFloat() / safeCropDiameter
    val finalScale = bounds.totalScale * outScale
    val centerOut = safeSize / 2f

    val matrix =
      Matrix().apply {
        postTranslate(-source.width / 2f, -source.height / 2f)
        postRotate((((rotationDegrees % 360) + 360) % 360).toFloat())
        postScale(finalScale, finalScale)
        postTranslate(centerOut + clampedX * outScale, centerOut + clampedY * outScale)
      }

    val output = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    canvas.drawBitmap(source, matrix, paint)
    return output
  }

  suspend fun loadSampledBitmap(
    context: Context,
    uri: Uri,
    maxDimension: Int = 1600,
  ): Bitmap? =
    withContext(Dispatchers.IO) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        try {
          val source = ImageDecoder.createSource(context.contentResolver, uri)
          return@withContext ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val longest = max(w, h)
            if (longest > maxDimension && longest > 0) {
              val ratio = maxDimension.toFloat() / longest.toFloat()
              decoder.setTargetSize(
                (w * ratio).roundToInt().coerceAtLeast(1),
                (h * ratio).roundToInt().coerceAtLeast(1),
              )
            }
          }
        } catch (_: Throwable) {
          // Fallback to BitmapFactory below (e.g. in unit tests or unsupported stream URIs)
        }
      }

      try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
          BitmapFactory.decodeStream(input, null, boundsOpts)
        }
        var sampleSize = 1
        val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
        while (longest / sampleSize > maxDimension && sampleSize < 64) {
          sampleSize *= 2
        }
        val decodeOpts =
          BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
          }
        context.contentResolver.openInputStream(uri)?.use { input ->
          BitmapFactory.decodeStream(input, null, decodeOpts)
        }
      } catch (_: Throwable) {
        null
      }
    }

  suspend fun saveCroppedBitmapToCacheUri(context: Context, bitmap: Bitmap): Uri? =
    withContext(Dispatchers.IO) {
      try {
        val outFile = File(context.cacheDir, "cropped_contact_photo.jpg")
        FileOutputStream(outFile).use { fos ->
          bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        Uri.fromFile(outFile)
      } catch (_: Throwable) {
        null
      }
    }
}
