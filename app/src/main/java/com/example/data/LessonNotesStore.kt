package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.model.Appointment
import com.example.model.LessonNoteAttachment
import com.example.model.cleanSchoolText
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local private store for quick per-lesson notes and whiteboard photos attached via
 * Android's zero-permission Photo Picker. Automatically tags each entry by subject and date.
 */
object LessonNotesStore {
    private const val DIR_NAME = "lesson_notes"
    private const val INDEX_FILENAME = "notes_index.json"
    private const val MAX_PHOTO_DIM_PX = 1920

    fun directory(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun indexFile(context: Context): File = File(directory(context), INDEX_FILENAME)

    fun photoFile(context: Context, fileName: String): File = File(directory(context), fileName)

    fun loadNotes(context: Context): List<LessonNoteAttachment> {
        val file = indexFile(context)
        if (!file.exists() || file.length() == 0L) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        LessonNoteAttachment(
                            id = id,
                            subjectCode = o.optString("subjectCode", ""),
                            subjectName = o.optString("subjectName", ""),
                            dateIso = o.optString("dateIso", ""),
                            appointmentId = o.optLong("appointmentId", 0L),
                            lessonTitle = o.optString("lessonTitle", ""),
                            noteText = o.optString("noteText", ""),
                            photoFileName = o.optString("photoFileName", "").takeIf { it.isNotBlank() },
                            createdAtMs = o.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    private fun saveNotes(context: Context, notes: List<LessonNoteAttachment>) {
        val arr = JSONArray()
        notes.forEach { n ->
            arr.put(
                JSONObject().apply {
                    put("id", n.id)
                    put("subjectCode", n.subjectCode)
                    put("subjectName", n.subjectName)
                    put("dateIso", n.dateIso)
                    put("appointmentId", n.appointmentId)
                    put("lessonTitle", n.lessonTitle)
                    put("noteText", n.noteText)
                    put("photoFileName", n.photoFileName ?: "")
                    put("createdAtMs", n.createdAtMs)
                }
            )
        }
        indexFile(context).writeText(arr.toString(), Charsets.UTF_8)
    }

    fun addTextNote(
        context: Context,
        appointment: Appointment,
        noteText: String
    ): Result<LessonNoteAttachment> = runCatching {
        val trimmed = noteText.trim()
        require(trimmed.isNotEmpty()) { "Notitie mag niet leeg zijn." }
        val entry = LessonNoteAttachment(
            id = UUID.randomUUID().toString(),
            subjectCode = appointment.subjectCode.trim().lowercase(Locale.ROOT),
            subjectName = appointment.subjectName.cleanSchoolText()
                ?: appointment.title.cleanSchoolText()
                ?: "Les",
            dateIso = appointment.dateIso,
            appointmentId = appointment.id,
            lessonTitle = appointment.title.cleanSchoolText() ?: appointment.subjectName,
            noteText = trimmed,
            photoFileName = null,
            createdAtMs = System.currentTimeMillis()
        )
        val updated = listOf(entry) + loadNotes(context)
        saveNotes(context, updated)
        entry
    }

    fun addPhotoNote(
        context: Context,
        appointment: Appointment,
        uri: Uri,
        caption: String = ""
    ): Result<LessonNoteAttachment> = runCatching {
        val resolver = context.contentResolver
        val tempFile = File.createTempFile("lesson_wb_", ".tmp", context.cacheDir)
        try {
            val inputStream = resolver.openInputStream(uri)
                ?: resolver.openAssetFileDescriptor(uri, "r")?.createInputStream()
                ?: error("Kan de geselecteerde bordfoto niet openen.")

            inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                error("Geselecteerde afbeelding is leeg.")
            }

            val bitmap = decodeAndScaleTempImage(tempFile)
            val fileName = "note_${UUID.randomUUID()}.jpg"
            FileOutputStream(photoFile(context, fileName)).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }

            val entry = LessonNoteAttachment(
                id = UUID.randomUUID().toString(),
                subjectCode = appointment.subjectCode.trim().lowercase(Locale.ROOT),
                subjectName = appointment.subjectName.cleanSchoolText()
                    ?: appointment.title.cleanSchoolText()
                    ?: "Les",
                dateIso = appointment.dateIso,
                appointmentId = appointment.id,
                lessonTitle = appointment.title.cleanSchoolText() ?: appointment.subjectName,
                noteText = caption.trim().ifBlank { "Bordfoto • ${appointment.dateIso.ifBlank { "Les" }}" },
                photoFileName = fileName,
                createdAtMs = System.currentTimeMillis()
            )
            val updated = listOf(entry) + loadNotes(context)
            saveNotes(context, updated)
            entry
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /**
     * Stores an in-memory bitmap directly as a whiteboard photo attachment (useful for tests or exports).
     */
    fun addBitmapPhotoNote(
        context: Context,
        appointment: Appointment,
        bitmap: Bitmap,
        caption: String = ""
    ): Result<LessonNoteAttachment> = runCatching {
        val scaled = scaleDownIfNeeded(bitmap, MAX_PHOTO_DIM_PX, MAX_PHOTO_DIM_PX)
        val fileName = "note_${UUID.randomUUID()}.jpg"
        FileOutputStream(photoFile(context, fileName)).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
        }
        val entry = LessonNoteAttachment(
            id = UUID.randomUUID().toString(),
            subjectCode = appointment.subjectCode.trim().lowercase(Locale.ROOT),
            subjectName = appointment.subjectName.cleanSchoolText()
                ?: appointment.title.cleanSchoolText()
                ?: "Les",
            dateIso = appointment.dateIso,
            appointmentId = appointment.id,
            lessonTitle = appointment.title.cleanSchoolText() ?: appointment.subjectName,
            noteText = caption.trim().ifBlank { "Bordfoto" },
            photoFileName = fileName,
            createdAtMs = System.currentTimeMillis()
        )
        val updated = listOf(entry) + loadNotes(context)
        saveNotes(context, updated)
        entry
    }

    fun deleteNote(context: Context, noteId: String): List<LessonNoteAttachment> {
        val current = loadNotes(context)
        val target = current.firstOrNull { it.id == noteId }
        if (target?.photoFileName != null) {
            runCatching { photoFile(context, target.photoFileName).delete() }
        }
        val remaining = current.filterNot { it.id == noteId }
        saveNotes(context, remaining)
        return remaining
    }

    fun loadPhotoBitmap(
        context: Context,
        photoFileName: String?,
        maxWidth: Int = 1200,
        maxHeight: Int = 1200
    ): Bitmap? {
        if (photoFileName.isNullOrBlank()) return null
        val file = photoFile(context, photoFileName)
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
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
    }

    fun matchesSubject(note: LessonNoteAttachment, subjectCode: String, subjectName: String): Boolean {
        val cleanCode = subjectCode.trim().lowercase(Locale.ROOT)
        val cleanName = subjectName.trim().lowercase(Locale.ROOT)
        val noteCode = note.subjectCode.trim().lowercase(Locale.ROOT)
        val noteName = note.subjectName.trim().lowercase(Locale.ROOT)
        return (cleanCode.isNotBlank() && noteCode == cleanCode) ||
            (cleanName.isNotBlank() && (noteName == cleanName || noteName.contains(cleanName) || cleanName.contains(noteName)))
    }

    private fun decodeAndScaleTempImage(file: File): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val modern = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val srcW = info.size.width
                    val srcH = info.size.height
                    if (srcW > MAX_PHOTO_DIM_PX || srcH > MAX_PHOTO_DIM_PX) {
                        val ratio = min(
                            MAX_PHOTO_DIM_PX.toFloat() / srcW.toFloat().coerceAtLeast(1f),
                            MAX_PHOTO_DIM_PX.toFloat() / srcH.toFloat().coerceAtLeast(1f)
                        )
                        decoder.setTargetSize(
                            (srcW * ratio).roundToInt().coerceAtLeast(1),
                            (srcH * ratio).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
            if (modern != null) return modern
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) error("Ongeldige afbeeldingsafmetingen.")

        val sampleSize = computeInSampleSize(srcW, srcH, MAX_PHOTO_DIM_PX, MAX_PHOTO_DIM_PX)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: error("Kan foto niet decoderen.")

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val upright = applyExifOrientation(decoded, orientation)
        return scaleDownIfNeeded(upright, MAX_PHOTO_DIM_PX, MAX_PHOTO_DIM_PX)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        if (bitmap.width <= maxWidth && bitmap.height <= maxHeight) return bitmap
        val ratio = min(
            maxWidth.toFloat() / bitmap.width.toFloat(),
            maxHeight.toFloat() / bitmap.height.toFloat()
        )
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
    }

    private fun computeInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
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
