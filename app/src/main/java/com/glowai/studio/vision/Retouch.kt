package com.glowai.studio.vision

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.segmentation.SegmentationMask
import kotlin.math.abs
import kotlin.math.hypot

/** Local (offline) retouching: skin, teeth, sharpening, colour, background. */
object Retouch {

    fun blur(src: Bitmap, factor: Int): Bitmap {
        val small = Bitmap.createScaledBitmap(src, maxOf(1, src.width / factor), maxOf(1, src.height / factor), true)
        val mid = Bitmap.createScaledBitmap(small, maxOf(1, src.width / (factor / 2).coerceAtLeast(1)), maxOf(1, src.height / (factor / 2).coerceAtLeast(1)), true)
        return Bitmap.createScaledBitmap(mid, src.width, src.height, true)
    }

    private fun path(pts: List<PointF>?): Path? {
        if (pts.isNullOrEmpty()) return null
        return Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
    }

    /** Smooths skin inside the face (keeps eyes, brows and lips sharp). amount 0..1 */
    fun smoothSkin(src: Bitmap, face: Face, amount: Float): Bitmap {
        if (amount < 0.01f) return src
        val facePath = path(face.getContour(FaceContour.FACE)?.points) ?: return src
        val w = src.width; val h = src.height
        val feather = face.boundingBox.width() * 0.04f + 2f

        // soft mask: face minus eyes/brows/lips
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val mc = Canvas(mask)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; maskFilter = BlurMaskFilter(feather, BlurMaskFilter.Blur.NORMAL) }
        mc.drawPath(facePath, p)
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            maskFilter = BlurMaskFilter(feather * 0.6f, BlurMaskFilter.Blur.NORMAL)
            style = Paint.Style.FILL_AND_STROKE; strokeWidth = feather * 1.5f
        }
        listOf(FaceContour.LEFT_EYE, FaceContour.RIGHT_EYE, FaceContour.UPPER_LIP_TOP, FaceContour.LOWER_LIP_BOTTOM,
            FaceContour.LEFT_EYEBROW_TOP, FaceContour.RIGHT_EYEBROW_TOP, FaceContour.LEFT_EYEBROW_BOTTOM, FaceContour.RIGHT_EYEBROW_BOTTOM)
            .forEach { t -> path(face.getContour(t)?.points)?.let { mc.drawPath(it, clear) } }
        // lips as one area
        val lips = (face.getContour(FaceContour.UPPER_LIP_TOP)?.points ?: emptyList()) +
            (face.getContour(FaceContour.LOWER_LIP_BOTTOM)?.points ?: emptyList()).reversed()
        path(lips)?.let { mc.drawPath(it, clear) }

        // blurred skin layer, masked
        val factor = (face.boundingBox.width() / 45).coerceIn(4, 16)
        val blurred = blur(src, factor).copy(Bitmap.Config.ARGB_8888, true)
        val bc = Canvas(blurred)
        bc.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })

        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(blurred, 0f, 0f, Paint().apply { alpha = (amount.coerceIn(0f, 1f) * 190).toInt() })
        return out
    }

    /** Whitens teeth inside the mouth opening. amount 0..1 */
    fun whitenTeeth(src: Bitmap, face: Face, amount: Float): Bitmap {
        if (amount < 0.01f) return src
        val up = face.getContour(FaceContour.UPPER_LIP_BOTTOM)?.points ?: return src
        val low = face.getContour(FaceContour.LOWER_LIP_TOP)?.points ?: return src
        val mouth = path(up + low.reversed()) ?: return src
        val cm = ColorMatrix().apply { setSaturation(1f - 0.7f * amount) }
        val b = 1f + 0.18f * amount
        cm.postConcat(ColorMatrix(floatArrayOf(b, 0f, 0f, 0f, 8f * amount, 0f, b, 0f, 0f, 8f * amount, 0f, 0f, b + 0.04f * amount, 0f, 12f * amount, 0f, 0f, 0f, 1f, 0f)))
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        c.save(); c.clipPath(mouth)
        c.drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
        c.restore()
        return out
    }

    /** Brightness / warmth / saturation / sharpness. */
    fun adjust(src: Bitmap, brightness: Float, warmth: Float, saturation: Float, sharpen: Float): Bitmap {
        var out = src
        if (abs(brightness) > 0.01f || abs(warmth) > 0.01f || abs(saturation) > 0.01f) {
            val cm = ColorMatrix().apply { setSaturation(1f + saturation) }
            val br = brightness * 40f
            cm.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, br + warmth * 18f,
                0f, 1f, 0f, 0f, br + warmth * 4f,
                0f, 0f, 1f, 0f, br - warmth * 18f,
                0f, 0f, 0f, 1f, 0f)))
            out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
        }
        if (sharpen > 0.01f) out = unsharp(out, sharpen)
        return out
    }

    /** Unsharp mask for HD-like detail. amount 0..1 */
    fun unsharp(src: Bitmap, amount: Float): Bitmap {
        val w = src.width; val h = src.height
        val a = IntArray(w * h); src.getPixels(a, 0, w, 0, 0, w, h)
        val bl = blur(src, 4)
        val b = IntArray(w * h); bl.getPixels(b, 0, w, 0, 0, w, h)
        val k = 1.2f * amount
        for (i in a.indices) {
            val p = a[i]; val q = b[i]
            fun ch(sh: Int): Int {
                val x = (p shr sh) and 0xff; val y = (q shr sh) and 0xff
                return (x + k * (x - y)).toInt().coerceIn(0, 255)
            }
            a[i] = (p and -0x1000000) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Person cut-out mask (alpha) from ML Kit selfie segmentation. */
    fun maskBitmap(m: SegmentationMask, w: Int, h: Int): Bitmap {
        val buf = m.buffer; buf.rewind()
        val mw = m.width; val mh = m.height
        val px = IntArray(mw * mh)
        for (i in 0 until mw * mh) {
            val conf = buf.float
            val a = ((conf - 0.25f) / 0.5f).coerceIn(0f, 1f)
            px[i] = ((a * 255).toInt() shl 24)
        }
        val small = Bitmap.createBitmap(px, mw, mh, Bitmap.Config.ARGB_8888)
        return Bitmap.createScaledBitmap(small, w, h, true)
    }

    /** Puts the person on a new background (blurred original, colour, or another picture). */
    fun replaceBackground(src: Bitmap, mask: Bitmap, background: Bitmap): Bitmap {
        val person = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(person).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        val out = Bitmap.createScaledBitmap(background, src.width, src.height, true).copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(person, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun solid(w: Int, h: Int, color: Int): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    // ---------------------------------------------------------------- identity check

    /**
     * Compares face geometry (proportions between eyes, nose, mouth, face outline) of two photos.
     * Returns 0..100, or null when it can't compare (no face / head turned).
     */
    fun faceMatch(a: Face?, b: Face?): Int? {
        if (a == null || b == null) return null
        if (abs(a.headEulerAngleY - b.headEulerAngleY) > 15 || abs(b.headEulerAngleY) > 25) return null
        fun f(face: Face): FloatArray? {
            val le = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: return null
            val re = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: return null
            val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: return null
            val ml = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: return null
            val mr = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: return null
            val mb = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position ?: return null
            val eyeD = hypot(le.x - re.x, le.y - re.y).coerceAtLeast(1f)
            val eyeMid = PointF((le.x + re.x) / 2, (le.y + re.y) / 2)
            val outline = face.getContour(FaceContour.FACE)?.points
            val faceW = outline?.let { it.maxOf { p -> p.x } - it.minOf { p -> p.x } } ?: face.boundingBox.width().toFloat()
            val faceH = outline?.let { it.maxOf { p -> p.y } - it.minOf { p -> p.y } } ?: face.boundingBox.height().toFloat()
            return floatArrayOf(
                eyeD / faceW,
                hypot(nose.x - eyeMid.x, nose.y - eyeMid.y) / eyeD,
                hypot(mr.x - ml.x, mr.y - ml.y) / eyeD,
                hypot(mb.x - eyeMid.x, mb.y - eyeMid.y) / eyeD,
                faceH / faceW,
            )
        }
        val x = f(a) ?: return null
        val y = f(b) ?: return null
        val diff = x.indices.map { abs(x[it] - y[it]) / x[it].coerceAtLeast(0.01f) }.average().toFloat()
        return (100 - diff * 250).toInt().coerceIn(0, 100)
    }
}
