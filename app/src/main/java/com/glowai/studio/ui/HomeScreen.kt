package com.glowai.studio.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowai.studio.data.FaceId

class HomeActions(
    val camera: () -> Unit, val gallery: () -> Unit, val galleryTool: (String) -> Unit,
    val faceScan: () -> Unit, val memory: () -> Unit, val settings: () -> Unit,
)

@Composable
fun HomeScreen(refresh: Int, act: HomeActions) {
    val ctx = LocalContext.current
    val faceCount = remember(refresh) { FaceId.count(ctx) }
    val recent = remember(refresh) { Images.recent(ctx) }
    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Welcome back", color = Dim, fontSize = 13.sp)
                Row { Text("Glow", color = Tx, fontSize = 26.sp, fontWeight = FontWeight.Bold); Text("AI", color = Pink, fontSize = 26.sp, fontWeight = FontWeight.Bold); Text(" Studio", color = Tx, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            }
            Text(if (faceCount > 0) "🔒 Face ID $faceCount/6" else "Scan face",
                color = if (faceCount > 0) Green else Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (faceCount > 0) Color(0xFF16261F) else Color(0xFF2A2214))
                    .clickable(onClick = act.faceScan).padding(horizontal = 12.dp, vertical = 8.dp))
            Text("⚙", color = Dim, fontSize = 22.sp, modifier = Modifier.clickable(onClick = act.settings).padding(start = 10.dp, end = 2.dp))
        }
        if (faceCount == 0) {
            Spacer(Modifier.height(12.dp))
            Card(Modifier.clickable(onClick = act.faceScan)) {
                Text("Step 1: Scan your face (30 sec)", color = Tx, fontWeight = FontWeight.Bold)
                Text("So AI edits always keep your real face. Stored only on this phone, update any time.", color = Dim, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Big("📷", "Beauty Camera", "Live retouch + pose tips", Pink, Bg, Modifier.weight(1f), act.camera)
            Big("🖼", "Edit a photo", "From your gallery", S2, Tx, Modifier.weight(1f), act.gallery)
        }
        Spacer(Modifier.height(20.dp))
        Text("AI tools", color = Tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        val tools = listOf("✨" to "AI Edit", "🙂" to "Face", "💇" to "Hair", "💪" to "Body", "🕺" to "Pose", "🏞" to "Scene", "🖌" to "Erase / Add", "🔆" to "Enhance")
        tools.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                row.forEach { (i, n) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(S1).border(1.dp, Line, RoundedCornerShape(16.dp))
                        .clickable { act.galleryTool(n) }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(i, fontSize = 22.sp)
                        Text(n, color = Tx, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.clickable(onClick = act.memory)) {
            Text("🧠 My Style memory", color = Tx, fontWeight = FontWeight.Bold)
            Text("Your face scans, saved preferences and past commands — edit anytime.", color = Dim, fontSize = 12.sp)
        }
        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Recent edits", color = Tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                recent.forEach { f ->
                    val bmp = remember(f) { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }
                    if (bmp != null) Image(bmp, null, Modifier.size(86.dp, 110.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun Big(icon: String, title: String, sub: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.height(130.dp).clip(RoundedCornerShape(20.dp)).background(bg).clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Text(icon, fontSize = 28.sp)
        Column {
            Text(title, color = fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = fg.copy(alpha = 0.75f), fontSize = 12.sp)
        }
    }
}
