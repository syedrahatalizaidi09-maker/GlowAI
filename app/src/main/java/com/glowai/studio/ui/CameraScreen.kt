package com.glowai.studio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowai.studio.vision.Detect
import com.glowai.studio.vision.Retouch
import com.glowai.studio.vision.Warp
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Beauty camera: live face check + pose tips; the shot opens in the editor with beauty already applied. */
@Composable
fun CameraScreen(onBack: () -> Unit, onShot: (Bitmap) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var front by remember { mutableStateOf(true) }
    var mode by remember { mutableStateOf("Beauty") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var analysing by remember { mutableStateOf(false) }
    var lastRun by remember { mutableStateOf(0L) }
    val handle = remember { CaptureHandle() }
    val tips = listOf(
        "Pose tip: turn your body slightly, face to camera",
        "Pose tip: relax your shoulders, chin a bit forward",
        "Pose tip: put one hand in your pocket",
        "Pose tip: light should be in front of you",
    )

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraView(Modifier.fillMaxSize(), front, handle, onFrame = { frame ->
            val now = System.currentTimeMillis()
            if (analysing || now - lastRun < 400) return@CameraView
            lastRun = now; analysing = true
            Detect.fastFaceDetector.process(InputImage.fromBitmap(frame, 0)).addOnSuccessListener { faces ->
                status = when {
                    faces.isEmpty() -> ""
                    (faces[0].smilingProbability ?: 0f) > 0.6f -> "😊 Nice smile — take it!"
                    else -> "Face found ✓" + if (mode == "Pose") "  ·  " + tips[((now / 4000) % tips.size).toInt()] else ""
                }
            }.addOnCompleteListener { analysing = false }
        })

        Row(Modifier.fillMaxWidth().systemBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            RoundIcon("←") { onBack() }
            if (status.isNotBlank()) Text(status, color = Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).clip(RoundedCornerShape(50)).background(Bg.copy(alpha = 0.75f))
                    .padding(horizontal = 12.dp, vertical = 7.dp))
            RoundIcon("⇄") { front = !front }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Bg.copy(alpha = 0.85f)).padding(bottom = 28.dp, top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                listOf("Photo", "Beauty", "Pose").forEach { m ->
                    Text(m, color = if (m == mode) Tx else Dim, fontWeight = if (m == mode) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.sp, modifier = Modifier.clickable { mode = m }.padding(8.dp))
                }
            }
            Text(when (mode) { "Beauty" -> "Smooth skin, brighter eyes & teeth are applied automatically"; "Pose" -> "Live pose tips while you shoot"; else -> "Original photo" },
                color = Dim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 10.dp))
            Box(
                Modifier.size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).background(Pink)
                    .clickable(enabled = !busy) {
                        busy = true
                        takePhoto(handle, front, ctx) { b ->
                            if (b == null) { busy = false; return@takePhoto }
                            scope.launch {
                                val out = if (mode == "Beauty") withContext(Dispatchers.Default) {
                                    val face = Detect.face(b)
                                    if (face == null) b else {
                                        var x = Retouch.smoothSkin(b, face, 0.35f)
                                        x = Retouch.whitenTeeth(x, face, 0.3f)
                                        Warp.apply(x, Warp.faceOps(face, 0f, 0.25f))
                                    }
                                } else b
                                busy = false
                                onShot(out)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) { if (busy) CircularProgressIndicator(color = Bg, modifier = Modifier.size(30.dp)) }
        }
    }
}

@Composable
private fun RoundIcon(t: String, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).background(Bg.copy(alpha = 0.6f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { Text(t, color = Tx, fontSize = 20.sp) }
}
