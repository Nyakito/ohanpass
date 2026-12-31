@file:OptIn(ExperimentalTextApi::class)

package com.ohansoftwares.ohanpass.ui

import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.R

// The Ohan UI kit (from OhanCam, by way of OhanContacts): black, white, dots, and one red.
// Red is the one accent, used lightly as N files does: the chosen tab, a switch that's on, a
// favourite, text actions, the filled part of a dot meter. It also marks errors, danger and a
// code about to run out. Everything else is black, white and grey.
// OhanPass's own additions are in Parts.kt.

val Black = Color.Black
val White = Color.White
val Card = Color(0xFF161617)
val Raised = Color(0xFF262628)
val Grey = Color(0xFFA0A0A4)
val Faint = Color(0xFF5C5C60)
val Line = Color(0x1FFFFFFF)
val Red = Color(0xFFD71921)

private fun weighted(id: Int, weight: Int) = Font(id, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
val Dots = FontFamily(weighted(R.font.doto, 900))
val Grotesk = FontFamily(weighted(R.font.space_grotesk, 400), weighted(R.font.space_grotesk, 500), weighted(R.font.space_grotesk, 700))

@Composable
fun Say(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 15.sp, color: Color = White, weight: Int = 400,
    align: TextAlign = TextAlign.Start, lines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier,
    TextStyle(color = color, fontFamily = Grotesk, fontWeight = FontWeight(weight), fontSize = size, lineHeight = size * 1.35f, textAlign = align),
    maxLines = lines, overflow = TextOverflow.Ellipsis,
)

/** Dot-matrix type, for big words and numbers. */
@Composable
fun DotText(text: String, modifier: Modifier = Modifier, size: TextUnit = 22.sp, color: Color = White, align: TextAlign = TextAlign.Start) =
    BasicText(dotted(text), modifier, TextStyle(color = color, fontFamily = Dots, fontWeight = FontWeight(900), fontSize = size, lineHeight = size * 0.95f, textAlign = align), maxLines = 1, softWrap = false)

/** Doto draws "." and "°" as small crosses, which read as "+"; use Space Grotesk's round ones. */
fun dotted(text: String): AnnotatedString = buildAnnotatedString {
    for (c in text) {
        if (c == '.' || c == '°' || c == ':') withStyle(SpanStyle(fontFamily = Grotesk, fontWeight = FontWeight(if (c == '°') 400 else 700))) { append(c) } else append(c)
    }
}

/** Small spaced capitals above a group, like Nothing's settings. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Grey) =
    BasicText(text.uppercase(), modifier, TextStyle(color = color, fontFamily = Grotesk, fontWeight = FontWeight(500), fontSize = 11.sp, letterSpacing = 0.14.em))

/** Line icons on a 24 grid, 1.7 stroke, round ends. */
object Icons {
    const val BACK = "M15 5l-7 7 7 7"
    const val CLOSE = "M6 6l12 12M18 6 6 18"
    const val PLUS = "M12 5v14M5 12h14"
    const val CHECK = "M5 12.500l4.500 4.500L19 7"
    const val SEARCH = "M10.500 4a6.500 6.500 0 1 0 0.01 0zM15.300 15.300 20 20"
    const val MORE = "M12 5.500v0.01M12 12v0.01M12 18.500v0.01"
    const val TRASH = "M4.500 7h15M9.500 7V4.500h5V7M6.500 7l1 13h9l1-13M10 11v5.500M14 11v5.500"
    const val EDIT = "M15 5l4 4L9 19H5v-4zM13 7l4 4"
    const val SHARE = "M12 15V3.500M7.500 8 12 3.500 16.500 8M5 12.500V20h14v-7.500"
    const val COPY = "M9 9h10v10H9zM5 15V5h10"
    const val STAR = "M12 3.500l2.600 5.400 5.900 0.800-4.300 4.100 1 5.800L12 16.800l-5.200 2.800 1-5.800-4.300-4.100 5.900-0.800z"
    const val SETTINGS = "M4 7h10M18 7h2M16 4.500v5M4 17h2M10 17h10M8 14.500v5"
    const val INFO = "M12 3a9 9 0 1 0 0.01 0zM12 11v5.500M12 7.500v0.01"
    const val HISTORY = "M4 12a8 8 0 1 0 2.300-5.700L4 8.500M4 4v4.500h4.500M12 8v4.500l3 1.800"
    const val PLAY = "M8 5.500v13l10.500-6.500z"
    const val PAUSE = "M8.500 5.500v13M15.500 5.500v13"
    const val STOP = "M7 7h10v10H7z"
    const val PHONE = "M6.500 3.500h3l1.500 4-2 1.500a11 11 0 0 0 6 6l1.500-2 4 1.500v3a2 2 0 0 1-2 2A16 16 0 0 1 4.500 5.500a2 2 0 0 1 2-2z"
    const val MESSAGE = "M4.500 5.500h15v10.500h-9L6 20v-4H4.500z"
    const val MAIL = "M3.500 6h17v12h-17zM3.500 6.500 12 13l8.500-6.500"
    const val PIN = "M12 21s-6.500-6-6.500-11a6.500 6.500 0 0 1 13 0c0 5-6.500 11-6.500 11zM12 7.500a2.500 2.500 0 1 0 0.01 0z"
    const val REFRESH = "M19.500 12a7.500 7.500 0 1 1-2.200-5.300L19.500 9M19.500 4v5h-5"
    const val LOCK = "M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 7 0v3"
    const val UNDO = "M9 14 4.500 9.500 9 5M4.500 9.500H15a5 5 0 0 1 0 10h-3"
    const val WHATSAPP = "M12 3.500a8.500 8.500 0 0 0-7.300 12.800L3.500 20.500l4.300-1.100A8.500 8.500 0 1 0 12 3.500zM9.300 8.800c0.300 2.700 2.600 5 5.300 5.400l1-1.300-1.700-0.900-0.800 0.600a4 4 0 0 1-1.900-1.900l0.600-0.800-0.900-1.700z"
    const val PERSON = "M12 4a3.800 3.800 0 1 0 0.010 0zM4.500 20a7.500 7.500 0 0 1 15 0"
    const val BACK10 = "M11.500 6.500 6 12l5.500 5.500M18 6.500 12.500 12l5.500 5.500"
    const val AHEAD10 = "M12.500 6.500 18 12l-5.500 5.500M6 6.500 11.500 12 6 17.500"
    const val CAKE = "M5 20.500h14v-7H5zM5 16.500c2 1.200 3.500-1.200 5 0s3 1.200 4.500 0 3-1.200 4.500 0M12 13.500v-3M12 7.500v0.01"
    const val DOWNLOAD = "M12 3.500V15M7.500 10.500 12 15l4.500-4.500M5 12.500V20h14v-7.500"
    const val TAG = "M4 4h7.500l8.500 8.500-7.500 7.500L4 11.500zM8.500 8.500v0.01"
    const val BACKSPACE = "M8.500 5.500H20v13H8.500L3 12zM11.500 9.500l5 5M16.500 9.500l-5 5"
    const val KEY = "M8 10.500a4.500 4.500 0 1 0 0.01 0zM12 13.500h8.500M17.500 13.500v3M20.500 13.500v2.500"
    const val CARD = "M3.500 6h17v12h-17zM3.500 10h17M7 15h4"
    const val NOTE = "M6 3.500h9l3.500 3.500v13.500H6zM9.500 11h5M9.500 14.500h5M9.500 7.500h2"
    const val WIFI = "M3.500 9.500a12 12 0 0 1 17 0M6.500 12.800a7.800 7.800 0 0 1 11 0M9.500 16a3.500 3.500 0 0 1 5 0M12 19.300v0.01"
    const val EYE = "M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12zM12 9a3 3 0 1 0 0.01 0z"
    const val EYE_OFF = "M4 4l16 16M10 6a10 10 0 0 1 2-0.500c6 0 9.500 6.500 9.500 6.500a17 17 0 0 1-2.600 3.400M6.400 7.700A17 17 0 0 0 2.500 12S6 18.500 12 18.500a9 9 0 0 0 4-0.900M9.900 10a3 3 0 0 0 4.100 4.100"
    const val FINGER = "M6.500 7a7.500 7.500 0 0 1 12.500 3.500M5 11.500a7 7 0 0 1 0.500-2.500M12 7.500a4.500 4.500 0 0 1 4.500 4.500c0 3-0.500 5.500-1.500 7.500M7.500 12a4.500 4.500 0 0 1 2.500-4M7.500 15c0.500 1.700 0.500 3.300 0 5M12 11.500c0 3.500-0.500 6.500-2 9M19.300 14c0 2-0.300 3.800-0.800 5.500"
    const val GLOBE = "M12 3a9 9 0 1 0 0.01 0zM3 12h18M12 3c-2.500 2.500-3.500 5.700-3.500 9s1 6.500 3.500 9c2.500-2.500 3.500-5.700 3.500-9s-1-6.500-3.500-9z"
    const val DICE = "M5 5h14v14H5zM9 9v0.01M15 9v0.01M12 12v0.01M9 15v0.01M15 15v0.01"
    const val QR = "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 18h2v2h-2zM14 18v2M18 14h2"
    const val SHIELD = "M12 3.500l7 2.500v5.500c0 4.500-3 7.800-7 9-4-1.200-7-4.500-7-9V6z"
    const val KEYHOLE = "M12 4a4 4 0 0 0-2 7.500L8.500 20h7L14 11.500A4 4 0 0 0 12 4z"
    const val VAULT = "M4 4h16v16H4zM12 8.500a3.500 3.500 0 1 0 0.01 0zM12 12v0.01M7 20v1.500M17 20v1.500"
    const val UPLOAD = "M12 15V3.500M7.500 8 12 3.500 16.500 8M5 12.500V20h14v-7.500"
    const val PRINT = "M7 9V4h10v5M7 17H4.500V9h15v8H17M7 14h10v6H7z"
    const val TIMER = "M12 7.500v5l3 2M12 4a8.500 8.500 0 1 0 0.01 0zM10 2.500h4"
    const val PLUS_SMALL = "M12 8v8M8 12h8"
    const val ARROW_RIGHT = "M9 5l7 7-7 7"
    const val CAMERA = "M4 8h3.500l1.500-2.500h6L16.500 8H20v11H4zM12 10.500a3 3 0 1 0 0.01 0z"
    const val IMAGE = "M4 5h16v14H4zM4 16l4.500-4.500 4 4 2.500-2.500L20 18M15.500 9v0.01"
    const val LINK = "M10 14a4 4 0 0 0 5.700 0l3-3a4 4 0 0 0-5.700-5.700l-1 1M14 10a4 4 0 0 0-5.700 0l-3 3a4 4 0 0 0 5.700 5.700l1-1"
    const val KEYBOARD = "M3.500 6.500h17v11h-17zM7 10v0.01M10.500 10v0.01M14 10v0.01M17 10v0.01M8 14h8"
    /** A code's dial: a ring with a hand, for 2FA codes. */
    const val DIAL = "M12 3.500a8.500 8.500 0 1 0 0.01 0zM12 7v5h4M12 2v0.01M19 5v0.01M22 12v0.01"
    const val FILE = "M6 3.500h8l4.500 4.500v12.500H6zM14 3.500V8h4.500"
}

@Composable
fun Icon(path: String, modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = White, stroke: Float = 1.7f) {
    val shape = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            drawPath(shape, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** One short buzz, like a key. */
@Composable
fun rememberTick(): (Boolean) -> Unit {
    val view = LocalView.current
    return remember(view) { { strong -> view.performHapticFeedback(if (strong) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP) } }
}

/** Clickable that sinks a little while pressed, with no ripple. */
@Composable
fun Modifier.press(
    label: String? = null, enabled: Boolean = true, haptic: Boolean = true, sink: Float = 0.94f,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) sink else 1f, spring(dampingRatio = 0.55f, stiffness = 900f), label = "press")
    val tick = rememberTick()
    return this.scale(s).combinedClickable(
        interactionSource = source, indication = null, enabled = enabled, role = Role.Button,
        onLongClick = onLongClick?.let { { tick(true); it() } },
        onClick = { if (haptic) tick(false); onClick() },
    ).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

/** A round button whose icon can stay upright as the phone turns. */
@Composable
fun RoundButton(
    icon: String, label: String, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, turn: Float = 0f,
    size: Dp = 48.dp, tint: Color? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    Box(
        modifier.size(size).press(label, enabled, onLongClick = onLongClick, onClick = onClick)
            .background(tint ?: if (on) White else Raised, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val fg = if (on && tint == null) Black else White
        Icon(icon, if (turn == 0f) Modifier else Modifier.rotate(turn), color = if (enabled) fg else fg.copy(alpha = 0.35f))
    }
}


/** A pill: solid white for the main action, dark for the rest, red for danger. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, dark: Boolean = false, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = when { danger -> Red; dark -> Raised; else -> White }
    Box(
        modifier.press(enabled = enabled, onClick = onClick).background(bg, CircleShape).alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) { Say(text, color = if (dark || danger) White else Black, weight = 500, lines = 1) }
}

/** A choice among a few, as a row of pills; the chosen one is white. */
@Composable
fun <T> Choice(options: List<T>, chosen: T, name: (T) -> String, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    Row(modifier.clip(CircleShape).background(Card).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { o ->
            val on = o == chosen
            Box(
                Modifier.weight(1f).press(name(o)) { onChoose(o) }.background(if (on) White else Card, CircleShape).padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Say(name(o), size = 14.sp, color = if (on) Black else Grey, weight = 500) }
        }
    }
}

/** Nothing-style switch: a pill with a dot that slides; red with a white dot when on, as in N files. */
@Composable
fun Toggle(on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 700f), label = "toggle")
    Box(modifier.size(52.dp, 30.dp).press(sink = 1f) { onChange(!on) }.background(if (on) Red else Raised, CircleShape).padding(4.dp)) {
        Box(Modifier.offset(x = (22 * x).dp).size(22.dp).clip(CircleShape).background(if (on) White else Grey))
    }
}

/** A dark rounded card. */
fun Modifier.card(radius: Dp = 26.dp, color: Color = Card) = this.clip(RoundedCornerShape(radius)).background(color)

/** A row in a card: title, optional detail, and something on the right. */
@Composable
fun Entry(title: String, detail: String? = null, onClick: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.press(sink = 0.98f, onClick = onClick) else Modifier).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Say(title, size = 16.sp)
            if (detail != null) Say(detail, size = 13.sp, color = Grey)
        }
        end()
    }
}

/** Screen header: a back arrow or nothing, a dot-matrix title, and actions on the right. */
@Composable
fun Header(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) { RoundButton(Icons.BACK, "Back", size = 44.dp, onClick = onBack); Spacer(Modifier.width(12.dp)) }
        DotText(title, Modifier.weight(1f), size = 26.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * An in-app panel that rises from the bottom over a dimmed screen.
 * The family uses these instead of system dialogs and pickers.
 */
@Composable
fun BoxScope.Panel(open: Boolean, onClose: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (open) BackHandler(onBack = onClose)
    AnimatedVisibility(open, Modifier.matchParentSize(), enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose))
    }
    AnimatedVisibility(
        open, Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 500f)) { it } + fadeIn(),
        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(32.dp)).background(Card)
                .clickable(remember { MutableInteractionSource() }, null) {}.navigationBarsPadding().imePadding().padding(20.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(CircleShape).background(Raised))
            if (title != null) { Spacer(Modifier.height(16.dp)); DotText(title, size = 24.sp) }
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

/**
 * A text field: white text on raised grey, red cursor.
 * A [secret] field keeps the keyboard from learning or suggesting what's typed, and
 * shows dots while [hidden]. With [peek] an eye button shows what's typed, until it's tapped again.
 * [mono] sets it in fixed-width figures, for passwords and numbers.
 */
@Composable
fun Field(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text,
    lead: String? = null, single: Boolean = true, onDone: (() -> Unit)? = null, autoFocus: Boolean = false,
    secret: Boolean = false, hidden: Boolean = false, mono: Boolean = false, words: Boolean = false, next: Boolean = false,
    peek: Boolean = false, end: (@Composable RowScope.() -> Unit)? = null,
) {
    if (peek) {
        var shown by remember { mutableStateOf(false) }
        return Field(value, onChange, hint, modifier, keyboard, lead, single, onDone, autoFocus, secret, hidden && !shown, mono, words, next) {
            RoundButton(if (shown) Icons.EYE_OFF else Icons.EYE, if (shown) "Hide" else "Show", size = 40.dp, tint = Raised) { shown = !shown }
            if (end != null) { Spacer(Modifier.width(4.dp)); end() }
        }
    }
    // With autoFocus the keyboard comes up with the text selected, so typing replaces it.
    var tfv by remember { mutableStateOf(TextFieldValue(value, if (autoFocus) TextRange(0, value.length) else TextRange(value.length))) }
    if (tfv.text != value) tfv = TextFieldValue(value, TextRange(value.length))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) { delay(280); runCatching { focus.requestFocus() } } }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(if (single) 30.dp else 22.dp)).background(Raised)
            .padding(start = 18.dp, end = if (end != null) 6.dp else 18.dp, top = if (end != null) 6.dp else 14.dp, bottom = if (end != null) 6.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) { Icon(lead, size = 20.dp, color = Grey); Spacer(Modifier.width(10.dp)) }
        Box(Modifier.weight(1f).padding(vertical = if (end != null) 8.dp else 0.dp)) {
            if (value.isEmpty()) Say(hint, color = Faint, size = 16.sp)
            BasicTextField(
                tfv, { tfv = it; if (it.text != value) onChange(it.text) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = single,
                textStyle = TextStyle(color = White, fontFamily = Grotesk, fontSize = 16.sp, fontFeatureSettings = if (mono) "tnum" else null, letterSpacing = if (mono && !hidden) 0.04.em else TextUnit.Unspecified),
                cursorBrush = SolidColor(Red),
                visualTransformation = if (hidden) PasswordVisualTransformation('•') else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secret && keyboard == KeyboardType.Text) KeyboardType.Password else keyboard,
                    capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                    // Web addresses, emails and numbers are typed exactly: autocorrect would split them into words.
                    autoCorrectEnabled = !secret && keyboard == KeyboardType.Text,
                    imeAction = when { onDone != null -> ImeAction.Done; next -> ImeAction.Next; else -> ImeAction.Default },
                ),
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            )
        }
        if (end != null) Row(verticalAlignment = Alignment.CenterVertically, content = end)
    }
}

/** A thin line between rows. */
@Composable
fun Rule(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(Line))

/** A red dot that means "live". */
@Composable
fun LiveDot(modifier: Modifier = Modifier, size: Dp = 8.dp) = Box(modifier.size(size).clip(CircleShape).background(Red))

/** Empty state: a dot-matrix word and a short line. */
@Composable
fun Empty(word: String, line: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DotText(word, size = 30.sp, color = Faint)
        Spacer(Modifier.height(10.dp))
        Say(line, color = Grey, align = TextAlign.Center)
    }
}
