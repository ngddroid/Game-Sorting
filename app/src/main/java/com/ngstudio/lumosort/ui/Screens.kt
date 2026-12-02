package com.ngstudio.lumosort.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.ngstudio.lumosort.BuildConfig
import com.ngstudio.lumosort.R
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.audio.Track
import com.ngstudio.lumosort.data.Levels
import com.ngstudio.lumosort.data.Store
import com.ngstudio.lumosort.engine.BirdPainter
import com.ngstudio.lumosort.engine.NutPainter
import com.ngstudio.lumosort.engine.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sin

@Composable
fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(remember { MutableInteractionSource() }, null) { uiTap(); onClick() }

// ---------------------------------------------------------------- Splash
@Composable
fun SplashScreen() {
    val ctx = LocalContext.current
    val progress = remember { Animatable(0f) }
    val lumoIn = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { lumoIn.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        launch { delay(350); title.animateTo(1f, tween(800)) }
        launch { progress.animateTo(0.7f, tween(900)) }
        withContext(Dispatchers.IO) { if (!Levels.ready) Levels.preload(ctx.applicationContext) }
        progress.animateTo(1f, tween(450))
        delay(250)
        Nav.resetTo(if (Store.settings.onboarded) Route.Home() else Route.Onboarding)
        Nav.pendingTest?.let { Nav.push(it); Nav.pendingTest = null }
    }
    NightSky {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.offset(x = ((1f - lumoIn.value) * -220).dp, y = ((1f - lumoIn.value) * 120).dp)) { Lumo(size = 150.dp, mood = 1) }
            Spacer(Modifier.height(8.dp))
            LiquidTitle(stringResource(R.string.title_main), title.value)
            Text(stringResource(R.string.title_sub), style = titleStyle(22.sp).copy(color = LColors.Gold), modifier = Modifier.alpha(title.value))
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.tagline), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.alpha(title.value))
            Spacer(Modifier.height(48.dp))
            FlaskProgress(progress.value)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.loading), style = bodyStyle(13.sp, LColors.TextDim))
        }
    }
}

/** Title whose letters fill with colored "liquid". */
@Composable
fun LiquidTitle(text: String, fill: Float) {
    val wave by rememberInfiniteTransition(label = "lt").animateFloat(0f, 6.28f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "w")
    val brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.95f),
        (1f - fill).coerceIn(0f, 1f) * 0.9f to Color(0xFFFFF3D6),
        ((1f - fill) * 0.9f + 0.02f + 0.02f * sin(wave)).coerceIn(0f, 1f) to LColors.Gold,
        1f to Color(0xFFFF8C1A),
    )
    Text(text, style = titleStyle(46.sp).copy(brush = brush))
}

@Composable
fun FlaskProgress(v: Float) {
    Canvas(Modifier.width(220.dp).height(26.dp)) {
        val r = size.height / 2
        drawRoundRect(Color(0x55000000), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        drawRoundRect(Brush.horizontalGradient(listOf(LColors.Teal, LColors.Purple, LColors.Magenta, LColors.Gold)),
            size = Size(size.width * v.coerceIn(0.02f, 1f), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        drawRoundRect(Color.White.copy(alpha = 0.25f), topLeft = Offset(r * 0.6f, size.height * 0.18f), size = Size((size.width * v - r * 1.2f).coerceAtLeast(0f), size.height * 0.22f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        drawRoundRect(Color.White.copy(alpha = 0.6f), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
    }
}

// ---------------------------------------------------------------- Onboarding (no skip)
@Composable
fun OnboardingScreen() {
    val pager = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Audio.playMusic(Track.MENU); com.ngstudio.lumosort.data.Telemetry.tutorialBegin() }
    val titles = listOf(R.string.ob1_t, R.string.ob2_t, R.string.ob3_t, R.string.ob4_t)
    val bodies = listOf(R.string.ob1_b, R.string.ob2_b, R.string.ob3_b, R.string.ob4_b)
    NightSky {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) { OnboardingArt(page) }
                    Spacer(Modifier.height(18.dp))
                    Text(stringResource(titles[page]), style = titleStyle(32.sp))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(bodies[page]), style = bodyStyle(17.sp, LColors.Cream).copy(textAlign = TextAlign.Center))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until 4) Box(Modifier.size(if (i == pager.currentPage) 26.dp else 10.dp, 10.dp).background(if (i == pager.currentPage) LColors.Gold else Color.White.copy(alpha = 0.3f), RoundedCornerShape(5.dp)))
            }
            Spacer(Modifier.height(22.dp))
            val last = pager.currentPage == 3
            CandyButton(
                stringResource(if (last) R.string.lets_play else R.string.next),
                Modifier.padding(horizontal = 40.dp).fillMaxWidth(),
                icon = if (last) Icon.PLAY else Icon.NEXT,
            ) {
                if (last) { Store.settings.setOnboarded(); com.ngstudio.lumosort.data.Telemetry.tutorialComplete(); Nav.resetTo(Route.Home()) }
                else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun OnboardingArt(page: Int) {
    val t by rememberInfiniteTransition(label = "ob").animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "t")
    when (page) {
        0 -> Lumo(size = 240.dp, mood = 1)
        else -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).border(2.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(28.dp))) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                drawIntoCanvas { cv ->
                    val c = cv.nativeCanvas
                    when (page) {
                        1 -> MiniScenes.water(c, w, h, t, density)
                        2 -> {
                            c.save(); c.clipRect(0f, 0f, w, h * 0.5f); MiniScenes.birds(c, w, h * 0.5f, t, density); c.restore()
                            c.save(); c.translate(0f, h * 0.5f); c.clipRect(0f, 0f, w, h * 0.5f); MiniScenes.nuts(c, w, h * 0.5f, t + 0.8f, density); c.restore()
                        }
                        else -> MiniScenes.ropes(c, w, h, t, density)
                    }
                }
                if (page == 2) drawLine(Color.White.copy(alpha = 0.5f), androidx.compose.ui.geometry.Offset(0f, h * 0.5f), androidx.compose.ui.geometry.Offset(w, h * 0.5f), 2.dp.toPx())
            }
        }
    }
}

/** Small animated illustrations shared by onboarding and the home cards. */
object MiniArt {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val path = android.graphics.Path()
    private val rect = android.graphics.RectF()

    fun tube(c: android.graphics.Canvas, x: Float, y: Float, tw: Float, th: Float, colors: IntArray, fillUnits: Float, ang: Float = 0f) {
        c.save(); c.translate(x, y); c.rotate(ang)
        rect.set(-tw / 2, 0f, tw / 2, th)
        path.rewind(); path.addRoundRect(rect, floatArrayOf(4f, 4f, 4f, 4f, tw / 2, tw / 2, tw / 2, tw / 2), android.graphics.Path.Direction.CW)
        p.style = android.graphics.Paint.Style.FILL; p.color = 0x22FFFFFF
        c.drawPath(path, p)
        c.save(); c.clipPath(path)
        val uh = th * 0.85f / 4
        var acc = 0f
        for ((k, col) in colors.withIndex()) {
            val units = if (k == colors.size - 1) fillUnits - k else 1f
            if (units <= 0) break
            p.color = col
            c.drawRect(-tw, th - (acc + units) * uh, tw, th - acc * uh, p)
            acc += units
        }
        c.restore()
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = tw * 0.07f; p.color = 0xCCFFFFFF.toInt()
        c.drawPath(path, p)
        p.style = android.graphics.Paint.Style.FILL
        c.restore()
    }

    fun pour(c: android.graphics.Canvas, w: Float, h: Float, t: Float) {
        val cycle = (t * 0.45f) % 1f
        val tilt = when { cycle < 0.25f -> cycle / 0.25f; cycle < 0.6f -> 1f; cycle < 0.8f -> 1f - (cycle - 0.6f) / 0.2f; else -> 0f }
        val pourK = ((cycle - 0.25f) / 0.35f).coerceIn(0f, 1f)
        val tw = w * 0.16f; val th = h * 0.5f
        tube(c, w * 0.62f, h * 0.38f, tw, th, intArrayOf(Palette.of(1), Palette.of(1), Palette.of(0)), 3f + pourK)
        tube(c, w * 0.3f, h * 0.22f, tw, th, intArrayOf(Palette.of(4), Palette.of(0)), 2f - pourK, 70f * tilt)
        if (pourK > 0f && pourK < 1f) {
            p.color = Palette.of(0); p.strokeWidth = tw * 0.14f; p.style = android.graphics.Paint.Style.STROKE
            c.drawLine(w * 0.5f, h * 0.27f, w * 0.6f, h * 0.55f, p); p.style = android.graphics.Paint.Style.FILL
        }
    }

    fun birdsAndNuts(c: android.graphics.Canvas, w: Float, h: Float, t: Float) {
        p.color = 0xFF7A5232.toInt()
        c.drawRoundRect(0f, h * 0.4f, w * 0.75f, h * 0.43f, 8f, 8f, p)
        for (k in 0 until 3) {
            val hop = if (k == 2) kotlin.math.abs(sin(t * 3f)) * h * 0.06f else 0f
            BirdPainter.draw(c, w * (0.12f + k * 0.2f), h * 0.4f - hop, w * 0.2f, 4, true, if (k == 2) 0.3f else 0f, 1f)
        }
        // bolt with nuts
        p.color = 0xFFC9D2DC.toInt(); c.drawRoundRect(w * 0.76f, h * 0.48f, w * 0.8f, h * 0.92f, 6f, 6f, p)
        for (k in 0 until 3) NutPainter.draw(c, w * 0.78f, h * (0.84f - k * 0.09f), w * 0.22f, 2, if (k == 2) t * 120f else 0f, 0, false, false)
        // the rod shows above the top nut and inside its hole, so the nuts read as threaded on
        val nw = w * 0.22f; val holeY = h * (0.84f - 2 * 0.09f)
        val clip = android.graphics.Path().apply {
            addRect(w * 0.7f, h * 0.4f, w * 0.86f, holeY, android.graphics.Path.Direction.CW)
            addOval(w * 0.78f - nw * 0.19f, holeY - nw * 0.09f, w * 0.78f + nw * 0.19f, holeY + nw * 0.09f, android.graphics.Path.Direction.CW)
        }
        c.save(); c.clipPath(clip)
        p.color = 0xFFC9D2DC.toInt(); c.drawRoundRect(w * 0.76f, h * 0.48f, w * 0.8f, h * 0.92f, 6f, 6f, p)
        c.restore()
    }

    fun ropes(c: android.graphics.Canvas, w: Float, h: Float, t: Float) {
        val k = (sin(t * 1.2f) * 0.5f + 0.5f)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeCap = android.graphics.Paint.Cap.ROUND; p.strokeWidth = w * 0.05f
        p.color = Palette.of(1); c.drawLine(w * 0.2f, h * 0.25f, w * 0.8f, h * (0.75f - 0.5f * k), p)
        p.color = Palette.of(5); c.drawLine(w * 0.2f, h * 0.75f, w * 0.8f, h * 0.25f + h * 0.5f * k * 0f, p)
        p.color = Palette.of(3); c.drawLine(w * 0.35f, h * 0.15f, w * 0.65f, h * 0.85f, p)
        p.style = android.graphics.Paint.Style.FILL
        for ((x, y) in listOf(0.2f to 0.25f, 0.8f to (0.75f - 0.5f * k), 0.2f to 0.75f, 0.8f to 0.25f, 0.35f to 0.15f, 0.65f to 0.85f)) {
            p.color = 0xFFD9A54A.toInt(); c.drawCircle(w * x, h * y, w * 0.045f, p)
            p.color = 0xFFFFFFFF.toInt(); c.drawCircle(w * x - w * 0.012f, h * y - w * 0.012f, w * 0.012f, p)
        }
    }
}

// ---------------------------------------------------------------- Settings
@Composable
fun SettingsScreen() {
    val s = Store.settings
    var confirmReset by remember { mutableIntStateOf(0) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var reminderDenied by remember { mutableStateOf(false) }
    var askingForReminder by remember { mutableStateOf(false) }
    val askNotify = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (askingForReminder) { s.setReminder(granted); com.ngstudio.lumosort.data.Reminder.sync(ctx); com.ngstudio.lumosort.data.Telemetry.reminder(granted, "settings") }
        reminderDenied = !granted; askingForReminder = false
    }
    NightSky {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            ScreenHeader(stringResource(R.string.settings)) { Nav.pop() }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                SettingsCard {
                    ToggleRow(Icon.MUSIC, stringResource(R.string.music), s.music) { s.setMusic(it); Audio.refreshMusic() }
                    if (s.music) {
                        var vol by remember { mutableFloatStateOf(s.musicVolume) }
                        Slider(vol, { vol = it; s.setMusicVolume(it); Audio.refreshMusic() }, Modifier.padding(start = 48.dp),
                            colors = SliderDefaults.colors(thumbColor = LColors.Gold, activeTrackColor = LColors.Gold, inactiveTrackColor = Color.White.copy(alpha = 0.2f)))
                    }
                    ToggleRow(Icon.SOUND, stringResource(R.string.sound_effects), s.sfx) { s.setSfx(it) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RowIcon(Icon.VIBRATE)
                        Text(stringResource(R.string.haptics), style = bodyStyle(17.sp), modifier = Modifier.weight(1f))
                        Segmented(listOf(stringResource(R.string.off), stringResource(R.string.light), stringResource(R.string.strong)), s.haptics) { s.setHaptics(it); com.ngstudio.lumosort.audio.Haptics.click() /* preview the new strength */ }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SettingsCard {
                    ToggleRow(Icon.EYE, stringResource(R.string.color_blind), s.colorBlind, stringResource(R.string.color_blind_sub)) { s.setColorBlind(it) }
                    ToggleRow(Icon.MOTION, stringResource(R.string.reduced_motion), s.reducedMotion) { s.setReducedMotion(it) }
                    ToggleRow(Icon.INFO, stringResource(R.string.show_crossings), s.showCrossings) { s.setShowCrossings(it) }
                    ToggleRow(Icon.HAND, stringResource(R.string.left_handed), s.leftHanded) { s.setLeftHanded(it) }
                }
                Spacer(Modifier.height(14.dp))
                SettingsCard {
                    ToggleRow(Icon.CALENDAR, stringResource(R.string.daily_reminder), s.reminder, stringResource(R.string.daily_reminder_sub)) { on ->
                        reminderDenied = false
                        if (on && com.ngstudio.lumosort.data.Reminder.needsPermission(ctx) && android.os.Build.VERSION.SDK_INT >= 33) {
                            askingForReminder = true
                            askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else { s.setReminder(on); com.ngstudio.lumosort.data.Reminder.sync(ctx); com.ngstudio.lumosort.data.Telemetry.reminder(on, "settings") }
                    }
                    if (reminderDenied) Text(stringResource(R.string.reminder_denied), style = bodyStyle(12.sp, LColors.Coral), modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                    ToggleRow(Icon.GIFT, stringResource(R.string.push_news), s.pushNews, stringResource(R.string.push_news_sub)) { on ->
                        s.setPushNews(on); com.ngstudio.lumosort.data.Push.syncTopics()
                        if (on && com.ngstudio.lumosort.data.Reminder.needsPermission(ctx) && android.os.Build.VERSION.SDK_INT >= 33) askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    ToggleRow(Icon.SHIELD, stringResource(R.string.share_data), s.shareData, stringResource(R.string.share_data_sub)) { on ->
                        s.setShareData(on); com.ngstudio.lumosort.data.Telemetry.applyConsent()
                    }
                }
                Spacer(Modifier.height(14.dp))
                SettingsCard {
                    LinkRow(Icon.DOC, stringResource(R.string.terms)) { Nav.push(Route.Legal("terms")) }
                    LinkRow(Icon.SHIELD, stringResource(R.string.privacy)) { Nav.push(Route.Legal("privacy")) }
                    LinkRow(Icon.RESTART, stringResource(R.string.reset_progress)) { confirmReset = 1 }
                }
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.version_line, BuildConfig.VERSION_NAME), style = bodyStyle(13.sp, LColors.TextDim), modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(24.dp))
            }
        }
        if (confirmReset > 0) Scrim(onDismiss = { confirmReset = 0 }) {
            PopIn {
                Panel(Modifier.padding(28.dp), glow = LColors.Coral) {
                    Text(stringResource(if (confirmReset == 1) R.string.reset_q1 else R.string.reset_q2), style = titleStyle(22.sp))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.reset_body), style = bodyStyle(15.sp, LColors.Cream).copy(textAlign = TextAlign.Center))
                    Spacer(Modifier.height(16.dp))
                    CandyButton(stringResource(R.string.reset), Modifier.width(220.dp), color = LColors.Coral, textColor = Color.White) {
                        if (confirmReset == 1) confirmReset = 2 else { Store.resetAll(); confirmReset = 0; Nav.resetTo(Route.Home()) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.cancel), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.padding(6.dp).clickableNoRipple { Audio.play(Sfx.BACK); confirmReset = 0 })
                }
            }
        }
    }
}

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icon.BACK, size = 46.dp, onClick = onBack)
        Text(title, style = titleStyle(26.sp), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(54.dp))
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color(0x55120728), RoundedCornerShape(24.dp))
            .border(1.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
    ) { content() }
}

@Composable
private fun RowIcon(icon: Icon) {
    Box(Modifier.size(36.dp).background(LColors.Purple.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) { GameIcon(icon, Modifier.size(20.dp)) }
    Spacer(Modifier.width(12.dp))
}

@Composable
private fun ToggleRow(icon: Icon, label: String, value: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickableNoRipple { Audio.play(Sfx.TOGGLE); onChange(!value) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(label, style = bodyStyle(17.sp))
            if (sub != null) Text(sub, style = bodyStyle(12.sp, LColors.TextDim))
        }
        Switch(value)
    }
}

@Composable
private fun Switch(on: Boolean) {
    val x = remember { Animatable(if (on) 1f else 0f) }
    LaunchedEffect(on) { x.animateTo(if (on) 1f else 0f, tween(180)) }
    Box(Modifier.size(54.dp, 30.dp).background(if (on) LColors.Teal else Color(0xFF4A4266), RoundedCornerShape(15.dp)).padding(3.dp)) {
        Box(Modifier.offset(x = (24 * x.value).dp).size(24.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun LinkRow(icon: Icon, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickableNoRipple(onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Text(label, style = bodyStyle(17.sp), modifier = Modifier.weight(1f))
        GameIcon(Icon.NEXT, Modifier.size(16.dp), LColors.TextDim)
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.background(Color(0x55000000), RoundedCornerShape(14.dp)).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            Box(
                Modifier.background(if (i == selected) LColors.Gold else Color.Transparent, RoundedCornerShape(11.dp))
                    .clickableNoRipple { if (i != selected) { Audio.play(Sfx.TOGGLE); onSelect(i) } }.padding(horizontal = 10.dp, vertical = 6.dp),
            ) { Text(o, style = bodyStyle(13.sp, if (i == selected) LColors.Ink else Color.White)) }
        }
    }
}

// ---------------------------------------------------------------- Legal (website first, bundled copy as fallback)
/** The hosted website; the same pages are bundled in assets/legal for when it can't be reached. */
private const val LEGAL_SITE = "https://game-lumosortcolorsortpuzzle.web.app/"
private const val LEGAL_ASSETS = "file:///android_asset/legal/"
/** How long the website may take before the bundled copy is shown instead. */
private const val LEGAL_TIMEOUT_MS = 8000L

private fun isOnline(ctx: android.content.Context): Boolean = runCatching {
    val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(false)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LegalScreen(page: String) {
    val file = if (page == "terms") "terms_conditions.html" else "privacy_policy.html"
    var loading by remember { mutableStateOf(true) }
    NightSky {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            ScreenHeader(stringResource(if (page == "terms") R.string.terms else R.string.privacy)) { Nav.pop() }
            Box(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp).background(LColors.Night, RoundedCornerShape(22.dp)).border(1.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            settings.javaScriptEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            var local = false
                            fun showLocal(v: WebView) {
                                if (local) return
                                local = true
                                v.stopLoading()
                                v.loadUrl(LEGAL_ASSETS + file)
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val url = request.url
                                    // pages of the website itself (and the bundled copy) open here; anything else (mail, phone, Play) outside
                                    if (url.scheme == "file" || url.toString().startsWith(LEGAL_SITE)) return false
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    return true
                                }
                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                                    if (request.isForMainFrame) showLocal(view)
                                }
                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: android.webkit.WebResourceResponse) {
                                    if (request.isForMainFrame && response.statusCode >= 400) showLocal(view)
                                }
                                override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
                                    handler.cancel()
                                    showLocal(view)
                                }
                                override fun onPageFinished(view: WebView, url: String) {
                                    if (local || url.startsWith(LEGAL_SITE)) loading = false
                                }
                            }
                            if (isOnline(ctx)) {
                                loadUrl(LEGAL_SITE + file)
                                // a slow or stuck connection: show the bundled copy instead of waiting
                                postDelayed({ if (loading && !local) showLocal(this) }, LEGAL_TIMEOUT_MS)
                            } else showLocal(this)
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                )
                if (loading) Text(stringResource(R.string.loading), style = bodyStyle(14.sp, LColors.TextDim), modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

// ---------------------------------------------------------------- Simulated rewarded ad (debug builds only)
@Composable
fun FakeAdOverlay(onFinished: () -> Unit) {
    var left by remember { mutableIntStateOf(3) }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        Audio.setDuck(true)
        while (left > 0) { delay(1000); left-- }
        done = true
        Audio.play(Sfx.UNLOCK)
    }
    Box(Modifier.fillMaxSize().background(Color(0xF00A0418)).clickableNoRipple {}, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.ad_placeholder), style = bodyStyle(14.sp, LColors.TextDim))
            Spacer(Modifier.height(20.dp))
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(120.dp)) {
                    drawCircle(Color.White.copy(alpha = 0.15f), style = androidx.compose.ui.graphics.drawscope.Stroke(10.dp.toPx()))
                    drawArc(LColors.Gold, -90f, 360f * (3 - left) / 3f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(10.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                }
                Text(if (done) "✓" else "$left", style = titleStyle(44.sp))
            }
            Spacer(Modifier.height(20.dp))
            Text(stringResource(if (done) R.string.reward_granted else R.string.reward_in_progress), style = titleStyle(20.sp))
            Spacer(Modifier.height(20.dp))
            if (done) CandyButton(stringResource(R.string.collect), Modifier.width(200.dp)) { Audio.setDuck(false); onFinished() }
        }
    }
}

@Suppress("unused") private val unusedScale = Modifier.scale(1f)
