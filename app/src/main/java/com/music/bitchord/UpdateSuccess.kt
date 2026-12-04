package com.music.bitchord

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.pm.PackageInfoCompat

val BeatifyReleaseNotes = listOf(
    "New Now Playing look: dark scrim over the art glow and rounder 28dp art.",
    "Settings groups are now glass cards with thin borders.",
    "Update screen and What is new page added.",
    "Player options restyled in the glass design.",
    "Fixes and polish across Home, Search and Library.",
)

@Composable
fun WhatsNewDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val name = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(48.dp))
                Text("Update successful", style = MaterialTheme.typography.headlineMedium, color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Beatify " + name, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFF2D2D))
                Spacer(Modifier.height(24.dp))
                Column(
                    modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(24.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("What is new", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    BeatifyReleaseNotes.forEach { Text("- " + it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f)) }
                }
                Spacer(Modifier.height(32.dp))
                Text("MADE WITH LOVE by MAYANK ANURAGI", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("If you are loving our work, consider starring us on GitHub", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/unitymayank/Beatify")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                    Text("Star on GitHub", color = Color.White)
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text("Continue") }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
fun UpdateSuccessGate() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("beatify_whatsnew", 0) }
    val code = remember { runCatching { PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0)) }.getOrDefault(0L) }
    var show by remember { mutableStateOf(prefs.contains("seen") && prefs.getLong("seen", 0L) < code) }
    LaunchedEffect(Unit) { if (!prefs.contains("seen")) prefs.edit().putLong("seen", code).apply() }
LaunchedEffect(Unit) { com.music.bitchord.ui.player.BeatifyFlags.fullArt = prefs.getBoolean("fullart", true) }
    if (show) WhatsNewDialog { prefs.edit().putLong("seen", code).apply(); show = false }
}
