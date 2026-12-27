package com.ipvio.stream

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent

/** Android 17 (API 37): finding devices in the home network needs this runtime permission. */
private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
private fun CastPill(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = touchMin()).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF))
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, raw = true) }
}

/** Round button with the cast symbol. */
@Composable
fun CastButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (CastController.connected) Accent2 else Color.White
    Box(
        modifier.size(maxOf(48.dp, touchMin())).clip(RoundedCornerShape(50)).background(Color(0x66000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(28.dp)) {
            val w = size.width
            val line = Stroke(w * 0.08f)
            drawRect(color, Offset(w * 0.04f, w * 0.14f), Size(w * 0.92f, w * 0.72f), style = line)
            for (r in listOf(0.22f, 0.40f)) drawArc(color, -90f, 90f, false, Offset(w * (0.04f - r), w * (0.86f - r)), Size(w * 2 * r, w * 2 * r), style = line)
            drawCircle(color, w * 0.07f, Offset(w * 0.08f, w * 0.82f))
        }
    }
}

/** List of the Chromecast devices in the home network. */
@Composable
fun CastDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun allowed() = Build.VERSION.SDK_INT < 37 || ctx.checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var routes by remember { mutableStateOf(emptyList<MediaRouter.RouteInfo>()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val router = remember { MediaRouter.getInstance(ctx.applicationContext) }
    DisposableEffect(granted) {
        if (!granted) ask.launch(LOCAL_NETWORK)
        val selector = MediaRouteSelector.Builder()
            .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
            .build()
        fun refresh() { routes = router.routes.filter { !it.isDefault && it.matchesSelector(selector) } }
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        }
        router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refresh()
        onDispose { router.removeCallback(callback) }
    }
    AppDialog(onDismissRequest = onDismiss, properties = DialogProperties()) {
        Column(
            Modifier.widthIn(min = 260.dp, max = 420.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1B2030))
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Transmitir para", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, raw = true)
            if (!granted) {
                Text("Permita o acesso à rede local para encontrar o Chromecast.", color = Color.White, fontSize = 15.sp, raw = true)
                CastPill("Permitir") { ask.launch(LOCAL_NETWORK) }
            } else if (routes.isEmpty()) {
                Text("Procurando… O celular e a TV precisam estar no mesmo Wi-Fi.", color = Color(0xB3FFFFFF), fontSize = 15.sp, raw = true)
            }
            routes.forEach { route ->
                Box(Modifier.fillMaxWidth()) { CastPill(route.name) { route.select(); onDismiss() } }
            }
            if (CastController.connected) CastPill("Parar transmissão") { CastController.disconnect(); onDismiss() }
            CastPill("Fechar", onDismiss)
        }
    }
}

/** Covers the player while the picture runs on the Chromecast. */
@Composable
fun CastOverlay(title: String, live: Boolean, stepMs: Long, onPrev: (() -> Unit)?, onNext: (() -> Unit)?, onDevices: () -> Unit, onBack: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0D1020)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        CastButton(onDevices, Modifier.align(Alignment.TopEnd).padding(16.dp))
        Column(
            Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Transmitindo em " + CastController.deviceName, color = Accent2, fontSize = 16.sp, raw = true)
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, raw = true)
            CastController.error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 15.sp, textAlign = TextAlign.Center, raw = true) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                onPrev?.let { CastPill(if (live) "Canal −" else "Anterior", it) }
                if (!live) CastPill("−" + stepMs / 1000 + " s") { CastController.seekBy(-stepMs) }
                CastPill(if (CastController.playing) "Pausar" else "Reproduzir") { CastController.toggle() }
                if (!live) CastPill("+" + stepMs / 1000 + " s") { CastController.seekBy(stepMs) }
                onNext?.let { CastPill(if (live) "Canal +" else "Próximo", it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CastPill("Assistir no celular") { CastController.disconnect() }
                CastPill("Voltar", onBack)
            }
        }
    }
}
