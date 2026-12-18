package com.glowai.studio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF0E0E13)
val S1 = Color(0xFF191922)
val S2 = Color(0xFF23232F)
val Line = Color(0xFF2E2E3C)
val Tx = Color(0xFFF5F3FA)
val Dim = Color(0xFFA9A6B8)
val Pink = Color(0xFFFF5C8A)
val Violet = Color(0xFF8B6CFF)
val Green = Color(0xFF3DD68C)
val Amber = Color(0xFFFFB547)

@Composable
fun GlowTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Pink, onPrimary = Bg, secondary = Violet, background = Bg,
        surface = S1, onSurface = Tx, onBackground = Tx, surfaceVariant = S2, onSurfaceVariant = Dim, outline = Line),
    content = content
)

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Tx) }
        Text(title, color = Tx, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
fun Pill(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Text(
        text, color = if (selected) Bg else Tx, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(50))
            .background(if (selected) Pink else S2).border(1.dp, if (selected) Pink else Line, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Tx, fontSize = 12.sp, modifier = Modifier.width(86.dp))
        Slider(value = value, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Pink, inactiveTrackColor = Line))
        Text(((value * 100).toInt()).let { if (range.start < 0 && it > 0) "+$it" else "$it" }, color = Dim, fontSize = 11.sp,
            modifier = Modifier.width(34.dp))
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(S1).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(12.dp)) {
        content()
    }
}
