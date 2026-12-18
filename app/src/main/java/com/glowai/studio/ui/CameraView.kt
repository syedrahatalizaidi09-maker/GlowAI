package com.glowai.studio.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/** Upright (and mirrored for the front camera) bitmap from a camera frame. */
fun ImageProxy.uprightBitmap(front: Boolean): Bitmap {
    val b = toBitmap()
    val m = Matrix().apply {
        postRotate(imageInfo.rotationDegrees.toFloat())
        if (front) postScale(-1f, 1f)
    }
    return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
}

class CaptureHandle { var capture: ImageCapture? = null }

/**
 * Camera preview. [onFrame] gets upright frames for analysis (keep it fast; it runs on a background thread).
 */
@Composable
fun CameraView(
    modifier: Modifier,
    front: Boolean,
    handle: CaptureHandle? = null,
    onFrame: ((Bitmap) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val exec = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(front) {
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get(); provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val useCases = mutableListOf<androidx.camera.core.UseCase>(preview)
                if (handle != null) {
                    val cap = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
                    handle.capture = cap
                    useCases.add(cap)
                }
                if (onFrame != null) {
                    val a = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                    a.setAnalyzer(exec) { img ->
                        try { onFrame(img.uprightBitmap(front)) } catch (_: Exception) {} finally { img.close() }
                    }
                    useCases.add(a)
                }
                p.unbindAll()
                p.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
                    *useCases.toTypedArray())
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { try { provider?.unbindAll() } catch (_: Exception) {} }
    }
    AndroidView(factory = { view }, modifier = modifier)
}

fun takePhoto(handle: CaptureHandle, front: Boolean, ctx: android.content.Context, onDone: (Bitmap?) -> Unit) {
    val cap = handle.capture ?: return onDone(null)
    cap.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            val b = try { image.uprightBitmap(front) } catch (e: Exception) { null }
            image.close()
            onDone(b?.let { Images.scale(it) })
        }
        override fun onError(exception: ImageCaptureException) { onDone(null) }
    })
}
