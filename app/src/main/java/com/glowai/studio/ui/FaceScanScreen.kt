package com.glowai.studio.ui

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowai.studio.data.FaceId
import com.glowai.studio.vision.Detect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import kotlin.math.abs

private fun cropFace(b: Bitmap, box: Rect): Bitmap {
    val side = (maxOf(box.width(), box.height()) * 1.8f).toInt()
    val cx = box.centerX(); val cy = box.centerY() - box.height() / 12
    val l = (cx - side / 2).coerceIn(0, maxOf(0, b.width - 1)); val t = (cy - side / 2).coerceIn(0, maxOf(0, b.height - 1))
    val w = minOf(side, b.width - l); val h = minOf(side, b.height - t)
    val c = Bitmap.createBitmap(b, l, t, w, h)
    return Images.scale(c, 640)
}

private fun matches(angle: String, f: Face): Boolean = when (angle) {
    "front" -> abs(f.headEulerAngleY) < 8 && abs(f.headEulerAngleX) < 10
    "left" -> f.headEulerAngleY > 22
    "right" -> f.headEulerAngleY < -22
    "up" -> f.headEulerAngleX > 12 && abs(f.headEulerAngleY) < 15
    "down" -> f.headEulerAngleX < -10 && abs(f.headEulerAngleY) < 15
    "smile" -> (f.smilingProbability ?: 0f) > 0.7f && abs(f.headEulerAngleY) < 15
    else -> false
}

/**
 * Face ID scan: captures each angle automatically when the head is in position.
 * [only] = scan just these angles (update), else all 6.
 */
@Composable
fun FaceScanScreen(only: List<String>?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val steps = remember { FaceId.angles.filter { only == null || it.first in only } }
    var index by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf("Put your face inside the circle") }
    var lastShot by remember { mutableStateOf<Bitmap?>(null) }
    var holdSince by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var lastRun by remember { mutableStateOf(0L) }
    val done = index >= steps.size

    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
        TopBar(if (only == null) "Face ID scan" else "Update Face ID", onDone) {
            Text("${minOf(index + 1, steps.size)} / ${steps.size}", color = Dim, modifier = Modifier.padding(end = 16.dp))
        }
        Text("We save your face from different angles so every AI edit keeps YOUR real face. Stored only on this phone — update it any time.",
            color = Dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(16.dp))
        Box(Modifier.align(Alignment.CenterHorizontally).size(300.dp, 380.dp).clip(RoundedCornerShape(28.dp)).background(S1)) {
            if (!done) {
                CameraView(Modifier.fillMaxSize(), front = true, onFrame = { frame ->
                    val now = System.currentTimeMillis()
                    if (busy || now - lastRun < 150) return@CameraView
                    lastRun = now
                    busy = true
                    Detect.fastFaceDetector.process(InputImage.fromBitmap(frame, 0))
                        .addOnSuccessListener { faces ->
                            val f = faces.maxByOrNull { it.boundingBox.width() }
                            val (angle, text) = steps.getOrNull(index) ?: return@addOnSuccessListener
                            when {
                                f == null -> { hint = "No face found — move closer, good light"; holdSince = 0 }
                                f.boundingBox.width() < frame.width * 0.22f -> { hint = "Come a little closer"; holdSince = 0 }
                                matches(angle, f) -> {
                                    if (holdSince == 0L) holdSince = now
                                    hint = "Hold still…"
                                    if (now - holdSince > 600) {
                                        val crop = cropFace(frame, f.boundingBox)
                                        FaceId.save(ctx, angle, crop)
                                        lastShot = crop
                                        holdSince = 0
                                        index++
                                        hint = steps.getOrNull(index)?.second ?: "All done!"
                                    }
                                }
                                else -> { hint = text; holdSince = 0 }
                            }
                        }
                        .addOnCompleteListener { busy = false }
                })
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("✓", color = Green, fontSize = 64.sp)
                    Text("Face ID saved", color = Tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 30.dp, bottom = 70.dp).border(3.dp, Pink, CircleShape))
            Text(if (done) "Done" else hint, color = Tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(50))
                    .background(Bg.copy(alpha = 0.85f)).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            steps.forEachIndexed { i, (a, _) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val saved = i < index
                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (saved) Green.copy(alpha = 0.2f) else if (i == index) Pink else S2),
                        contentAlignment = Alignment.Center) {
                        Text(if (saved) "✓" else "${i + 1}", color = if (saved) Green else if (i == index) Bg else Dim, fontWeight = FontWeight.Bold)
                    }
                    Text(a.replaceFirstChar { it.uppercase() }, color = if (i == index) Tx else Dim, fontSize = 11.sp)
                }
            }
        }
        lastShot?.let {
            Spacer(Modifier.height(14.dp))
            Image(it.asImageBitmap(), null, Modifier.align(Alignment.CenterHorizontally).size(64.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!done) {
                OutlinedButton(onClick = { if (index < steps.size) index++ }, modifier = Modifier.weight(1f).height(50.dp)) { Text("Skip angle") }
            }
            Button(onClick = onDone, modifier = Modifier.weight(1f).height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text(if (done) "Finish" else "Stop", color = Bg, fontWeight = FontWeight.Bold) }
        }
    }
}
