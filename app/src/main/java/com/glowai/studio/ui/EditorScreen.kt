package com.glowai.studio.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowai.studio.ai.AiEditor
import com.glowai.studio.data.FaceId
import com.glowai.studio.data.Prefs
import com.glowai.studio.vision.Detect
import com.glowai.studio.vision.Retouch
import com.glowai.studio.vision.Warp
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.pose.Pose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Tool(val label: String, val icon: String) {
    AI("AI Edit", "✨"), FACE("Face", "🙂"), HAIR("Hair", "💇"), BODY("Body", "💪"), POSE("Pose", "🕺"),
    BG("Scene", "🏞"), ERASE("Erase / Add", "🖌"), ENHANCE("Enhance", "🔆")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun EditorScreen(initialTool: String?, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf(Session.photo ?: Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)) }
    val history = remember { mutableStateListOf<Bitmap>() }
    var showOriginal by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var match by remember { mutableStateOf<Int?>(null) }
    var tool by remember { mutableStateOf(Tool.entries.firstOrNull { it.label == initialTool } ?: Tool.AI) }
    var prompt by remember { mutableStateOf("") }

    // slider sessions start from a fixed base picture
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var baseFace by remember { mutableStateOf<Face?>(null) }
    var basePose by remember { mutableStateOf<Pose?>(null) }
    var poseText by remember { mutableStateOf("") }

    // face / enhance / body slider values
    var smooth by remember { mutableFloatStateOf(0f) }
    var slim by remember { mutableFloatStateOf(0f) }
    var eyes by remember { mutableFloatStateOf(0f) }
    var teeth by remember { mutableFloatStateOf(0f) }
    var bright by remember { mutableFloatStateOf(0f) }
    var warmth by remember { mutableFloatStateOf(0f) }
    var sat by remember { mutableFloatStateOf(0f) }
    var sharp by remember { mutableFloatStateOf(0f) }
    var body by remember { mutableStateOf(Warp.BodyTune()) }

    // erase brush strokes in image coordinates
    val strokes = remember { mutableStateListOf<MutableList<Offset>>() }
    var brush by remember { mutableFloatStateOf(0.045f) }

    fun commit(b: Bitmap) {
        history.add(current); if (history.size > 15) history.removeAt(0)
        current = b; Session.photo = b
    }

    fun resetSliders() {
        smooth = 0f; slim = 0f; eyes = 0f; teeth = 0f; bright = 0f; warmth = 0f; sat = 0f; sharp = 0f; body = Warp.BodyTune()
        base = null; baseFace = null; basePose = null
    }

    /** Re-render slider tools from the base picture. */
    fun preview() {
        val b0 = base ?: current.also { base = it }
        scope.launch {
            busy = "…"
            val out = withContext(Dispatchers.Default) {
                var x = b0
                when (tool) {
                    Tool.FACE -> {
                        val f = baseFace ?: Detect.face(b0).also { baseFace = it }
                        if (f != null) {
                            x = Retouch.smoothSkin(x, f, smooth)
                            x = Retouch.whitenTeeth(x, f, teeth)
                            x = Warp.apply(x, Warp.faceOps(f, slim, eyes))
                        }
                        if (f == null) message = "No face found in this photo"
                    }
                    Tool.BODY -> {
                        val p = basePose ?: Detect.pose(b0).also { basePose = it }
                        if (p != null) x = Warp.apply(x, Warp.bodyOps(p, body)) else message = "No body found — use a photo with your upper body visible"
                    }
                    Tool.ENHANCE -> x = Retouch.adjust(x, bright, warmth, sat, sharp)
                    else -> {}
                }
                x
            }
            current = out; Session.photo = out
            busy = ""
        }
    }

    /** Keeps slider results and starts a fresh slider session. */
    fun acceptSliders() {
        val b0 = base ?: return
        history.add(b0); if (history.size > 15) history.removeAt(0)
        resetSliders()
    }

    fun runAi(instruction: String, marked: Bitmap? = null) {
        if (prefs.apiKey.isBlank()) { message = "Add your Gemini API key in Settings first."; return }
        if (base != null) acceptSliders()
        val before = current
        busy = "AI is editing… (10–40 s)"
        message = ""; match = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { AiEditor.run(ctx.applicationContext, before, instruction, marked) }
                val out = Images.scale(r.bitmap.copy(Bitmap.Config.ARGB_8888, false))
                commit(out)
                strokes.clear()
                val m = withContext(Dispatchers.Default) { Retouch.faceMatch(Detect.face(before), Detect.face(out)) }
                match = m
                message = when {
                    m == null -> r.note.take(200)
                    m < 80 -> "⚠️ The face may have changed ($m% match). Tap Undo and try again, or add 'keep my face exactly the same'."
                    else -> r.note.take(200)
                }
                launch(Dispatchers.IO) { AiEditor.learn(ctx.applicationContext, instruction) }
            } catch (e: Exception) {
                message = "⚠️ " + (e.message ?: "AI edit failed")
            } finally {
                busy = ""
            }
        }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { prompt = it }
        }
    }
    fun listen() {
        try {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Bolein: kya edit karna hai?")
            })
        } catch (e: Exception) { Toast.makeText(ctx, "Voice typing not available", Toast.LENGTH_SHORT).show() }
    }

    LaunchedEffect(tool) {
        if (base != null) acceptSliders()
        if (tool == Tool.POSE || tool == Tool.BODY) {
            poseText = "Reading your body…"
            val p = withContext(Dispatchers.Default) { Detect.pose(current) }
            if (tool == Tool.BODY) basePose = p
            poseText = Detect.describe(p)
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding().imePadding()) {
        // ---------------- top bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("✕", color = Tx, fontSize = 18.sp) }
            TextButton(onClick = {
                if (base != null) { current = base!!; Session.photo = current; resetSliders() }
                else if (history.isNotEmpty()) { current = history.removeAt(history.size - 1); Session.photo = current; match = null }
            }, enabled = history.isNotEmpty() || base != null) { Text("↶ Undo") }
            Box(Modifier.weight(1f))
            Text("Hold to compare", color = Dim, fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(S2).pointerInput(Unit) {
                    detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                }.padding(horizontal = 10.dp, vertical = 8.dp))
            Box(Modifier.width(8.dp))
            Button(onClick = {
                if (base != null) acceptSliders()
                if (Images.saveToGallery(ctx, current)) {
                    Images.addRecent(ctx, current)
                    Toast.makeText(ctx, "Saved to Gallery › Pictures/GlowAI", Toast.LENGTH_SHORT).show()
                    onSaved()
                } else Toast.makeText(ctx, "Couldn't save", Toast.LENGTH_SHORT).show()
            }, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("Save", color = Bg, fontWeight = FontWeight.Bold) }
        }

        // ---------------- picture
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp).clip(RoundedCornerShape(18.dp)).background(S1)) {
            val shown = if (showOriginal) Session.original ?: current else current
            val img = remember(shown) { shown.asImageBitmap() }
            Image(img, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            val density = LocalDensity.current
            val bw = with(density) { maxWidth.toPx() }; val bh = with(density) { maxHeight.toPx() }
            val sc = minOf(bw / current.width, bh / current.height)
            val ox = (bw - current.width * sc) / 2; val oy = (bh - current.height * sc) / 2
            if (tool == Tool.ERASE && !showOriginal) {
                Canvas(Modifier.fillMaxSize().pointerInput(current) {
                    detectDragGestures(
                        onDragStart = { o -> strokes.add(mutableListOf(Offset((o.x - ox) / sc, (o.y - oy) / sc))) },
                        onDrag = { ch, _ ->
                            val last = strokes.lastOrNull() ?: return@detectDragGestures
                            val o = ch.position
                            last.add(Offset((o.x - ox) / sc, (o.y - oy) / sc))
                            strokes[strokes.size - 1] = last.toMutableList()
                        })
                }) {
                    val wpx = brush * current.width * sc
                    strokes.forEach { s ->
                        for (k in 1 until s.size) drawLine(Color(0x99FF0000), Offset(ox + s[k - 1].x * sc, oy + s[k - 1].y * sc),
                            Offset(ox + s[k].x * sc, oy + s[k].y * sc), wpx, StrokeCap.Round)
                        if (s.size == 1) drawCircle(Color(0x99FF0000), wpx / 2, Offset(ox + s[0].x * sc, oy + s[0].y * sc))
                    }
                }
            }
            if (showOriginal) Text("Before", color = Tx, fontSize = 12.sp, modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                .clip(RoundedCornerShape(50)).background(Bg.copy(alpha = 0.75f)).padding(horizontal = 10.dp, vertical = 5.dp))
            match?.let { m ->
                Text((if (m >= 80) "🔒 Face kept · $m% match" else "⚠️ Face match $m%"), color = if (m >= 80) Green else Amber, fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                        .clip(RoundedCornerShape(50)).background(Bg.copy(alpha = 0.85f)).padding(horizontal = 10.dp, vertical = 5.dp))
            }
            if (busy.isNotBlank()) {
                Box(Modifier.fillMaxSize().background(Bg.copy(alpha = if (busy == "…") 0.15f else 0.6f)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Pink)
                        if (busy != "…") Text(busy, color = Tx, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = if (message.startsWith("⚠️")) Amber else Dim, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))

        // ---------------- tool panel
        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp)) {
            when (tool) {
                Tool.AI -> {
                    PromptBox(prompt, { prompt = it }, "Bolo ya likho: e.g. office look, navy suit, chehra same rakho", ::listen) {
                        if (prompt.isNotBlank()) runAi(prompt)
                    }
                    FlowRow(Modifier.padding(top = 8.dp)) {
                        listOf("Office formal look, navy suit", "Wedding / shaadi look", "Clear natural skin", "Studio portrait lighting",
                            "Make it look like a DSLR photo", "Smart casual outfit", "Remove people in the background", "Fix blur and noise")
                            .forEach { Pill(it) { prompt = it } }
                    }
                    if (!FaceId.isReady(ctx)) Text("Tip: scan your face first (Home › Face ID) so AI keeps your face exactly the same.",
                        color = Amber, fontSize = 11.sp)
                }
                Tool.FACE -> {
                    Text("Natural retouch — your face shape stays yours", color = Dim, fontSize = 11.sp)
                    LabeledSlider("Smooth skin", smooth, onChange = { smooth = it }, onDone = ::preview)
                    LabeledSlider("Slim face", slim, onChange = { slim = it }, onDone = ::preview)
                    LabeledSlider("Bigger eyes", eyes, onChange = { eyes = it }, onDone = ::preview)
                    LabeledSlider("Whiten teeth", teeth, onChange = { teeth = it }, onDone = ::preview)
                    FlowRow { listOf("Remove pimples & dark circles", "Neat beard trim", "Light natural makeup", "Remove glasses glare")
                        .forEach { Pill("✨ $it") { runAi(it + ". Keep the face shape and identity exactly the same.") } } }
                }
                Tool.HAIR -> {
                    Text("AI hairstyles — face stays the same", color = Dim, fontSize = 11.sp)
                    FlowRow(Modifier.padding(top = 6.dp)) {
                        listOf("Short low fade", "Side part, neat", "Textured crop", "Slick back", "Messy quiff", "Buzz cut",
                            "Long wavy hair", "Curly hair", "Straight sleek hair", "Hair bun", "Fuller hair (cover thinning)", "Black hair colour", "Brown highlights")
                            .forEach { Pill(it) { runAi("Change only the hairstyle to: $it. Realistic hair that suits the head shape. Keep face, skin, outfit and background exactly the same.") } }
                    }
                    PromptBox(prompt, { prompt = it }, "Or describe a hairstyle…", ::listen) {
                        if (prompt.isNotBlank()) runAi("Hairstyle change: $prompt. Keep the face and everything else the same.")
                    }
                }
                Tool.BODY -> {
                    Text(poseText, color = Violet, fontSize = 11.sp)
                    LabeledSlider("Shoulders", body.shoulders, -1f..1f, { body = body.copy(shoulders = it) }, ::preview)
                    LabeledSlider("Chest", body.chest, -1f..1f, { body = body.copy(chest = it) }, ::preview)
                    LabeledSlider("Biceps / arms", body.biceps, -1f..1f, { body = body.copy(biceps = it) }, ::preview)
                    LabeledSlider("Belly slim", body.belly, onChange = { body = body.copy(belly = it) }, onDone = ::preview)
                    LabeledSlider("Waist slim", body.waist, onChange = { body = body.copy(waist = it) }, onDone = ::preview)
                    LabeledSlider("Longer legs", body.legs, onChange = { body = body.copy(legs = it) }, onDone = ::preview)
                    LabeledSlider("Slim overall", body.slimAll, onChange = { body = body.copy(slimAll = it) }, onDone = ::preview)
                    Text("AI body (more realistic, uses internet):", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                    FlowRow {
                        listOf("Flatter belly", "Athletic fit, natural", "Slightly bigger biceps", "Broader shoulders & chest", "Slimmer waist", "Better posture")
                            .forEach { Pill("✨ $it") { runAi("Body edit: $it. Subtle and realistic, keep natural proportions; clothes must fit naturally; don't distort the background. Keep the face exactly the same.") } }
                    }
                }
                Tool.POSE -> {
                    Text(poseText, color = Violet, fontSize = 11.sp)
                    Text("Pick a pose — AI re-poses you realistically (same face, clothes and place):", color = Dim, fontSize = 11.sp)
                    FlowRow(Modifier.padding(top = 6.dp)) {
                        listOf("Hands in pockets", "Arms crossed, confident", "Hand on chin, thinking", "Side profile, looking away",
                            "Walking towards camera", "Leaning on a wall", "Seated on a chair, relaxed", "Adjusting watch / cuff",
                            "Hands together, formal", "Looking over shoulder")
                            .forEach { Pill(it) { runAi("Change the person's pose to: $it. Natural, realistic body and hands. Keep the same face (identity), hairstyle, clothes, body shape and background.") } }
                    }
                }
                Tool.BG -> {
                    Text("Background & ambiance — say what to change, add or remove", color = Dim, fontSize = 11.sp)
                    Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState())) {
                        Pill("Blur background") {
                            scope.launch {
                                busy = "Cutting you out…"
                                val out = withContext(Dispatchers.Default) {
                                    Detect.personMask(current)?.let { m -> Retouch.replaceBackground(current, Retouch.maskBitmap(m, current.width, current.height), Retouch.blur(current, 24)) }
                                }
                                busy = ""
                                if (out != null) commit(out) else message = "Couldn't find the person"
                            }
                        }
                        listOf("White" to android.graphics.Color.WHITE, "Studio grey" to 0xFF8A8F98.toInt(), "Navy" to 0xFF1F2B45.toInt()).forEach { (n, c) ->
                            Pill(n) {
                                scope.launch {
                                    busy = "Cutting you out…"
                                    val out = withContext(Dispatchers.Default) {
                                        Detect.personMask(current)?.let { m -> Retouch.replaceBackground(current, Retouch.maskBitmap(m, current.width, current.height), Retouch.solid(current.width, current.height, c)) }
                                    }
                                    busy = ""
                                    if (out != null) commit(out) else message = "Couldn't find the person"
                                }
                            }
                        }
                    }
                    FlowRow {
                        listOf("Professional studio", "Modern office", "Luxury hotel lobby", "Mountains (Hunza)", "Beach at sunset", "City at night",
                            "Wedding stage lights", "Rainy street", "Cafe", "Garden with flowers")
                            .forEach { Pill("🏞 $it") { runAi("Replace the background with: $it. Match the lighting, colours and shadows on the person so it looks like a real photo taken there. Keep the person (face, body, clothes) exactly the same.") } }
                        listOf("Golden hour light", "Soft studio light", "Moody cinematic", "Bright sunny day", "Warm evening lights")
                            .forEach { Pill("💡 $it") { runAi("Change the ambiance / lighting to: $it, realistically. Keep the person and scene the same.") } }
                    }
                    PromptBox(prompt, { prompt = it }, "e.g. peeche wali car hatao, table par coffee cup rakho", ::listen) {
                        if (prompt.isNotBlank()) runAi(prompt + ". Keep the person exactly the same.")
                    }
                }
                Tool.ERASE -> {
                    Text("Paint over the area with your finger, then say what to do there", color = Dim, fontSize = 11.sp)
                    LabeledSlider("Brush size", brush, 0.015f..0.12f, { brush = it }, {})
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1) }) { Text("Undo stroke") }
                        TextButton(onClick = { strokes.clear() }) { Text("Clear") }
                    }
                    FlowRow {
                        listOf("Remove it", "Remove and fill with background", "Replace with plain wall", "Add sunglasses here", "Add a watch here", "Add a flower bouquet here")
                            .forEach { Pill(it) { prompt = it } }
                    }
                    PromptBox(prompt, { prompt = it }, "What should happen in the red area?", ::listen) {
                        if (strokes.isEmpty()) { message = "Paint over the area first"; return@PromptBox }
                        val marked = current.copy(Bitmap.Config.ARGB_8888, true)
                        val c = AndroidCanvas(marked)
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = 0xFFFF0000.toInt(); strokeWidth = brush * current.width
                            strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE
                        }
                        strokes.forEach { s ->
                            if (s.size == 1) c.drawCircle(s[0].x, s[0].y, p.strokeWidth / 2, Paint(p).apply { style = Paint.Style.FILL })
                            for (k in 1 until s.size) c.drawLine(s[k - 1].x, s[k - 1].y, s[k].x, s[k].y, p)
                        }
                        runAi(prompt.ifBlank { "Remove it and fill naturally" }, marked)
                    }
                }
                Tool.ENHANCE -> {
                    LabeledSlider("Brightness", bright, -1f..1f, { bright = it }, ::preview)
                    LabeledSlider("Warmth", warmth, -1f..1f, { warmth = it }, ::preview)
                    LabeledSlider("Colour", sat, -1f..1f, { sat = it }, ::preview)
                    LabeledSlider("Sharpen", sharp, onChange = { sharp = it }, onDone = ::preview)
                    FlowRow {
                        Pill("✨ AI HD enhance") { runAi("Enhance this photo to high quality: sharper details, remove noise and blur, better dynamic range and natural colours, like a professional DSLR photo. Do not change the person or the content.") }
                        Pill("✨ Fix lighting") { runAi("Fix the lighting and exposure naturally (balanced face light, no harsh shadows). Don't change anything else.") }
                    }
                }
            }
        }

        // ---------------- tool tabs
        Row(Modifier.fillMaxWidth().background(Color(0xFF121219)).horizontalScroll(rememberScrollState()).padding(vertical = 8.dp, horizontal = 4.dp)) {
            Tool.entries.forEach { t ->
                Column(Modifier.width(72.dp).clip(RoundedCornerShape(12.dp)).clickable { tool = t }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t.icon, fontSize = 20.sp)
                    Text(t.label, color = if (t == tool) Pink else Dim, fontSize = 11.sp, fontWeight = if (t == tool) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun PromptBox(value: String, onChange: (String) -> Unit, hint: String, onMic: () -> Unit, onSend: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value, onChange, Modifier.weight(1f), placeholder = { Text(hint, fontSize = 12.sp) },
            shape = RoundedCornerShape(16.dp), maxLines = 3)
        Box(Modifier.padding(start = 6.dp).size(46.dp).clip(RoundedCornerShape(12.dp)).background(S2).clickable(onClick = onMic),
            contentAlignment = Alignment.Center) { Text("🎤", fontSize = 18.sp) }
        Box(Modifier.padding(start = 6.dp).size(46.dp).clip(RoundedCornerShape(12.dp)).background(Pink).clickable(onClick = onSend),
            contentAlignment = Alignment.Center) { Text("➤", color = Bg, fontSize = 18.sp) }
    }
}
