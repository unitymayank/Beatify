package com.music.bitchord.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures

/** Design tokens from the HTML spec (beatify design system). */
object BDT {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF0A0A0A)
    val Card = Color(0xFF141414)
    val High = Color(0xFF242424)
    val Text = Color(0xFFFFFFFF)
    val Muted = Color(0xFF8A8A8A)
    val Red = Color(0xFFFF2D2D)
    val Border = Color(0x1FFFFFFF)
    val R8 = 8.dp; val R12 = 12.dp; val R20 = 20.dp; val R28 = 28.dp
    val Unit = 4.dp
}

@Composable
fun RedDot(size: Dp = 6.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(BDT.Red))
}

/** Space Mono uppercase letter-spaced label. */
@Composable
fun MonoLabel(text: String, modifier: Modifier = Modifier, color: Color = BDT.Muted, size: Int = 10) {
    Text(
        text.uppercase(), modifier, color = color,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = size.sp, letterSpacing = 1.4.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** Red dot + mono eyebrow, used for screen headers and section labels. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RedDot()
        MonoLabel(text, color = BDT.Text.copy(alpha = 0.7f))
    }
}

/** Large rounded glass card: 28dp radius, thin border. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = BDT.R28,
    padding: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier.clip(shape).background(BDT.Card).border(BorderStroke(1.dp, BDT.Border), shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(padding),
        content = content,
    )
}

@Composable
fun RoundIconButton(
    icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    size: Dp = 44.dp, container: Color = BDT.High, tint: Color = BDT.Text,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(container).border(1.dp, BDT.Border, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.45f)) }
}

/** Row of 4dp-unit dots with one large red dot at [progress]. */
@Composable
fun DotProgress(progress: Float, modifier: Modifier = Modifier, dots: Int = 40, onSeek: ((Float) -> Unit)? = null) {
    val p = progress.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(20.dp)
            .let { m -> if (onSeek != null) m.pointerInput(Unit) { detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) } } else m }
            .drawBehind {
                val step = size.width / (dots - 1)
                val cy = size.height / 2
                for (i in 0 until dots) {
                    val x = i * step
                    val past = x / size.width <= p
                    drawCircle(if (past) BDT.Text.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.2f), 1.5.dp.toPx(), Offset(x, cy))
                }
                drawCircle(BDT.Red, 5.dp.toPx(), Offset(p * size.width, cy))
            },
    )
}

@Composable
fun BeatifySegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(modifier.clip(shape).background(BDT.Surface).border(1.dp, BDT.Border, shape).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(shape).background(if (on) BDT.High else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (on) RedDot(5.dp)
                    MonoLabel(o, color = if (on) BDT.Text else BDT.Muted)
                }
            }
        }
    }
}

/** Design toggle: white pill, black knob with red center dot when on; grey knob when off. */
@Composable
fun BeatifyToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.size(width = 48.dp, height = 28.dp).clip(shape)
            .background(if (checked) Color.White else BDT.High)
            .clickable { onChange(!checked) }.padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(if (checked) Color.Black else Color(0xFF666666)), contentAlignment = Alignment.Center) {
            if (checked) RedDot(6.dp)
        }
    }
}

/** Floating pill container for the mini player / nav (full round, glass). */
@Composable
fun GlassPill(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier.clip(shape).background(Color(0xE6141414)).border(1.dp, BDT.Border, shape).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

/** Bottom nav: 4 tabs, red dot marks the active tab, mono labels. */
@Composable
fun BeatifyNavPill(tabs: List<Pair<String, ImageVector>>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    GlassPill(modifier.fillMaxWidth()) {
        tabs.forEachIndexed { i, (label, icon) ->
            val on = i == selected
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable { onSelect(i) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(icon, label, tint = if (on) BDT.Text else BDT.Muted, modifier = Modifier.size(22.dp))
                MonoLabel(label, color = if (on) BDT.Text else BDT.Muted, size = 9)
                if (on) RedDot(4.dp) else Spacer(Modifier.size(4.dp))
            }
        }
    }
}
