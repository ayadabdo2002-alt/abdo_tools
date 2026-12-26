package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.model.ProductConstraints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

sealed interface ImageProcessResult {
    data class Success(val dataUri: String) : ImageProcessResult
    data class Error(val message: String) : ImageProcessResult
}

/**
 * Reads an image picked via the zero-permission Android Photo Picker, downscales it
 * to a crisp catalog size, and compresses it to a JPEG Base64 data URI strictly within
 * Firestore security rule limits (<= 250,000 chars).
 */
suspend fun processPickedImageToDataUri(
    context: Context,
    uri: Uri
): ImageProcessResult = withContext(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver

        // Pass 1: Read bounds only
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: return@withContext ImageProcessResult.Error("تعذرت قراءة الصورة المحددة.")

        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return@withContext ImageProcessResult.Error("ملف الصورة غير مدعوم.")
        }

        // Compute power-of-two subsampling to target ~640px max side
        val targetMaxPx = 640
        var sampleSize = 1
        val maxDim = max(boundsOptions.outWidth, boundsOptions.outHeight)
        while ((maxDim / sampleSize) > targetMaxPx * 2) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return@withContext ImageProcessResult.Error("تعذر فك ترميز الصورة المحددة.")

        val scaled = scaleDownIfNeeded(decoded, targetMaxPx)
        if (scaled !== decoded) {
            decoded.recycle()
        }

        val maxAllowedChars = ProductConstraints.MAX_IMAGE_DATA_LENGTH - 10_000
        var currentBitmap = scaled
        var quality = 78

        try {
            repeat(6) {
                val out = ByteArrayOutputStream()
                currentBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val bytes = out.toByteArray()
                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val dataUri = "data:image/jpeg;base64,$encoded"
                if (dataUri.length <= maxAllowedChars) {
                    return@withContext ImageProcessResult.Success(dataUri)
                }
                quality -= 12
                if (quality < 40) {
                    quality = 62
                    val smaller = scaleDownIfNeeded(currentBitmap, (max(currentBitmap.width, currentBitmap.height) * 0.72f).toInt())
                    if (smaller !== currentBitmap) {
                        currentBitmap.recycle()
                        currentBitmap = smaller
                    }
                }
            }
            ImageProcessResult.Error("حجم الصورة كبير جداً. يرجى اختيار صورة أخرى أصغر.")
        } finally {
            if (!currentBitmap.isRecycled) {
                currentBitmap.recycle()
            }
        }
    } catch (_: Exception) {
        ImageProcessResult.Error("تعذرت معالجة الصورة المحددة.")
    }
}

private fun scaleDownIfNeeded(source: Bitmap, maxSidePx: Int): Bitmap {
    val width = source.width
    val height = source.height
    val longest = max(width, height)
    if (longest <= maxSidePx || maxSidePx <= 0) return source
    val scale = maxSidePx.toFloat() / longest.toFloat()
    val newWidth = (width * scale).toInt().coerceAtLeast(1)
    val newHeight = (height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
}
