package com.ohansoftwares.ohanpass.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import android.view.HapticFeedbackConstants
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.monogram
import kotlin.math.roundToInt
import kotlin.math.sin

// OhanPass's own parts, on top of the Ohan kit in Kit.kt.

/** The icon for each kind of item. */
val Kind.icon get() = when (this) { Kind.LOGIN -> Icons.KEY; Kind.CARD -> Icons.CARD; Kind.NOTE -> Icons.NOTE; Kind.WIFI -> Icons.WIFI; Kind.CODE -> Icons.DIAL; Kind.ADDRESS -> Icons.PIN }

/** A site's tile: its monogram in dot-matrix type, the same calm grey for everyone. */
@Composable
fun Tile(title: String, kind: Kind, modifier: Modifier = Modifier, size: Dp = 44.dp, picture: androidx.compose.ui.graphics.ImageBitmap? = null) {
    if (picture != null) {
        // A site's icon sits on white, as most are drawn for a light page; an app's fills its tile.
        Box(modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(picture, null, Modifier.size(size * 0.78f).clip(RoundedCornerShape(size * 0.18f)), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
        }
        return
    }
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(Raised), contentAlignment = Alignment.Center) {
        val m = monogram(title)
        if (m == "?") Icon(kind.icon, size = size * 0.5f, color = Grey)
        else DotText(m, size = (size.value * if (m.length == 1) 0.5f else 0.38f).sp, color = White)
    }
}

/**
 * Strength as a row of dots: more lit dots, more guesses needed. [bits] fills it, 100 bits fills it all.
 */
@Composable
fun StrengthDots(bits: Double, modifier: Modifier = Modifier, count: Int = 24) {
    val lit by animateFloatAsState((bits / 100.0).coerceIn(0.0, 1.0).toFloat() * count, spring(dampingRatio = 0.8f, stiffness = 300f), label = "strength")
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val gap = size.width / count
        val r = minOf(gap * 0.32f, size.height / 2)
        for (i in 0 until count) {
            val on = (lit - i).coerceIn(0f, 1f)
            drawCircle(if (on > 0f) White.copy(alpha = 0.25f + 0.75f * on) else Raised, r, Offset(gap * (i + 0.5f), size.height / 2))
        }
    }
}

/**
 * OhanPass's mark: a key whose bow is the 2FA dial, drawn in dots as on the app icon. The red end
 * of the dial ticks round once a second like a code's countdown; while [working] it spins. [opening]
 * (0 to 1) spreads the dots out and away as the vault opens.
 */
@Composable
fun KeyDial(modifier: Modifier = Modifier, size: Dp = 132.dp, working: Boolean = false, opening: Float = 0f) {
    val turn = rememberInfiniteTransition(label = "dial")
    // One turn is 12 ticks: 12 seconds resting, about a second while working.
    val t by turn.animateFloat(0f, 12f, infiniteRepeatable(tween(if (working) 1100 else 12_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val ring = remember {
        // The icon's grid: the dial's 12 dots round (39, 54), the shaft along y = 54, two teeth; centred on (54, 54).
        List(12) { i -> val a = -Math.PI / 2 + 2 * Math.PI * i / 12; Offset((39 + 12 * kotlin.math.cos(a) - 54).toFloat(), (12 * kotlin.math.sin(a)).toFloat()) }
    }
    val key = remember { listOf(57f, 63f, 69f, 75f, 81f).map { Offset(it - 54, 0f) } + listOf(Offset(21f, 6f), Offset(27f, 6f), Offset(27f, 12f)) }
    Canvas(modifier.size(size).semantics { contentDescription = "OhanPass" }) {
        val unit = this.size.minDimension / 62f
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = unit * 2.3f * (1 - opening * 0.4f)
        val head = t.toInt() % 12
        fun dot(d: Offset, color: androidx.compose.ui.graphics.Color, a: Float) =
            drawCircle(color.copy(alpha = a * (1 - opening)), r, c + d * unit + d * unit * (opening * 2.2f))
        ring.forEachIndexed { i, d ->
            // The three dots behind the moving end are red: the last seconds.
            val behind = (head - i + 12) % 12
            if (behind < 3) dot(d, Red, 1f - behind * 0.18f) else dot(d, White, 0.9f)
        }
        key.forEachIndexed { i, d ->
            val a = if (working) 0.45f + 0.55f * ((sin(((i / 8f - t / 3f) * 6.283f).toDouble()) + 1) / 2).toFloat() else 0.9f
            dot(d, White, a)
        }
    }
}

/** A slider drawn as dots, with the number in dot-matrix type. */
@Composable
fun DotSlider(value: Int, range: IntRange, modifier: Modifier = Modifier, label: String, onChange: (Int) -> Unit) {
    val view = LocalView.current
    var width by remember { mutableStateOf(1f) }
    fun at(x: Float): Int = (range.first + (x / width).coerceIn(0f, 1f) * (range.last - range.first)).roundToInt()
    fun set(v: Int) { if (v != value) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); onChange(v) } }
    val f by animateFloatAsState((value - range.first).toFloat() / (range.last - range.first), spring(dampingRatio = 0.9f, stiffness = 1400f), label = "slide")
    Canvas(
        modifier.fillMaxWidth().height(36.dp)
            .semantics { contentDescription = "$label, $value" }
            .pointerInput(range) { detectTapGestures { set(at(it.x)) } }
            .pointerInput(range) { detectHorizontalDragGestures { change, _ -> change.consume(); set(at(change.position.x)) } },
    ) {
        width = size.width
        val n = 32
        val gap = size.width / n
        val y = size.height / 2
        for (i in 0 until n) {
            val x = gap * (i + 0.5f)
            drawCircle(if (x <= f * size.width) White else Raised, gap * 0.18f, Offset(x, y))
        }
        drawCircle(White, 11.dp.toPx(), Offset((f * size.width).coerceIn(11.dp.toPx(), size.width - 11.dp.toPx()), y))
    }
}

/** The tabs at the bottom, as a floating pill. */
@Composable
fun <T> TabBar(tabs: List<Pair<T, String>>, icons: List<String>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    Row(modifier.clip(CircleShape).background(Card).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEachIndexed { i, (t, name) ->
            val on = t == chosen
            Row(
                Modifier.press(name) { onChoose(t) }.background(if (on) White else Card, CircleShape).animateContentSize(spring(dampingRatio = 0.8f, stiffness = 600f))
                    .padding(horizontal = if (on) 20.dp else 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icons[i], size = 19.dp, color = if (on) Black else Grey)
                // Only the chosen tab spells its name, so three tabs fit on a narrow phone.
                if (on) { Spacer(Modifier.width(8.dp)); Say(name, size = 14.sp, color = Black, weight = 500, lines = 1) }
            }
        }
    }
}

/** A row of chips that scrolls sideways; the chosen one is white. */
@Composable
fun Chips(names: List<String>, chosen: Set<String>, modifier: Modifier = Modifier, onTap: (String) -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { n ->
            val on = n in chosen
            Box(Modifier.press(n) { onTap(n) }.background(if (on) White else Card, CircleShape).padding(horizontal = 16.dp, vertical = 9.dp)) {
                Say(n, size = 14.sp, color = if (on) Black else Grey, weight = 500, lines = 1)
            }
        }
    }
}

/**
 * A password as text: letters white, digits and symbols grey, so "l" and "1" or "O" and "0"
 * can't be confused. Hidden, it's a row of dots.
 */
@Composable
fun Secret(text: String, hidden: Boolean, modifier: Modifier = Modifier, size: TextUnit = 17.sp, lines: Int = 1) {
    val shown = if (hidden) "•".repeat(minOf(text.length.coerceAtLeast(8), 14)) else text
    val styled = buildAnnotatedString {
        for (c in shown) {
            if (!hidden && !c.isLetter()) withStyle(SpanStyle(color = Grey)) { append(c) } else append(c)
        }
    }
    BasicText(
        styled, modifier,
        TextStyle(color = White, fontFamily = Grotesk, fontWeight = FontWeight(500), fontSize = size, letterSpacing = if (hidden) 0.12.em else 0.03.em, fontFeatureSettings = "tnum"),
        maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Text that settles one character at a time from random ones, like a departure board,
 * whenever it changes.
 */
@Composable
fun Settling(text: String, modifier: Modifier = Modifier, size: TextUnit = 24.sp) {
    val pool = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789#\$%&*+=?@"
    val progress = remember { Animatable(1f) }
    LaunchedEffect(text) { progress.snapTo(0f); progress.animateTo(1f, tween(280 + text.length * 12, easing = LinearEasing)) }
    val p = progress.value
    val settled = (p * text.length).toInt()
    val seed = (p * 40).toInt()
    val shown = buildString {
        text.forEachIndexed { i, c -> append(if (i < settled || c == '-' || c == ' ') c else pool[(i * 31 + seed * 7 + c.code) % pool.length]) }
    }
    Secret(shown, hidden = false, modifier = modifier, size = size, lines = 3)
}

/** A caption and a card of rows, the shape every settings group and item page uses. */
@Composable
fun Group(caption: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (caption != null) { Caption(caption, Modifier.padding(start = 8.dp, bottom = 8.dp)); }
        Column(Modifier.fillMaxWidth().card()) { content() }
    }
}

/**
 * One field on an item's page: a small label, the value, and buttons on the right.
 * Hold a hidden value to see it; it hides again when you let go.
 */
@Composable
fun FieldRow(
    label: String, value: String, secret: Boolean = false, mono: Boolean = false, lines: Int = 1,
    onCopy: (() -> Unit)? = null, end: @Composable () -> Unit = {},
) {
    var revealed by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val hidden = secret && !revealed && !holding
    val view = LocalView.current
    Row(
        Modifier.fillMaxWidth()
            .pointerInput(secret) {
                detectTapGestures(
                    onPress = {
                        if (secret) { holding = true; view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                        tryAwaitRelease(); holding = false
                    },
                    onDoubleTap = if (onCopy != null) { _ -> onCopy() } else null,
                )
            }
            .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (label.isNotEmpty()) { Say(label, size = 12.sp, color = Grey, weight = 500); Spacer(Modifier.height(3.dp)) }
            if (secret || mono) Secret(value, hidden, lines = lines) else Say(value, size = 16.sp, lines = lines)
        }
        end()
        if (secret) RoundButton(if (revealed) Icons.EYE_OFF else Icons.EYE, if (revealed) "Hide" else "Show", size = 40.dp, tint = Card) { revealed = !revealed }
        if (onCopy != null) RoundButton(Icons.COPY, "Copy $label", size = 40.dp, tint = Card, onClick = onCopy)
    }
}


/** An item's tile: its app's or site's icon when there is one, its letters otherwise. */
@Composable
fun ItemTile(model: com.ohansoftwares.ohanpass.Model, i: com.ohansoftwares.ohanpass.core.Item, modifier: Modifier = Modifier, size: Dp = 44.dp) =
    Tile(i.title, i.kind, modifier, size, model.icons.of(i, model.siteIcons))
