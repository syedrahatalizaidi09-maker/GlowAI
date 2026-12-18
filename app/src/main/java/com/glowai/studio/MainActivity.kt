package com.glowai.studio

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.glowai.studio.data.Prefs
import com.glowai.studio.ui.CameraScreen
import com.glowai.studio.ui.EditorScreen
import com.glowai.studio.ui.FaceScanScreen
import com.glowai.studio.ui.GlowTheme
import com.glowai.studio.ui.HomeActions
import com.glowai.studio.ui.HomeScreen
import com.glowai.studio.ui.Images
import com.glowai.studio.ui.MemoryScreen
import com.glowai.studio.ui.Session
import com.glowai.studio.ui.SettingsScreen

private enum class Screen { HOME, SETTINGS, CAMERA, EDITOR, SCAN, MEMORY }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared: Uri? = if (intent?.action == Intent.ACTION_SEND) {
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } else null
        setContent { GlowTheme { App(shared) } }
    }
}

@Composable
private fun App(shared: Uri?) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var screen by remember {
        mutableStateOf(
            when {
                shared != null && Images.load(ctx, shared)?.also { Session.start(it) } != null -> Screen.EDITOR
                prefs.apiKey.isBlank() && !ctx.getSharedPreferences("glowai", Context.MODE_PRIVATE).getBoolean("seen", false) -> Screen.SETTINGS
                else -> Screen.HOME
            }
        )
    }
    var refresh by remember { mutableIntStateOf(0) }
    var editorTool by remember { mutableStateOf<String?>(null) }
    var scanOnly by remember { mutableStateOf<List<String>?>(null) }
    var afterPermission by remember { mutableStateOf<Screen?>(null) }

    fun home() { refresh++; screen = Screen.HOME }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val b = Images.load(ctx, uri)
            if (b != null) { Session.start(b); screen = Screen.EDITOR }
            else Toast.makeText(ctx, "Couldn't open this photo", Toast.LENGTH_SHORT).show()
        }
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) afterPermission?.let { screen = it } else Toast.makeText(ctx, "Camera permission is needed", Toast.LENGTH_LONG).show()
        afterPermission = null
    }
    fun withCamera(target: Screen) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) screen = target
        else { afterPermission = target; camPerm.launch(Manifest.permission.CAMERA) }
    }

    BackHandler(enabled = screen != Screen.HOME) { home() }

    when (screen) {
        Screen.HOME -> HomeScreen(refresh, HomeActions(
            camera = { withCamera(Screen.CAMERA) },
            gallery = { editorTool = null; pick.launch("image/*") },
            galleryTool = { t -> editorTool = t; pick.launch("image/*") },
            faceScan = { scanOnly = null; withCamera(Screen.SCAN) },
            memory = { screen = Screen.MEMORY },
            settings = { screen = Screen.SETTINGS },
        ))
        Screen.SETTINGS -> SettingsScreen(firstRun = prefs.apiKey.isBlank()) {
            ctx.getSharedPreferences("glowai", Context.MODE_PRIVATE).edit().putBoolean("seen", true).apply()
            home()
        }
        Screen.CAMERA -> CameraScreen(onBack = { home() }, onShot = { b -> Session.start(b); editorTool = null; screen = Screen.EDITOR })
        Screen.EDITOR -> EditorScreen(editorTool, onBack = { home() }, onSaved = { refresh++ })
        Screen.SCAN -> FaceScanScreen(scanOnly) { scanOnly = null; refresh++; screen = Screen.HOME }
        Screen.MEMORY -> MemoryScreen(
            onBack = { home() },
            onScan = { only -> scanOnly = only; withCamera(Screen.SCAN) },
            onUsePrompt = { p ->
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("prompt", p))
                Toast.makeText(ctx, "Command copied — paste it in the AI Edit box", Toast.LENGTH_SHORT).show()
            },
        )
    }
}
