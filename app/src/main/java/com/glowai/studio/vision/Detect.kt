package com.glowai.studio.vision

import android.graphics.Bitmap
import android.graphics.PointF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.tasks.await

/** On-device (offline, free) detection with Google ML Kit. */
object Detect {
    private val faceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
        )
    }
    val fastFaceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
        )
    }
    private val poseDetector by lazy {
        PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE).build())
    }
    private val segmenter by lazy {
        Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
    }

    /** The largest face in the picture (with contours), or null. */
    suspend fun face(b: Bitmap): Face? = try {
        faceDetector.process(InputImage.fromBitmap(b, 0)).await()
            .maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
    } catch (e: Exception) { null }

    suspend fun pose(b: Bitmap): Pose? = try {
        poseDetector.process(InputImage.fromBitmap(b, 0)).await().takeIf { it.allPoseLandmarks.isNotEmpty() }
    } catch (e: Exception) { null }

    suspend fun personMask(b: Bitmap): SegmentationMask? = try {
        segmenter.process(InputImage.fromBitmap(b, 0)).await()
    } catch (e: Exception) { null }

    fun point(p: Pose, type: Int, minLikelihood: Float = 0.5f): PointF? =
        p.getPoseLandmark(type)?.takeIf { it.inFrameLikelihood >= minLikelihood }?.position

    /** Short human description of what the body is doing (used to suggest poses). */
    fun describe(p: Pose?): String {
        if (p == null) return "No body found — use a photo where your upper body is visible."
        val ls = point(p, PoseLandmark.LEFT_SHOULDER); val rs = point(p, PoseLandmark.RIGHT_SHOULDER)
        val lh = point(p, PoseLandmark.LEFT_HIP); val rh = point(p, PoseLandmark.RIGHT_HIP)
        val lk = point(p, PoseLandmark.LEFT_KNEE); val rk = point(p, PoseLandmark.RIGHT_KNEE)
        val lw = point(p, PoseLandmark.LEFT_WRIST); val rw = point(p, PoseLandmark.RIGHT_WRIST)
        val parts = mutableListOf<String>()
        val n = p.allPoseLandmarks.count { it.inFrameLikelihood > 0.5f }
        parts.add(if (lk != null || rk != null) "full body" else if (lh != null || rh != null) "half body" else "upper body")
        if (ls != null && rs != null && lh != null && rh != null) {
            val shoulderW = kotlin.math.abs(ls.x - rs.x)
            val torso = kotlin.math.abs((lh.y + rh.y) / 2 - (ls.y + rs.y) / 2)
            parts.add(if (shoulderW < torso * 0.35f) "side-on" else "facing the camera")
            if (lk != null && kotlin.math.abs(lk.y - lh.y) < torso * 0.35f) parts.add("sitting")
        }
        if (lw != null && ls != null && lw.y < ls.y || rw != null && rs != null && rw.y < rs.y) parts.add("hand raised")
        return "AI read: $n body points · " + parts.joinToString(" · ")
    }
}
