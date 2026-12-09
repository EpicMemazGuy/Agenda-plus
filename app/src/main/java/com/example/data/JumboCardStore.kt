package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.model.JumboCardConfig
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local storage & image-cropping helper for the Jumbo Plus kaart screenshot and barcode crop.
 * Uses Android's zero-permission Photo Picker URI input and writes private files inside app filesDir.
 */
object JumboCardStore {
    private const val DIR_NAME = "jumbo_card"
    private const val ORIGINAL_FILENAME = "jumbo_original.jpg"
    private const val CROPPED_FILENAME = "jumbo_cropped.png"
    private const val MAX_IMPORT_DIM_PX = 2048
    private const val MIN_CROP_SPAN = 0.08f

    fun directory(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun originalFile(context: Context): File = File(directory(context), ORIGINAL_FILENAME)

    fun croppedFile(context: Context): File = File(directory(context), CROPPED_FILENAME)

    fun hasOriginalScreenshot(context: Context): Boolean =
        originalFile(context).let { it.exists() && it.length() > 0L }

    fun hasCroppedCode(context: Context): Boolean =
        croppedFile(context).let { it.exists() && it.length() > 0L }

    /**
     * Imports a screenshot or image from [uri], normalizes EXIF rotation, caps dimensions at 2048px,
     * and stores it privately as [ORIGINAL_FILENAME].
     */
    fun importScreenshotFromUri(context: Context, uri: Uri): Result<Bitmap> = runCatching {
        val resolver = context.contentResolver

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: error("Kan de geselecteerde afbeelding niet openen.")

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) {
            error("Ongeldige afbeeldingsafmetingen.")
        }

        val sampleSize = computeInSampleSize(srcW, srcH, MAX_IMPORT_DIM_PX, MAX_IMPORT_DIM_PX)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("Kan screenshot niet decoderen.")

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val upright = applyExifOrientation(decoded, orientation)
        saveOriginalBitmap(context, upright).getOrThrow()
    }

    /**
     * Stores a normalized upright [bitmap] as the source screenshot (capped at [MAX_IMPORT_DIM_PX]).
     */
    fun saveOriginalBitmap(context: Context, bitmap: Bitmap): Result<Bitmap> = runCatching {
        val scaled = scaleDownIfNeeded(bitmap, MAX_IMPORT_DIM_PX, MAX_IMPORT_DIM_PX)
        val outFile = originalFile(context)
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 95, fos)
        }
        scaled
    }

    /**
     * Crops the stored original screenshot using normalized coordinates [0f..1f],
     * writes a lossless PNG to [CROPPED_FILENAME], persists [JumboCardConfig],
     * and returns the resulting cropped bitmap.
     */
    fun saveCropSelection(
        context: Context,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cardTitle: String = "Jumbo Plus kaart"
    ): Result<Bitmap> = runCatching {
        val orig = loadOriginalBitmap(context)
            ?: error("Upload eerst een screenshot van je Jumbo Plus kaart.")

        val clampedLeft = left.coerceIn(0f, 1f - MIN_CROP_SPAN)
        val clampedTop = top.coerceIn(0f, 1f - MIN_CROP_SPAN)
        val clampedRight = right.coerceIn(clampedLeft + MIN_CROP_SPAN, 1f)
        val clampedBottom = bottom.coerceIn(clampedTop + MIN_CROP_SPAN, 1f)

        val cropResult = cropNormalizedRegion(
            source = orig,
            left = clampedLeft,
            top = clampedTop,
            right = clampedRight,
            bottom = clampedBottom
        )

        FileOutputStream(croppedFile(context)).use { fos ->
            cropResult.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }

        val config = JumboCardConfig(
            hasCard = true,
            cropLeft = clampedLeft,
            cropTop = clampedTop,
            cropRight = clampedRight,
            cropBottom = clampedBottom,
            updatedAtMs = System.currentTimeMillis(),
            cardTitle = cardTitle.trim().ifBlank { "Jumbo Plus kaart" }
        )
        AppPreferencesStore(context).saveJumboCardConfig(config)
        cropResult
    }

    fun cropNormalizedRegion(
        source: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap {
        val clampedLeft = left.coerceIn(0f, 1f - MIN_CROP_SPAN)
        val clampedTop = top.coerceIn(0f, 1f - MIN_CROP_SPAN)
        val clampedRight = right.coerceIn(clampedLeft + MIN_CROP_SPAN, 1f)
        val clampedBottom = bottom.coerceIn(clampedTop + MIN_CROP_SPAN, 1f)

        val pxLeft = (clampedLeft * source.width).roundToInt().coerceIn(0, max(0, source.width - 2))
        val pxTop = (clampedTop * source.height).roundToInt().coerceIn(0, max(0, source.height - 2))
        val pxRight = (clampedRight * source.width).roundToInt().coerceIn(pxLeft + 1, source.width)
        val pxBottom = (clampedBottom * source.height).roundToInt().coerceIn(pxTop + 1, source.height)

        return Bitmap.createBitmap(
            source,
            pxLeft,
            pxTop,
            (pxRight - pxLeft).coerceAtLeast(1),
            (pxBottom - pxTop).coerceAtLeast(1)
        )
    }

    fun loadOriginalBitmap(context: Context, maxWidth: Int = 1600, maxHeight: Int = 2048): Bitmap? {
        val file = originalFile(context)
        if (!file.exists() || file.length() == 0L) return null
        return decodeFileCapped(file, maxWidth, maxHeight)
    }

    fun loadCroppedBitmap(context: Context, maxWidth: Int = 1400, maxHeight: Int = 1000): Bitmap? {
        val file = croppedFile(context)
        if (!file.exists() || file.length() == 0L) return null
        return decodeFileCapped(file, maxWidth, maxHeight)
    }

    /**
     * Loads a compact, white-backed RGB_565 bitmap safe for Android RemoteViews Binder IPC limits.
     */
    fun loadCroppedBitmapForWidget(
        context: Context,
        maxWidth: Int = 640,
        maxHeight: Int = 340
    ): Bitmap? {
        val raw = loadCroppedBitmap(context, maxWidth = maxWidth, maxHeight = maxHeight) ?: return null
        val scaled = scaleDownIfNeeded(raw, maxWidth, maxHeight)
        val out = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.RGB_565)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(scaled, 0f, 0f, null)
        return out
    }

    fun deleteCard(context: Context) {
        runCatching { originalFile(context).delete() }
        runCatching { croppedFile(context).delete() }
        AppPreferencesStore(context).saveJumboCardConfig(JumboCardConfig())
    }

    private fun decodeFileCapped(file: File, maxWidth: Int, maxHeight: Int): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxWidth, maxHeight)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        scaleDownIfNeeded(decoded, maxWidth, maxHeight)
    }.getOrNull()

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        if (bitmap.width <= maxWidth && bitmap.height <= maxHeight) return bitmap
        val ratio = min(
            maxWidth.toFloat() / bitmap.width.toFloat(),
            maxHeight.toFloat() / bitmap.height.toFloat()
        )
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun computeInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
