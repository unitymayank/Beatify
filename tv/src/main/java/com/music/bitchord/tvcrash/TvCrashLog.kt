package com.music.bitchord.tvcrash

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last uncaught crash where somebody can read it off the TV.
 *
 * The TV app drops to the launcher with no log when it dies, which leaves
 * nothing to work from. This writes the throwable to app storage before the
 * process goes, and the next launch shows it full screen in large text -
 * photographable - until it is dismissed. Only the last crash is kept, so it
 * cannot grow.
 */
object TvCrashLog {

    private const val FILE_NAME = "last-crash.txt"

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    /** Chains onto whatever handler is already installed rather than replacing it. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { file(app).writeText(describe(thread, throwable)) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun describe(thread: Thread, throwable: Throwable): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("$stamp  thread ${thread.name}")
            appendLine(throwable::class.java.name)
            appendLine(throwable.message ?: "(no message)")
            throwable.stackTrace.take(8).forEach { appendLine("  at $it") }
            appendLine()
            appendLine("-- full stack --")
            appendLine(throwable.stackTraceToString())
            var cause = throwable.cause
            while (cause != null) {
                appendLine("caused by ${cause::class.java.name}: ${cause.message}")
                appendLine(cause.stackTraceToString())
                cause = cause.cause
            }
        }
    }

    fun read(context: Context): String? = runCatching {
        file(context).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}

/** The crash, full screen, in text big enough to photograph off a TV. */
@Composable
fun TvCrashScreen(text: String, onDismiss: () -> Unit) {
    val dismissFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { dismissFocus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xF2101012))
            .padding(horizontal = 48.dp, vertical = 32.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(
                text = "Beatify TV stopped",
                color = Color(0xFFFF6B6B),
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "The details below are the whole point. Photograph this screen and send it on.",
                color = Color(0xFFBBBBBB),
                fontSize = 18.sp,
            )
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = text,
                    color = Color.White,
                    fontSize = 20.sp,
                    lineHeight = 28.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.focusRequester(dismissFocus),
            ) {
                Text("Dismiss", fontSize = 20.sp)
            }
        }
    }
}
