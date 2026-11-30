package com.liquidcam

import androidx.camera.video.Quality
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// Palet: HANYA hitam, abu-abu, putih
val BG = Color(0xFF0A0A0A); val G1 = Color(0xFF2A2A2A); val G2 = Color(0xFF6E6E6E); val W = Color.White

/** Efek glass: gradasi translusen + border tipis (Android 11 tidak punya blur backdrop native) */
fun Modifier.glass(r: Dp = 20.dp): Modifier {
    val sh = RoundedCornerShape(r)
    return this.clip(sh)
        .background(Brush.verticalGradient(listOf(Color(0x662A2A2A), Color(0x440A0A0A))))
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x11FFFFFF))), sh)
}
fun Modifier.eat(): Modifier = pointerInput(Unit) { detectTapGestures { } }
fun qName(q: Quality) = when (q) { Quality.UHD -> "4K"; Quality.FHD -> "1080p"; Quality.HD -> "720p"; else -> "480p" }

/** Ikon outline putih digambar manual (tanpa library ikon = APK kecil) */
@Composable
fun Ic(k: String, c: Color = W, sz: Dp = 24.dp) {
    Canvas(Modifier.size(sz)) {
        val s = this.size.minDimension; val w = s * .08f; val st = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun ln(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, Offset(s * x1, s * y1), Offset(s * x2, s * y2), w, StrokeCap.Round)
        when (k) {
            "flash" -> drawPath(Path().apply {
                moveTo(s * .58f, s * .06f); lineTo(s * .26f, s * .54f); lineTo(s * .48f, s * .54f)
                lineTo(s * .42f, s * .94f); lineTo(s * .74f, s * .44f); lineTo(s * .52f, s * .44f); close()
            }, c, style = st)
            "timer" -> { drawCircle(c, s * .36f, Offset(s * .5f, s * .58f), style = st); ln(.5f, .58f, .5f, .38f); ln(.4f, .08f, .6f, .08f) }
            "grid" -> {
                drawRoundRect(c, Offset(s * .1f, s * .1f), Size(s * .8f, s * .8f), CornerRadius(s * .1f), style = st)
                ln(.37f, .1f, .37f, .9f); ln(.63f, .1f, .63f, .9f); ln(.1f, .37f, .9f, .37f); ln(.1f, .63f, .9f, .63f)
            }
            "set" -> {
                ln(.1f, .25f, .9f, .25f); ln(.1f, .5f, .9f, .5f); ln(.1f, .75f, .9f, .75f)
                drawCircle(c, s * .09f, Offset(s * .65f, s * .25f), style = st)
                drawCircle(c, s * .09f, Offset(s * .35f, s * .5f), style = st)
                drawCircle(c, s * .09f, Offset(s * .7f, s * .75f), style = st)
            }
            "flip" -> {
                drawArc(c, 30f, 280f, false, Offset(s * .15f, s * .15f), Size(s * .7f, s * .7f), style = st)
                drawPath(Path().apply { moveTo(s * .6f, s * .1f); lineTo(s * .86f, s * .26f); lineTo(s * .58f, s * .38f) }, c, style = st)
            }
            "filt" -> {
                drawCircle(c, s * .26f, Offset(s * .38f, s * .42f), style = st)
                drawCircle(c, s * .26f, Offset(s * .62f, s * .42f), style = st)
                drawCircle(c, s * .26f, Offset(s * .5f, s * .64f), style = st)
            }
        }
    }
}

@Composable
fun IcBtn(k: String, on: Boolean = false, label: String = "", onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(16.dp)).background(if (on) W.copy(.18f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Ic(k, if (on) W else W.copy(.8f))
        if (label.isNotEmpty()) Text(label, color = W, fontSize = 11.sp, modifier = Modifier.padding(start = 3.dp))
    }
}

@Composable fun TxtBtn(t: String, f: () -> Unit) =
    Text(t, color = W, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = f).padding(10.dp))

@Composable fun Cp(t: String, sel: Boolean, f: () -> Unit) =
    Text(t, color = if (sel) BG else W, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) W else G1).clickable(onClick = f).padding(horizontal = 14.dp, vertical = 8.dp))

@Composable fun Lb(t: String) = Text(t, color = W.copy(.65f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))

@Composable fun Tg(t: String, on: Boolean, f: () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(t, color = W, fontSize = 14.sp)
        Switch(on, { f() }, colors = SwitchDefaults.colors(
            checkedThumbColor = BG, checkedTrackColor = W, uncheckedThumbColor = W, uncheckedTrackColor = G1, uncheckedBorderColor = G2))
    }

@Composable fun slc() = SliderDefaults.colors(thumbColor = W, activeTrackColor = W, inactiveTrackColor = G2)

/** Slider vertikal tipis untuk zoom */
@Composable
fun VSlider(v: Float, lo: Float, hi: Float, mod: Modifier, on: (Float) -> Unit) {
    var h by remember { mutableFloatStateOf(1f) }
    val cb by rememberUpdatedState(on)
    fun f(y: Float) = cb(lo + (1f - (y / h).coerceIn(0f, 1f)) * (hi - lo))
    Canvas(mod.width(32.dp).onSizeChanged { h = it.height.toFloat() }.pointerInput(Unit) {
        detectDragGestures(onDragStart = { f(it.y) }) { ch, _ -> ch.consume(); f(ch.position.y) }
    }) {
        val x = size.width / 2; val fr = ((v - lo) / (hi - lo)).coerceIn(0f, 1f); val ty = size.height * (1 - fr)
        drawLine(G2, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx(), StrokeCap.Round)
        drawLine(W, Offset(x, size.height), Offset(x, ty), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(W, 8.dp.toPx(), Offset(x, ty))
    }
}

@Composable
fun FocusRing(p: Offset, key: Int) {
    val a = remember { Animatable(1f) }
    LaunchedEffect(key) { a.snapTo(1.5f); a.animateTo(1f, tween(200)); delay(900); a.animateTo(0f, tween(250)) }
    Canvas(Modifier.fillMaxSize()) {
        if (a.value > 0f) drawCircle(W, 36.dp.toPx() * a.value.coerceAtMost(1.5f), p, alpha = a.value.coerceIn(0f, 1f), style = Stroke(2.dp.toPx()))
    }
}

/** Grid 3x3 + indikator level (garis lurus saat HP rata) */
@Composable
fun GridLevel(c: Cam) {
    Canvas(Modifier.fillMaxSize()) {
        val a = W.copy(alpha = .35f)
        for (i in 1..2) {
            drawLine(a, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.dp.toPx())
            drawLine(a, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.dp.toPx())
        }
        val r = c.roll.floatValue
        rotate(-r) {
            drawLine(if (abs(r) < 1.5f) W else W.copy(alpha = .55f),
                Offset(size.width / 2 - 40.dp.toPx(), size.height / 2), Offset(size.width / 2 + 40.dp.toPx(), size.height / 2), 2.dp.toPx())
        }
    }
}

@Composable
fun Shutter(c: Cam) {
    val rec = c.recording.value
    val sc by animateFloatAsState(if (rec) .5f else 1f, tween(180), label = "sh")
    Box(Modifier.size(78.dp).border(3.dp, W, CircleShape).clip(CircleShape).clickable { c.shoot() }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(62.dp * sc).clip(RoundedCornerShape(if (rec) 22 else 50)).background(if (c.mode.v == 1 && !rec) G2 else W))
        if (c.cd.intValue > 0) Text("${c.cd.intValue}", color = BG, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun FilterPanel(c: Cam) {
    if (c.mode.v == 1) Text("Filter & Beauty hanya diterapkan ke foto. Video direkam tanpa filter.", color = W.copy(.7f), fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Fx.names.forEachIndexed { i, n -> Cp(n, c.filter.v == i) { c.set(c.filter, i) } }
    }
    Lb("Intensitas ${c.inten.v}%")
    Slider(c.inten.v.toFloat(), { c.inten.v = it.roundToInt() }, valueRange = 0f..100f, onValueChangeFinished = { c.save(c.inten) }, colors = slc())
    Tg("Beauty Mode", c.beauty.v == 1) { c.set(c.beauty, 1 - c.beauty.v) }
    if (c.beauty.v == 1) {
        Lb("Kekuatan ${c.bStr.v}")
        Slider(c.bStr.v.toFloat(), { c.bStr.v = it.roundToInt() }, valueRange = 1f..10f, steps = 8, onValueChangeFinished = { c.save(c.bStr) }, colors = slc())
    }
}

@Composable
fun SettingsPanel(c: Cam) {
    val vid = c.mode.v == 1
    Lb("Rasio")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("FULL", "4:3", "1:1").forEachIndexed { i, t -> Cp(t, c.ratio.v == i) { c.setRatio(i) } } }
    if (!vid) {
        Lb("Resolusi foto (yang didukung HP)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            c.photoSizes.value.forEachIndexed { i, s -> Cp("${(s.width * s.height / 1_000_000f).roundToInt()}MP", c.pIdx.v == i) { c.setPhotoIdx(i) } }
        }
    } else {
        Lb("Resolusi video (yang didukung HP)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { c.vidQs.value.forEachIndexed { i, q -> Cp(qName(q), c.vi() == i) { c.setVidIdx(i) } } }
        if (c.ok60.value) {
            Lb("FPS")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Cp("30", c.fps.v == 0) { c.setFps(0) }; Cp("60", c.fps.v == 1) { c.setFps(1) } }
        }
        Lb("Stabilizer (EIS)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("OFF", "STANDARD", "STRONG").forEachIndexed { i, t -> Cp(t, c.eis.v == i) { c.setEis(i) } } }
    }
    Spacer(Modifier.height(10.dp))
    Tg("Auto Enhance 4K", c.enhance.v == 1) { c.set(c.enhance, 1 - c.enhance.v) }
    Tg("Watermark", c.mark.v == 1) { c.set(c.mark, 1 - c.mark.v) }
    Tg("Lokasi EXIF", c.geo.v == 1) { c.set(c.geo, 1 - c.geo.v) }
    Tg("Tap layar = jepret", c.tapCap.v == 1) { c.set(c.tapCap, 1 - c.tapCap.v) }
    Lb("LiquidCam v${c.ver}")
}

@Composable
fun MI(t: String, on: Boolean, f: () -> Unit) =
    Text((if (on) "●  " else "○  ") + t, color = W, fontSize = 15.sp,
        modifier = Modifier.widthIn(min = 240.dp).clickable(onClick = f).padding(horizontal = 16.dp, vertical = 12.dp))

@Composable
fun CamScreen(c: Cam) {
    val sc = rememberCoroutineScope()
    val flip = remember { Animatable(0f) }
    val dens = LocalDensity.current.density
    var panel by remember { mutableIntStateOf(0) } // 0 tutup, 1 filter, 2 setting
    SideEffect { c.onTap = { panel = 0 } }
    LaunchedEffect(c.filter.v, c.inten.v, c.beauty.v, c.bStr.v, c.mode.v) { c.paint() }

    Box(Modifier.fillMaxSize().background(BG)) {
        // ===== Viewfinder =====
        val pm = if (c.ratio.v == 0) Modifier.fillMaxSize()
        else Modifier.fillMaxWidth().aspectRatio(if (c.ratio.v == 1) .75f else 1f).align(Alignment.Center)
        Box(pm.onSizeChanged { c.boxRatio = it.width.toFloat() / it.height }.graphicsLayer { rotationY = flip.value; cameraDistance = 14f * dens }) {
            AndroidView({ c.pv }, Modifier.fillMaxSize())
            if (c.grid.v == 1) GridLevel(c)
            c.focusPt.value?.let { FocusRing(it, c.focusKey.intValue) }
        }

        // ===== Top bar =====
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp).glass(22.dp).padding(horizontal = 6.dp)) {
            IcBtn("flash", c.flash.v > 0, listOf("", "ON", "AUTO")[c.flash.v]) { c.buzz(); c.setFlash((c.flash.v + 1) % 3) }
            IcBtn("timer", c.timer.v > 0, listOf("", "3s", "5s", "10s")[c.timer.v]) { c.buzz(); c.set(c.timer, (c.timer.v + 1) % 4) }
            IcBtn("grid", c.grid.v == 1) { c.buzz(); c.set(c.grid, 1 - c.grid.v); c.sensors() }
            IcBtn("set", panel == 2) { c.buzz(); panel = if (panel == 2) 0 else 2 }
        }
        if (c.recording.value) Text("REC %02d:%02d".format(c.recSec.intValue / 60, c.recSec.intValue % 60), color = W, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 66.dp).glass(14.dp).padding(horizontal = 12.dp, vertical = 4.dp))
        if (c.showInfo.value) Text(c.info.value, color = W, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 66.dp, start = 12.dp).glass(12.dp).padding(8.dp))
        if (c.showHist.value && c.mode.v != 1) Canvas(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 66.dp, end = 12.dp).size(96.dp, 44.dp).glass(12.dp)) {
            val h = c.hist.value; val bw = size.width / h.size
            h.forEachIndexed { i, v -> drawRect(W.copy(.85f), Offset(i * bw, size.height * (1 - v)), Size(bw * .8f, size.height * v)) }
        }

        // ===== Side control (zoom + filter + rasio) =====
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).glass(24.dp).padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("%.1fx".format(c.zoom.floatValue), color = W, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            VSlider(c.zoom.floatValue, 1f, c.zmax.floatValue, Modifier.height(170.dp)) { c.zoomTo(it) }
            IcBtn("filt", panel == 1) { c.buzz(); panel = if (panel == 1) 0 else 1 }
            TxtBtn(listOf("FULL", "4:3", "1:1")[c.ratio.v]) { c.buzz(); c.setRatio((c.ratio.v + 1) % 3) }
        }

        // ===== Slider sharpness / fokus manual =====
        if (panel == 0 && (c.showSharp.value || c.zoom.floatValue >= 2f || c.manual.value)) {
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 175.dp, start = 24.dp, end = 70.dp).glass(20.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (c.showSharp.value || c.zoom.floatValue >= 2f) {
                    Lb("Sharpness Recovery ${c.sharp.v}")
                    Slider(c.sharp.v.toFloat(), { c.sharp.v = it.roundToInt() }, valueRange = 0f..100f, onValueChangeFinished = { c.save(c.sharp) }, colors = slc())
                }
                if (c.manual.value) {
                    Lb("Fokus Manual (jauh → dekat)")
                    Slider(c.mfVal.floatValue, { c.mfVal.floatValue = it; c.manualFocus(true, it) }, colors = slc())
                }
            }
        }

        // ===== Bottom sheet glass (filter / setting) =====
        AnimatedVisibility(
            panel != 0, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 175.dp, start = 12.dp, end = 12.dp),
            enter = slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(180))
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).glass(24.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
                if (panel == 1) FilterPanel(c) else SettingsPanel(c)
            }
        }

        // ===== Bottom bar =====
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp).navigationBarsPadding().padding(bottom = 8.dp)
                .glass(30.dp).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("PHOTO", "VIDEO", "NIGHT").forEachIndexed { i, t ->
                    Text(t, color = if (c.mode.v == i) BG else W.copy(.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (c.mode.v == i) W else Color.Transparent)
                            .clickable { c.buzz(); c.setMode(i) }.padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(G1).border(1.dp, W.copy(.4f), RoundedCornerShape(14.dp)).clickable { c.buzz(); c.gallery() }) {
                    c.thumb.value?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Shutter(c)
                Box(Modifier.size(46.dp).clip(CircleShape).background(G1).clickable {
                    c.buzz()
                    sc.launch { flip.animateTo(90f, tween(130)); c.switchCam(); flip.snapTo(-90f); flip.animateTo(0f, tween(130)) }
                }, contentAlignment = Alignment.Center) { Ic("flip") }
            }
        }

        // ===== Menu long-press (glass) =====
        if (c.menu.value) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { c.menu.value = false }) {
                Column(Modifier.align(Alignment.Center).glass(24.dp).background(Color(0xAA0A0A0A)).padding(8.dp)) {
                    MI(if (c.minFocus.floatValue > 0f) "Fokus Manual" else "Fokus Manual (tidak didukung)", c.manual.value) {
                        if (c.minFocus.floatValue > 0f) { c.manual.value = !c.manual.value; c.manualFocus(c.manual.value, c.mfVal.floatValue) }; c.menu.value = false
                    }
                    MI("Kunci AE/AF", c.lock.value) { c.toggleLock(); c.menu.value = false }
                    MI("Zoom Blur Slider", c.showSharp.value) { c.showSharp.value = !c.showSharp.value; c.menu.value = false }
                    MI("Info ISO/Shutter", c.showInfo.value) { c.setInfo(!c.showInfo.value); c.menu.value = false }
                    MI("Grid Toggle", c.grid.v == 1) { c.set(c.grid, 1 - c.grid.v); c.sensors(); c.menu.value = false }
                    MI("Histogram", c.showHist.value) { c.toggleHist(); c.menu.value = false }
                }
            }
        }

        // ===== Pesan error (ketuk untuk menutup) =====
        if (c.err.value.isNotEmpty()) Text(c.err.value, color = W, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.Center).padding(24.dp).glass(16.dp).clickable { c.err.value = "" }.padding(14.dp))

        // ===== Overlay: hitung mundur, proses 4K, screen flash =====
        if (c.cd.intValue > 0) Text("${c.cd.intValue}", Modifier.align(Alignment.Center), color = W.copy(.9f), fontSize = 110.sp, fontWeight = FontWeight.Light)
        if (c.busy.value && c.mode.v != 1) Box(Modifier.fillMaxSize().background(Color(0x99000000)).eat(), Alignment.Center) {
            Column(Modifier.glass(24.dp).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = W)
                Spacer(Modifier.height(14.dp))
                Text(if (c.enhance.v == 1) "Memproses 4K Fullcolor..." else "Menyimpan...", color = W)
            }
        }
        if (c.screenFlash.value) Box(Modifier.fillMaxSize().background(W))
    }
}

/** Laporan crash: tampil sekali setelah aplikasi sempat berhenti sendiri */
@Composable
fun CrashView(t: String, close: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BG).statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
        Text("LiquidCam berhenti karena error. Screenshot layar ini dan kirim ke Claude.", color = W, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(t.take(3000), color = W.copy(.8f), fontSize = 10.sp, modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()))
        TxtBtn("LANJUT") { close() }
    }
}
