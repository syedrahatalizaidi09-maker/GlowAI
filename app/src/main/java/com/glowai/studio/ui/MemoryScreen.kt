package com.glowai.studio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowai.studio.data.FaceId
import com.glowai.studio.data.Pref
import com.glowai.studio.data.Prefs
import com.glowai.studio.data.StyleMemory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MemoryScreen(onBack: () -> Unit, onScan: (List<String>?) -> Unit, onUsePrompt: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    val list = remember(tick) { StyleMemory.prefs(ctx) }
    val history = remember(tick) { StyleMemory.history(ctx) }
    var newPref by remember { mutableStateOf("") }
    var useFace by remember { mutableStateOf(prefs.useFaceId) }
    val fmt = remember { SimpleDateFormat("d MMM yyyy", Locale.ENGLISH) }

    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
        TopBar("My Style memory", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("What the app remembers about you, so you never explain twice.", color = Dim, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🔒 Face ID · ${FaceId.count(ctx)}/6 angles", color = Tx, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onScan(null) }) { Text("Rescan all") }
                }
                val last = FaceId.lastUpdated(ctx)
                if (last > 0) Text("Last updated ${fmt.format(Date(last))} · tap an angle to update only that one", color = Dim, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    FaceId.angles.forEach { (a, _) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onScan(listOf(a)) }) {
                            val b = remember(tick, a) { FaceId.load(ctx, a)?.asImageBitmap() }
                            if (b != null) Image(b, a, Modifier.size(46.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                            else Box(Modifier.size(46.dp).clip(CircleShape).background(S2), contentAlignment = Alignment.Center) { Text("+", color = Dim) }
                            Text(a.replaceFirstChar { it.uppercase() }, color = Dim, fontSize = 10.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Use Face ID in AI edits", color = Tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(useFace, { useFace = it; prefs.useFaceId = it })
                }
                TextButton(onClick = { FaceId.delete(ctx); tick++ }) { Text("Delete my face data", color = Pink) }
            }
            Spacer(Modifier.height(12.dp))
            Card {
                Text("Learned preferences", color = Tx, fontWeight = FontWeight.Bold)
                Text("Used in every AI edit. The app also learns new ones from your commands.", color = Dim, fontSize = 11.sp)
                list.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text((if (p.pinned) "📌 " else "• ") + p.text, color = Tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { StyleMemory.setPrefs(ctx, list - p); tick++ }) { Text("✕", color = Dim) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newPref, { newPref = it }, Modifier.weight(1f), placeholder = { Text("Add: e.g. I like navy suits", fontSize = 12.sp) }, singleLine = true)
                    TextButton(onClick = {
                        if (newPref.isNotBlank()) { StyleMemory.setPrefs(ctx, list + Pref(newPref.trim(), pinned = true)); newPref = ""; tick++ }
                    }) { Text("Add") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent commands", color = Tx, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (history.isNotEmpty()) TextButton(onClick = { StyleMemory.clearHistory(ctx); tick++ }) { Text("Clear") }
                }
                if (history.isEmpty()) Text("No commands yet.", color = Dim, fontSize = 12.sp)
                history.take(25).forEach { h ->
                    Column(Modifier.fillMaxWidth().clickable { onUsePrompt(h.prompt) }.padding(vertical = 5.dp)) {
                        Text("\"${h.prompt}\"", color = Tx, fontSize = 13.sp)
                        Text(fmt.format(Date(h.date)) + " · tap to reuse", color = Dim, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
