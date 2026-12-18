package com.glowai.studio.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseLandmark
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Natural "liquify" style reshaping with a smooth mesh warp (like body-tune tools in beauty apps).
 * Each operation moves a soft, elliptical region; strengths are capped so results stay realistic.
 */
sealed class WarpOp {
    /** Squeeze (s>0) or widen (s<0) horizontally towards cx inside an ellipse. */
    data class Squeeze(val cx: Float, val cy: Float, val rx: Float, val ry: Float, val s: Float) : WarpOp()
    /** Grow (s>0) or shrink (s<0) around a point. */
    data class Bulge(val cx: Float, val cy: Float, val r: Float, val s: Float) : WarpOp()
    /** Stretch everything below y (legs). */
    data class StretchBelow(val y: Float, val s: Float) : WarpOp()
}

object Warp {
    private const val MW = 60
    private const val MH = 80

    private fun soft(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }

    fun apply(src: Bitmap, ops: List<WarpOp>): Bitmap {
        if (ops.isEmpty()) return src
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val verts = FloatArray((MW + 1) * (MH + 1) * 2)
        var i = 0
        for (gy in 0..MH) for (gx in 0..MW) {
            val x0 = w * gx / MW; val y0 = h * gy / MH
            var x = x0; var y = y0
            val edge = gx == 0 || gy == 0 || gx == MW || gy == MH
            for (op in ops) {
                when (op) {
                    is WarpOp.Squeeze -> {
                        val nx = (x0 - op.cx) / op.rx; val ny = (y0 - op.cy) / op.ry
                        val f = soft(1f - (nx * nx + ny * ny))
                        x -= (x0 - op.cx) * op.s * f
                    }
                    is WarpOp.Bulge -> {
                        val d = hypot(x0 - op.cx, y0 - op.cy) / op.r
                        val f = soft(1f - d * d)
                        x += (x0 - op.cx) * op.s * f
                        y += (y0 - op.cy) * op.s * f
                    }
                    is WarpOp.StretchBelow -> if (y0 > op.y) y += (y0 - op.y) * op.s
                }
            }
            if (edge) { if (gx == 0 || gx == MW) x = x0; if (gy == 0) y = y0 }
            verts[i++] = x; verts[i++] = y
        }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(src, 0f, 0f, null)  // fills any gaps at the edges
        c.drawBitmapMesh(src, MW, MH, verts, 0, null, 0, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    // ---------------------------------------------------------------- face

    /** slim 0..1, eyes 0..1 */
    fun faceOps(face: Face, slim: Float, eyes: Float): List<WarpOp> {
        val ops = mutableListOf<WarpOp>()
        val box = face.boundingBox
        val fw = box.width().toFloat(); val fh = box.height().toFloat()
        val contour = face.getContour(FaceContour.FACE)?.points
        if (slim > 0.01f) {
            val cx = box.exactCenterX()
            val jawY = contour?.maxOfOrNull { it.y }?.let { it - fh * 0.22f } ?: (box.bottom - fh * 0.25f)
            ops.add(WarpOp.Squeeze(cx, jawY, fw * 0.62f, fh * 0.42f, 0.09f * slim))
        }
        if (eyes > 0.01f) {
            for (t in listOf(FaceContour.LEFT_EYE, FaceContour.RIGHT_EYE)) {
                val pts = face.getContour(t)?.points ?: continue
                if (pts.isEmpty()) continue
                val ex = pts.map { it.x }.average().toFloat(); val ey = pts.map { it.y }.average().toFloat()
                val ew = (pts.maxOf { it.x } - pts.minOf { it.x })
                ops.add(WarpOp.Bulge(ex, ey, max(ew * 1.25f, fw * 0.12f), 0.10f * eyes))
            }
        }
        return ops
    }

    // ---------------------------------------------------------------- body

    data class BodyTune(
        val shoulders: Float = 0f,   // -1..1 (narrower .. broader)
        val chest: Float = 0f,       // -1..1
        val biceps: Float = 0f,      // -1..1
        val belly: Float = 0f,       // 0..1 slimmer
        val waist: Float = 0f,       // 0..1 slimmer
        val legs: Float = 0f,        // 0..1 longer
        val slimAll: Float = 0f,     // 0..1
    ) {
        val isZero get() = listOf(shoulders, chest, biceps, belly, waist, legs, slimAll).all { abs(it) < 0.01f }
    }

    fun bodyOps(p: Pose, t: BodyTune): List<WarpOp> {
        val ls = Detect.point(p, PoseLandmark.LEFT_SHOULDER, 0.3f) ?: return emptyList()
        val rs = Detect.point(p, PoseLandmark.RIGHT_SHOULDER, 0.3f) ?: return emptyList()
        val lh = Detect.point(p, PoseLandmark.LEFT_HIP, 0.2f)
        val rh = Detect.point(p, PoseLandmark.RIGHT_HIP, 0.2f)
        val sw = max(abs(ls.x - rs.x), 20f)
        val ms = PointF((ls.x + rs.x) / 2, (ls.y + rs.y) / 2)
        val mh = if (lh != null && rh != null) PointF((lh.x + rh.x) / 2, (lh.y + rh.y) / 2) else PointF(ms.x, ms.y + sw * 1.4f)
        val torso = max(mh.y - ms.y, sw * 0.6f)
        fun along(f: Float) = PointF(ms.x + (mh.x - ms.x) * f, ms.y + (mh.y - ms.y) * f)
        val ops = mutableListOf<WarpOp>()

        if (abs(t.shoulders) > 0.01f) ops.add(WarpOp.Squeeze(ms.x, ms.y + torso * 0.05f, sw * 0.95f, torso * 0.32f, -0.11f * t.shoulders))
        if (abs(t.chest) > 0.01f) { val c = along(0.22f); ops.add(WarpOp.Bulge(c.x, c.y, sw * 0.5f, 0.09f * t.chest)) }
        if (abs(t.biceps) > 0.01f) {
            for ((s, e) in listOf(ls to Detect.point(p, PoseLandmark.LEFT_ELBOW, 0.3f), rs to Detect.point(p, PoseLandmark.RIGHT_ELBOW, 0.3f))) {
                if (e == null) continue
                val len = hypot(e.x - s.x, e.y - s.y)
                ops.add(WarpOp.Bulge(s.x + (e.x - s.x) * 0.45f, s.y + (e.y - s.y) * 0.45f, len * 0.42f, 0.14f * t.biceps))
            }
        }
        if (t.waist > 0.01f) { val c = along(0.82f); ops.add(WarpOp.Squeeze(c.x, c.y, sw * 0.85f, torso * 0.28f, 0.10f * t.waist)) }
        if (t.belly > 0.01f) {
            val c = along(0.72f)
            ops.add(WarpOp.Squeeze(c.x, c.y, sw * 0.8f, torso * 0.34f, 0.12f * t.belly))
            ops.add(WarpOp.Bulge(c.x, c.y, sw * 0.42f, -0.05f * t.belly))
        }
        if (t.slimAll > 0.01f) { val c = along(0.6f); ops.add(WarpOp.Squeeze(c.x, c.y, sw * 1.1f, torso * 1.4f, 0.07f * t.slimAll)) }
        if (t.legs > 0.01f && lh != null && rh != null) ops.add(WarpOp.StretchBelow(min(lh.y, rh.y), 0.10f * t.legs))
        return ops
    }
}
