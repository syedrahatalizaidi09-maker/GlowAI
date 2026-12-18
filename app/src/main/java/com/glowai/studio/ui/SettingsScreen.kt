package com.glowai.studio.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowai.studio.data.Prefs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(firstRun: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var key by remember { mutableStateOf(prefs.apiKey) }
    var show by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(prefs.imageModel) }
    var text by remember { mutableStateOf(prefs.textModel) }
    fun save() { prefs.apiKey = key; prefs.imageModel = model.ifBlank { Prefs.IMAGE_MODELS.first() }; prefs.textModel = text.ifBlank { Prefs.TEXT_MODELS.first() }; onDone() }

    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding().imePadding()) {
        TopBar(if (firstRun) "Welcome to GlowAI" else "Settings", { if (key.isNotBlank() || !firstRun) save() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (firstRun) Text("Camera, face/body retouch and background blur work offline. AI edits (hair, outfit, poses, scenes, erase) use Google Gemini — add your API key.",
                color = Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 12.dp))
            Card {
                Text("Gemini API key", color = Tx, fontWeight = FontWeight.Bold)
                OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } })
                Text("Stays only on this phone. You can use the same key as Friday.", color = Dim, fontSize = 11.sp)
                TextButton(onClick = { try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) } catch (_: Exception) {} }) {
                    Text("Get a key at aistudio.google.com/apikey")
                }
            }
            Spacer(Modifier.height(12.dp))
            Card {
                Text("AI image model", color = Tx, fontWeight = FontWeight.Bold)
                Text("If edits fail with \"model not available\", choose another. Pro = best quality, slower; Lite = fastest.", color = Dim, fontSize = 11.sp)
                FlowRow(Modifier.padding(top = 6.dp)) { Prefs.IMAGE_MODELS.forEach { m -> Pill(m, model == m) { model = m } } }
                OutlinedTextField(model, { model = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Model") })
                Spacer(Modifier.height(8.dp))
                Text("Text model (learning your preferences)", color = Dim, fontSize = 12.sp)
                FlowRow { Prefs.TEXT_MODELS.forEach { m -> Pill(m, text == m) { text = m } } }
            }
            Button(onClick = { save() }, enabled = key.isNotBlank() || !firstRun, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text(if (firstRun) "Start" else "Save", color = Bg, fontWeight = FontWeight.Bold) }
            if (firstRun) TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Skip for now (offline tools only)") }
        }
    }
}
