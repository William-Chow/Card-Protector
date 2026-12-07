package com.kotlin.card.photo

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How a cover hides what is under it. */
enum class CoverStyle {
    /** A solid block. Nothing of the original survives under it. */
    Solid,

    /**
     * Blocks so coarse that a line of text becomes one or two rows of squares.
     * Fine pixelation of text can be reversed by guessing; this cannot.
     */
    Pixelate
}

/**
 * The largest picture the editor works on, in pixels. A 12 MP photo is scaled to
 * this; a phone screenshot, even a long scrolling one, is not touched.
 */
private const val MAX_PIXELS = 9_000_000

/** A picture opened for editing, and whether it should be saved back as a JPEG. */
class OpenedPhoto(val bitmap: Bitmap, val isJpeg: Boolean)

/**
 * Decode [uri] as a software bitmap the editor can read and draw on, applying
 * the EXIF rotation and scaling it down to [MAX_PIXELS] if it is larger.
 */
fun openPhoto(context: Context, uri: Uri): OpenedPhoto {
    val type = context.contentResolver.getType(uri).orEmpty()
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val pixels = info.size.width.toLong() * info.size.height
        if (pixels > MAX_PIXELS) {
            val scale = sqrt(MAX_PIXELS.toDouble() / pixels)
            decoder.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1)
            )
        }
    }
    val jpeg = type == "image/jpeg" || type == "image/jpg" || type == "image/heic" || type == "image/heif"
    return OpenedPhoto(bitmap, jpeg)
}

/**
 * A new bitmap: [source] with every one of [covers] burned into its pixels.
 *
 * The result is built from pixels alone, so nothing of the original file — its
 * EXIF block with location, time and camera — carries over to what is shared.
 */
fun renderCovered(source: Bitmap, covers: List<Box>, style: CoverStyle): Bitmap {
    val out = source.copy(Bitmap.Config.ARGB_8888, true)
    if (covers.isEmpty()) return out
    val canvas = Canvas(out)
    val solid = Paint().apply { color = 0xFF111111.toInt() }
    val nearest = Paint().apply { isFilterBitmap = false }
    for (cover in covers) {
        val rect = Rect(
            cover.left.toInt().coerceIn(0, out.width),
            cover.top.toInt().coerceIn(0, out.height),
            kotlin.math.ceil(cover.right).toInt().coerceIn(0, out.width),
            kotlin.math.ceil(cover.bottom).toInt().coerceIn(0, out.height)
        )
        if (rect.width() <= 0 || rect.height() <= 0) continue
        when (style) {
            CoverStyle.Solid -> canvas.drawRect(rect, solid)
            CoverStyle.Pixelate -> {
                // A block half the cover's shorter side, never under 12px: a line
                // of text ends up at most two blocks tall.
                val block = maxOf(12, minOf(rect.width(), rect.height()) / 2)
                val crop = Bitmap.createBitmap(source, rect.left, rect.top, rect.width(), rect.height())
                val small = Bitmap.createScaledBitmap(
                    crop,
                    maxOf(1, rect.width() / block),
                    maxOf(1, rect.height() / block),
                    true
                )
                canvas.drawBitmap(small, null, rect, nearest)
                if (small !== crop) small.recycle()
                if (crop !== source) crop.recycle()
            }
        }
    }
    return out
}

private fun fileName(isJpeg: Boolean): String =
    "card-pro-" + System.currentTimeMillis() + if (isJpeg) ".jpg" else ".png"

private fun Bitmap.writeTo(stream: java.io.OutputStream, isJpeg: Boolean) {
    if (isJpeg) compress(Bitmap.CompressFormat.JPEG, 92, stream)
    else compress(Bitmap.CompressFormat.PNG, 100, stream)
}

/**
 * Hand [bitmap] to the share sheet. It goes through the app's private cache —
 * the same folder the card image uses, and only the latest file is kept.
 */
fun sharePhoto(context: Context, bitmap: Bitmap, isJpeg: Boolean) {
    val dir = File(context.cacheDir, "images").apply { mkdirs() }
    dir.listFiles()?.filter { it.name.startsWith("card-pro-") }?.forEach { it.delete() }
    val file = File(dir, fileName(isJpeg))
    FileOutputStream(file).use { bitmap.writeTo(it, isJpeg) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val share = Intent(Intent.ACTION_SEND).apply {
        type = if (isJpeg) "image/jpeg" else "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = android.content.ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(share, null))
}

/** Whether [savePhoto] is available: it needs no permission from Android 10 on. */
val canSaveWithoutPermission: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

/** Save [bitmap] to Pictures/Card Pro in the phone's gallery. */
@RequiresApi(Build.VERSION_CODES.Q)
fun savePhoto(context: Context, bitmap: Bitmap, isJpeg: Boolean): Boolean {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName(isJpeg))
        put(MediaStore.Images.Media.MIME_TYPE, if (isJpeg) "image/jpeg" else "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Card Pro")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        resolver.openOutputStream(uri)?.use { bitmap.writeTo(it, isJpeg) } ?: error("No stream")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        false
    }
}
