package com.music.bitchord.ui

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.auth.CapturedSession
import com.music.bitchord.auth.WebSessionMode

/**
 * Sign in from a bare cookie — what TV pairing hands over, where there is no
 * page to capture a session from. Everything past the session itself is the
 * phone's [MainViewModel.onWebSession].
 */
fun MainViewModel.onSignedIn(cookie: String, onComplete: (Boolean) -> Unit = {}) {
    val session = CapturedSession(
        cookie = cookie.trim(),
        pageId = null,
        dataSyncId = null,
        authUser = null,
        visitorData = null,
        clientVersion = null,
        loggedIn = true,
    )
    onWebSession(session, WebSessionMode.SIGN_IN, onComplete)
}

/**
 * The sign-in WebView, set up for a television: the default embedded user agent
 * makes Google refuse the login as "not secure", and a remote needs the page to
 * be focusable.
 */
@SuppressLint("SetJavaScriptEnabled")
fun configureTvSignInWebView(webView: WebView, pointer: TvPointer? = null) {
    webView.apply {
        settings.databaseEnabled = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = false

        // Stripping "; wv" and "Version/x" presents a standard browser user
        // agent, which Google's OAuth page accepts.
        val cleanUa = settings.userAgentString
            ?.replace("; wv", "")
            ?.replace(Regex("Version/[0-9.]+"), "")
            ?.replace("  ", " ")
            ?.trim()
        settings.userAgentString = cleanUa
            ?: "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

        // D-pad navigation.
        isFocusable = true
        isFocusableInTouchMode = true

        // Mouse-style pointer: D-pad moves it, OK taps where it is. Back and
        // every non-D-pad key (typing) are left alone.
        if (pointer != null) {
            setOnKeyListener { v, keyCode, event -> pointer.onKey(v as WebView, keyCode, event) }
        }
    }
}

/**
 * A pointer for the TV sign-in page: the arrow keys move it (faster the longer
 * they are held), OK taps under it, and pushing against an edge scrolls the
 * page. Position is Compose state so the dialog can draw it.
 */
class TvPointer {
    var x by mutableFloatStateOf(-1f)
    var y by mutableFloatStateOf(-1f)

    fun onKey(view: WebView, keyCode: Int, event: KeyEvent): Boolean {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) return false
        val dx: Int
        val dy: Int
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { dx = -1; dy = 0 }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { dx = 1; dy = 0 }
            KeyEvent.KEYCODE_DPAD_UP -> { dx = 0; dy = -1 }
            KeyEvent.KEYCODE_DPAD_DOWN -> { dx = 0; dy = 1 }
            KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    if (x < 0f) { x = w / 2f; y = h / 2f }
                    tap(view, x, y)
                }
                return true
            }
            else -> return false
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (x < 0f) { x = w / 2f; y = h / 2f }
        val density = view.resources.displayMetrics.density
        val step = (6f + minOf(event.repeatCount, 25) * 1.2f) * density
        val nx = x + dx * step
        val ny = y + dy * step
        // Pushing past an edge scrolls the page instead.
        if (ny > h - 1f && dy > 0) view.scrollBy(0, step.toInt() * 2)
        if (ny < 0f && dy < 0) view.scrollBy(0, -step.toInt() * 2)
        if (nx > w - 1f && dx > 0) view.scrollBy(step.toInt() * 2, 0)
        if (nx < 0f && dx < 0) view.scrollBy(-step.toInt() * 2, 0)
        x = nx.coerceIn(0f, w - 1f)
        y = ny.coerceIn(0f, h - 1f)
        return true
    }

    private fun tap(view: WebView, px: Float, py: Float) {
        view.requestFocus()
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0)
        view.dispatchTouchEvent(down)
        down.recycle()
        view.postDelayed({
            val t2 = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(t, t2, MotionEvent.ACTION_UP, px, py, 0)
            view.dispatchTouchEvent(up)
            up.recycle()
        }, 60)
    }
}
