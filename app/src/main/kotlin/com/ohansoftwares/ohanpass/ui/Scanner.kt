package com.ohansoftwares.ohanpass.ui

import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.Qr
import com.ohansoftwares.ohanpass.ScanFor
import java.util.concurrent.Executors

/**
 * The camera, looking for a 2FA QR code, or for Google Authenticator's transfer codes one after
 * another. Frames are read on the phone and never kept.
 */
@Composable
fun Scanner(model: Model, owner: LifecycleOwner, purpose: ScanFor, onPicture: () -> Unit) {
    val context = LocalContext.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val wrongAt = remember { mutableLongStateOf(0L) }
    var wrong by remember { mutableStateOf(false) }
    LaunchedEffect(wrongAt.longValue) { if (wrongAt.longValue > 0) { wrong = true; delay(2500); wrong = false } }
    BackHandler { model.scanning = null; model.transfer = null }
    DisposableEffect(Unit) {
        val reader = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var last = 0L
        var lastText = ""
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: run { model.note = "The camera isn't available"; model.scanning = null; return@addListener }
            provider = p
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
            val finder = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
                .build()
            finder.setAnalyzer(reader) { image ->
                image.use {
                    val now = System.currentTimeMillis()
                    if (now - last < 120) return@use
                    last = now
                    val plane = it.planes[0]
                    val luma = ByteArray(plane.rowStride * it.height)
                    plane.buffer.apply { rewind(); get(luma, 0, minOf(luma.size, remaining())) }
                    val text = Qr.frame(luma, plane.rowStride, it.width, it.height) ?: return@use
                    if (text == lastText) return@use
                    lastText = text
                    main.execute { if (model.scanning != null && !model.link(text, purpose)) wrongAt.longValue = System.currentTimeMillis() }
                }
            }
            try { p.unbindAll(); p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, finder) }
            catch (e: Exception) { model.note = "The camera couldn't start"; model.scanning = null }
        }, main)
        onDispose { provider?.unbindAll(); reader.shutdown() }
    }

    Box(Modifier.fillMaxSize().background(Black)) {
        AndroidView({ view }, Modifier.fillMaxSize())
        Viewfinder(Modifier.fillMaxSize())
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.CLOSE, "Close the camera", size = 44.dp) { model.scanning = null; model.transfer = null }
            Spacer(Modifier.width(14.dp))
            DotText("Scan", size = 26.sp)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val t = model.transfer
            Box(Modifier.card(22.dp, Color(0xCC000000)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Say(
                    when {
                        t != null -> "${t.got.size} of ${t.size} transfer codes read. Show the next one."
                        wrong -> "That QR code isn't a 2FA code"
                        else -> "Point at the QR code on the site's 2FA setup page, or at Google Authenticator's transfer code"
                    },
                    size = 14.sp, color = if (wrong && t == null) Red else White, align = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(14.dp))
            Pill("From a screenshot", dark = true, onClick = onPicture)
        }
    }
}

/** Four corners of dots around the middle, with a line of light running down between them. */
@Composable
private fun Viewfinder(modifier: Modifier) {
    val sweep = rememberInfiniteTransition(label = "scan")
    val t by sweep.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "t")
    Canvas(modifier) {
        val side = size.minDimension * 0.7f
        val left = (size.width - side) / 2
        val top = (size.height - side) / 2.2f
        val dim = Color(0x8C000000)
        drawRect(dim, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, top))
        drawRect(dim, Offset(0f, top + side), androidx.compose.ui.geometry.Size(size.width, size.height - top - side))
        drawRect(dim, Offset(0f, top), androidx.compose.ui.geometry.Size(left, side))
        drawRect(dim, Offset(left + side, top), androidx.compose.ui.geometry.Size(size.width - left - side, side))
        val gap = 9.dp.toPx(); val r = 2.2.dp.toPx(); val arm = 6
        for ((cx, cy, sx, sy) in listOf(listOf(left, top, 1f, 1f), listOf(left + side, top, -1f, 1f), listOf(left, top + side, 1f, -1f), listOf(left + side, top + side, -1f, -1f))) {
            for (k in 0 until arm) {
                drawCircle(White, r, Offset(cx + sx * k * gap, cy))
                if (k > 0) drawCircle(White, r, Offset(cx, cy + sy * k * gap))
            }
        }
        val y = top + side * t
        val n = 24
        for (k in 0 until n) drawCircle(Red.copy(alpha = 0.85f), 1.6.dp.toPx(), Offset(left + side * (k + 0.5f) / n, y))
    }
}
