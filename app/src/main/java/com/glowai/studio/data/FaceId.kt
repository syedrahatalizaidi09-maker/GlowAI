package com.glowai.studio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** The user's face from 6 angles, stored only in the app's private storage. Can be updated any time. */
object FaceId {
    val angles = listOf(
        "front" to "Look straight at the camera",
        "left" to "Turn your head slowly to one side",
        "right" to "Now turn to the other side",
        "up" to "Tilt your chin up a little",
        "down" to "Tilt your chin down a little",
        "smile" to "Look straight and smile",
    )

    private fun dir(ctx: Context) = File(ctx.filesDir, "faceid").apply { mkdirs() }
    fun file(ctx: Context, angle: String) = File(dir(ctx), "$angle.jpg")

    fun save(ctx: Context, angle: String, bmp: Bitmap) {
        file(ctx, angle).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    fun has(ctx: Context, angle: String) = file(ctx, angle).exists()
    fun count(ctx: Context) = angles.count { has(ctx, it.first) }
    fun isReady(ctx: Context) = has(ctx, "front")
    fun lastUpdated(ctx: Context): Long = angles.mapNotNull { file(ctx, it.first).takeIf { f -> f.exists() }?.lastModified() }.maxOrNull() ?: 0L

    fun load(ctx: Context, angle: String): Bitmap? =
        file(ctx, angle).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) }

    /** Up to [max] reference pictures for the AI (front first). */
    fun references(ctx: Context, max: Int = 4): List<Pair<String, Bitmap>> =
        listOf("front", "smile", "left", "right", "up", "down").mapNotNull { a -> load(ctx, a)?.let { a to it } }.take(max)

    fun delete(ctx: Context, angle: String? = null) {
        if (angle == null) angles.forEach { file(ctx, it.first).delete() } else file(ctx, angle).delete()
    }
}
