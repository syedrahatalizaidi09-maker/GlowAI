package com.glowai.studio.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File

/** The photo being edited, shared between screens. */
object Session {
    var photo: Bitmap? = null
    var original: Bitmap? = null
    fun start(b: Bitmap) { photo = b; original = b }
}

object Images {
    const val MAX_SIDE = 2048

    fun scale(b: Bitmap, maxSide: Int = MAX_SIDE): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= maxSide) return b
        val f = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    fun load(ctx: Context, uri: Uri): Bitmap? = try {
        val b = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val m = maxOf(info.size.width, info.size.height)
                if (m > MAX_SIDE) { val f = MAX_SIDE.toFloat() / m; d.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt()) }
            }
        } else {
            val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            val rot = ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
                }
            } ?: 0f
            raw?.let { if (rot != 0f) Bitmap.createBitmap(it, 0, 0, it.width, it.height, Matrix().apply { postRotate(rot) }, true) else it }
        }
        b?.let { scale(it.copy(Bitmap.Config.ARGB_8888, false)) }
    } catch (e: Exception) { null }

    /** Saves to Pictures/GlowAI. Returns true on success. */
    fun saveToGallery(ctx: Context, b: Bitmap): Boolean = try {
        val name = "GlowAI_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GlowAI")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: error("no uri")
            ctx.contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "GlowAI").apply { mkdirs() }
            val f = File(dir, name)
            f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            @Suppress("DEPRECATION")
            ctx.sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(f)))
        }
        true
    } catch (e: Exception) { false }

    fun share(ctx: Context, b: Bitmap) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "GlowAI.jpg")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Recent edits saved by the app (internal copies for the Home screen). */
    fun recent(ctx: Context): List<File> =
        (File(ctx.filesDir, "recent").listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }.take(10)

    fun addRecent(ctx: Context, b: Bitmap) {
        val dir = File(ctx.filesDir, "recent").apply { mkdirs() }
        File(dir, "${System.currentTimeMillis()}.jpg").outputStream().use { scale(b, 600).compress(Bitmap.CompressFormat.JPEG, 85, it) }
        (dir.listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }.drop(12).forEach { it.delete() }
    }
}
