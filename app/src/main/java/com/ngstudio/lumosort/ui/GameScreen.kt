package com.ngstudio.lumosort.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import com.ngstudio.core.LEVELS_PER_WORLD
import com.ngstudio.core.World
import com.ngstudio.lumosort.BuildConfig
import com.ngstudio.lumosort.R
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.audio.Track
import com.ngstudio.lumosort.data.Economy
import com.ngstudio.lumosort.data.Store
import com.ngstudio.lumosort.engine.GameView
import com.ngstudio.lumosort.worlds.GameController
import com.ngstudio.lumosort.worlds.Mechanic
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private enum class Buy { UNDO, HINT, SLOT }

@Composable
fun GameScreen(route: Route.Game) {
    val ctl = remember(route) {
        val t0 = System.nanoTime()
        GameController(route.world, route.level, route.daily).also { if (GameView.PERF) android.util.Log.i("LumoPerf", "controller init ${(System.nanoTime() - t0) / 1_000_000}ms") }
    }
    val density = LocalDensity.current
    val topPx = with(density) { WindowInsets.statusBars.getTop(this) + 128.dp.toPx() }
    val botPx = with(density) { WindowInsets.navigationBars.getBottom(this) + 112.dp.toPx() }
    var paused by remember { mutableStateOf(false) }
    var buy by remember { mutableStateOf<Buy?>(null) }
    var showAd by remember { mutableStateOf<(() -> Unit)?>(null) }
    var intro by remember { mutableStateOf(ctl.mechanics.firstOrNull { !Store.flags.seen(it.key) }) }
    var novaBanner by remember { mutableStateOf(ctl.nova) }
    var gameView by remember { mutableStateOf<GameView?>(null) }

    DisposableEffect(ctl) { onDispose { ctl.dispose() } }
    LaunchedEffect(route) {
        val t0 = System.nanoTime()
        Audio.playMusic(Track.of(route.world))
        if (GameView.PERF) android.util.Log.i("LumoPerf", "music ${(System.nanoTime() - t0) / 1_000_000}ms")
        Audio.play(Sfx.LEVEL_START, 0.7f)
        Store.flags.setLastWorld(route.world)
    }
    LaunchedEffect(ctl) {
        while (true) { delay(10_000); if (!paused) Store.stats.addTime(10) }
    }
    LaunchedEffect(ctl, intro) {
        if (intro == null && route.level <= 3 && !route.daily) { delay(2600); ctl.tutorialNudge() }
    }
    LaunchedEffect(novaBanner) { if (novaBanner) { delay(2200); novaBanner = false } }
    LaunchedEffect(ctl) {
        if (BuildConfig.DEBUG && Nav.autoplay && Nav.autoplayRoute == route) {
            android.util.Log.i("LumoQA", "AUTOPLAY ON ${route.world.id} ${route.level}")
            ctl.autoplay = true
            intro?.let { Store.flags.markSeen(it.key) }; intro = null; novaBanner = false
            delay(1200); ctl.autoStep()
        }
    }
    LaunchedEffect(paused, intro, buy) {
        if (paused || intro != null || buy != null) gameView?.pause() else gameView?.resume()
    }

    BackHandler {
        when {
            showAd != null -> {}
            buy != null -> buy = null
            intro != null -> {}
            ctl.showWin -> Nav.backToMap(route.world)
            else -> paused = !paused
        }
    }

    Box(Modifier.fillMaxSize().background(LColors.NightDeep)) {
        AndroidView(
            factory = { ctx ->
                GameView(ctx).also { gv ->
                    ctl.scene.dp = density.density
                    ctl.scene.topInset = topPx
                    ctl.scene.bottomInset = botPx
                    gv.scene = ctl.scene
                    gameView = gv
                }
            },
            // own layer: the game canvas redraws every frame, the HUD around it must not be re-recorded with it
            modifier = Modifier.fillMaxSize().graphicsLayer(),
        )

        // soft scrim so the HUD stays readable on bright scenery
        Box(Modifier.fillMaxWidth().height(with(density) { (WindowInsets.statusBars.getTop(this) + 0).toDp() } + 150.dp)
            .background(Brush.verticalGradient(listOf(Color(0x8C0A0418), Color(0x400A0418), Color.Transparent))))

        TopHud(ctl, route, onPause = { paused = true }, onRestart = { com.ngstudio.lumosort.data.Telemetry.levelRestart(route.world, route.level, ctl.moves); Nav.replaceTop(route.copy(nonce = System.nanoTime())) })

        if (route.level <= 3 && !route.daily && ctl.moves == 0) TutorialBanner(route.world, route.level)

        AnimatedVisibility(ctl.snipMode, Modifier.align(Alignment.TopCenter).padding(top = 150.dp), enter = fadeIn(), exit = fadeOut()) {
            Banner(stringResource(R.string.snip_banner))
        }

        BottomHud(ctl, Modifier.align(Alignment.BottomCenter)) { buy = it }

        AnimatedVisibility(ctl.deadEnd && !ctl.won, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 118.dp),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            DeadEndCard(onRewind = { ctl.rewindToSafety() }, onRestart = { com.ngstudio.lumosort.data.Telemetry.levelRestart(route.world, route.level, ctl.moves); Nav.replaceTop(route.copy(nonce = System.nanoTime())) })
        }

        AnimatedVisibility(novaBanner, Modifier.align(Alignment.Center), enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut()) {
            NovaBanner()
        }

        intro?.let { m ->
            MechanicCard(m) {
                Store.flags.markSeen(m.key)
                intro = ctl.mechanics.firstOrNull { !Store.flags.seen(it.key) }
            }
        }

        if (paused) PauseDialog(
            onResume = { paused = false },
            onRestart = { com.ngstudio.lumosort.data.Telemetry.levelRestart(route.world, route.level, ctl.moves); Nav.replaceTop(route.copy(nonce = System.nanoTime())) },
            onMap = { if (route.daily) Nav.backHome(1) else Nav.backToMap(route.world) },
            onSettingsChanged = { ctl.applySettings(); Audio.refreshMusic() },
        )

        buy?.let { b -> BuyDialog(b, ctl, onClose = { buy = null }, onWatchAd = { reward -> showAd = { reward(); buy = null } }) }

        if (ctl.showWin) WinPanel(ctl, route)

        showAd?.let { done -> FakeAdOverlay(onFinished = { done(); showAd = null }) }
    }
}

@Composable
private fun TopHud(ctl: GameController, route: Route.Game, onPause: () -> Unit, onRestart: () -> Unit) {
    Column(Modifier.graphicsLayer().fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icon.PAUSE, size = 48.dp, color = LColors.Purple, onClick = onPause)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(worldName(route.world).uppercase(), style = bodyStyle(12.sp, LColors.Cream.copy(alpha = 0.85f)))
                val title = if (route.daily) stringResource(R.string.daily_challenge) else stringResource(R.string.level_n, route.level)
                Text(title, style = titleStyle(26.sp))
                if (!route.daily) ConstellationDots(route.level)
            }
            RoundButton(Icon.RESTART, size = 48.dp, color = LColors.Teal, onClick = onRestart)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            MovesPill(ctl)
        }
    }
}

/** Own composable (restart scope) and own layer: only this pill recomposes / redraws when a move is made. */
@Composable
private fun MovesPill(ctl: GameController) {
    Row(
        Modifier.graphicsLayer().background(Color(0x77000000), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // stable width: a changing count doesn't resize the pill, so the rest of the HUD isn't re-laid out
        Text(stringResource(R.string.moves_n, ctl.moves), style = titleStyle(15.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.widthIn(min = 96.dp))
        Spacer(Modifier.width(10.dp))
        StarRow(ctl.starsForMoves(ctl.moves), size = 18.dp)
    }
}

@Composable
private fun ConstellationDots(level: Int) {
    val pos = (level - 1) % 10
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 10) {
            val c = when { i < pos -> LColors.Gold; i == pos -> Color.White; else -> Color.White.copy(alpha = 0.25f) }
            if (i == 9) GameIcon(Icon.STAR, Modifier.size(12.dp), if (pos == 9) LColors.Gold else c)
            else Box(Modifier.size(if (i == pos) 8.dp else 6.dp).background(c, CircleShape))
        }
    }
}

@Composable
private fun BottomHud(ctl: GameController, modifier: Modifier, onNeedBuy: (Buy) -> Unit) {
    val eco = Store.economy
    val left = Store.settings.leftHanded
    val undoBadge = if (ctl.freeUndos > 0) "${ctl.freeUndos}" else "${eco.undos}"
    val hintBadge = if (ctl.hintFree) stringResource(R.string.free) else "${eco.hints}"
    val slotBadge = "${eco.slots}"
    val isRope = ctl.world == World.ROPE
    val items = listOf(
        Triple(Icon.UNDO, stringResource(R.string.undo), undoBadge) to { if (!ctl.undo()) onNeedBuy(Buy.UNDO) },
        Triple(Icon.HINT, stringResource(R.string.hint), hintBadge) to { if (!ctl.hint()) onNeedBuy(Buy.HINT) },
        Triple(if (isRope) Icon.SCISSORS else Icon.PLUS, stringResource(when (ctl.world) { World.ROPE -> R.string.snip; World.REEF -> R.string.extra_tray; else -> R.string.extra }), slotBadge) to { if (!ctl.useSlot()) onNeedBuy(Buy.SLOT) },
    ).let { if (left) it.reversed() else it }
    Row(
        modifier.graphicsLayer().fillMaxWidth().navigationBarsPadding()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
            .padding(top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        items.forEachIndexed { idx, (meta, action) ->
            val (icon, label, badge) = meta
            val color = when (icon) { Icon.UNDO -> LColors.Sky; Icon.HINT -> LColors.Gold; else -> LColors.Coral }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val busy = icon == Icon.HINT && ctl.hintBusy
                val active = busy || (icon == Icon.SCISSORS && ctl.snipMode)
                // the pulse animation only runs while the button is busy / armed (no per-frame work otherwise)
                val pulseMod = if (active) {
                    val pulse = rememberInfiniteTransition(label = "b$idx").animateFloat(0.9f, 1.1f, infiniteRepeatable(tween(500, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "p")
                    Modifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }
                } else Modifier
                Box(pulseMod) {
                    val empty = badge == "0"
                    RoundButton(icon, size = 60.dp, color = color, badge = if (empty) "+" else badge, badgeColor = if (empty) LColors.GoldDark else LColors.Coral, onClick = action)
                }
                Text(label, style = bodyStyle(12.sp, Color.White, androidx.compose.ui.text.font.FontWeight.ExtraBold))
            }
        }
    }
}

@Composable
private fun Banner(text: String) {
    Box(
        Modifier.padding(horizontal = 24.dp).background(Color(0xCC2A1458), RoundedCornerShape(20.dp))
            .border(1.5.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
    ) { Text(text, style = bodyStyle(15.sp).copy(textAlign = TextAlign.Center)) }
}

@Composable
private fun TutorialBanner(world: World, level: Int) {
    val text = when (world) {
        World.WATER -> if (level == 1) R.string.tut_water_1 else R.string.tut_water_2
        World.BIRD -> if (level == 1) R.string.tut_bird_1 else R.string.tut_bird_2
        World.NUT -> if (level == 1) R.string.tut_nut_1 else R.string.tut_nut_2
        World.ROPE -> if (level == 1) R.string.tut_rope_1 else R.string.tut_rope_2
        World.LOOP -> if (level == 1) R.string.tut_loop_1 else R.string.tut_loop_2
        World.GOODS -> if (level == 1) R.string.tut_goods_1 else R.string.tut_goods_2
        World.REEF -> if (level == 1) R.string.tut_reef_1 else R.string.tut_reef_2
    }
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 128.dp), contentAlignment = Alignment.TopCenter) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Lumo(size = 52.dp, mood = 1)
            Banner(stringResource(text))
        }
    }
}

@Composable
private fun NovaBanner() {
    val s = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { s.animateTo(1f, spring(0.45f, 300f)); Audio.play(Sfx.POPUP) }
    Column(
        Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value }.background(Brush.horizontalGradient(listOf(Color(0xCC8E5CFF), Color(0xEEB3368C), Color(0xCC8E5CFF))), RoundedCornerShape(26.dp))
            .border(2.dp, LColors.Gold, RoundedCornerShape(26.dp)).padding(horizontal = 30.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GameIcon(Icon.STAR, Modifier.size(26.dp), LColors.Gold); Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.nova_level), style = titleStyle(30.sp, LColors.Gold))
            Spacer(Modifier.width(8.dp)); GameIcon(Icon.STAR, Modifier.size(26.dp), LColors.Gold)
        }
        Text(stringResource(R.string.nova_sub), style = bodyStyle(14.sp))
    }
}

@Composable
private fun DeadEndCard(onRewind: () -> Unit, onRestart: () -> Unit) {
    Panel(Modifier.padding(horizontal = 18.dp), glow = LColors.Coral) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Lumo(size = 56.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.dead_end_title), style = titleStyle(18.sp).copy(textAlign = TextAlign.Start))
                Text(stringResource(R.string.dead_end_body), style = bodyStyle(13.sp, LColors.TextDim))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CandyButton(stringResource(R.string.rewind), Modifier.weight(1f), color = LColors.Gold, height = 46.dp, fontSize = 17.sp, icon = Icon.UNDO, onClick = onRewind)
            CandyButton(stringResource(R.string.restart), Modifier.weight(1f), color = LColors.Teal, height = 46.dp, fontSize = 17.sp, icon = Icon.RESTART, onClick = onRestart)
        }
    }
}

@Composable
private fun MechanicCard(m: Mechanic, onDone: () -> Unit) {
    val (title, body) = when (m) {
        Mechanic.MYSTERY -> R.string.m_mystery_t to R.string.m_mystery_b
        Mechanic.ICE -> R.string.m_ice_t to R.string.m_ice_b
        Mechanic.PADLOCK -> R.string.m_padlock_t to R.string.m_padlock_b
        Mechanic.SLEEPY -> R.string.m_sleepy_t to R.string.m_sleepy_b
        Mechanic.VINES -> R.string.m_vines_t to R.string.m_vines_b
        Mechanic.TALL -> R.string.m_tall_t to R.string.m_tall_b
        Mechanic.FIXED -> R.string.m_fixed_t to R.string.m_fixed_b
        Mechanic.THREE -> R.string.m_three_t to R.string.m_three_b
        Mechanic.SHORT -> R.string.m_short_t to R.string.m_short_b
        Mechanic.ROCKS -> R.string.m_rocks_t to R.string.m_rocks_b
        Mechanic.SEALED -> R.string.m_sealed_t to R.string.m_sealed_b
        Mechanic.STOCK -> R.string.m_stock_t to R.string.m_stock_b
        Mechanic.CUBBY -> R.string.m_cubby_t to R.string.m_cubby_b
        Mechanic.DEEP -> R.string.m_deep_t to R.string.m_deep_b
        Mechanic.TRAY -> R.string.m_tray_t to R.string.m_tray_b
    }
    LaunchedEffect(m) { Audio.play(Sfx.POPUP) }
    Scrim {
        PopIn {
            Panel(Modifier.padding(28.dp), glow = LColors.Teal) {
                Text(stringResource(R.string.new_mechanic), style = bodyStyle(13.sp, LColors.Gold))
                Spacer(Modifier.height(6.dp))
                Lumo(size = 84.dp, mood = 1)
                Text(stringResource(title), style = titleStyle(26.sp))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(body), style = bodyStyle(16.sp).copy(textAlign = TextAlign.Center))
                Spacer(Modifier.height(18.dp))
                CandyButton(stringResource(R.string.got_it), Modifier.fillMaxWidth(), onClick = onDone)
            }
        }
    }
}

@Composable
private fun PauseDialog(onResume: () -> Unit, onRestart: () -> Unit, onMap: () -> Unit, onSettingsChanged: () -> Unit) {
    val s = Store.settings
    LaunchedEffect(Unit) { Audio.play(Sfx.POPUP) }
    Scrim(onDismiss = onResume) {
        PopIn {
            Panel(Modifier.padding(30.dp)) {
                Text(stringResource(R.string.paused), style = titleStyle(32.sp))
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ToggleRound(Icon.MUSIC, s.music) { s.setMusic(!s.music); onSettingsChanged() }
                    ToggleRound(Icon.SOUND, s.sfx) { s.setSfx(!s.sfx) }
                    ToggleRound(Icon.VIBRATE, s.haptics > 0) { s.setHaptics(if (s.haptics > 0) 0 else 1) }
                    ToggleRound(Icon.EYE, s.colorBlind) { s.setColorBlind(!s.colorBlind); onSettingsChanged() }
                }
                Spacer(Modifier.height(18.dp))
                CandyButton(stringResource(R.string.resume), Modifier.width(230.dp), icon = Icon.PLAY, onClick = onResume)
                Spacer(Modifier.height(10.dp))
                CandyButton(stringResource(R.string.restart), Modifier.width(230.dp), color = LColors.Teal, icon = Icon.RESTART, onClick = onRestart)
                Spacer(Modifier.height(10.dp))
                CandyButton(stringResource(R.string.level_map), Modifier.width(230.dp), color = LColors.Purple, textColor = Color.White, icon = Icon.MAP, onClick = onMap)
            }
        }
    }
}

@Composable
fun ToggleRound(icon: Icon, on: Boolean, onClick: () -> Unit) {
    Box {
        RoundButton(icon, size = 50.dp, color = if (on) LColors.Teal else Color(0xFF5E5878), onClick = { Audio.play(Sfx.TOGGLE); onClick() })
        if (!on) Canvas(Modifier.size(58.dp)) {
            drawLine(LColors.Coral, Offset(size.width * 0.25f, size.height * 0.25f), Offset(size.width * 0.75f, size.height * 0.75f), 4.dp.toPx())
        }
    }
}

@Composable
private fun BuyDialog(b: Buy, ctl: GameController, onClose: () -> Unit, onWatchAd: ((() -> Unit)) -> Unit) {
    val owned = when (b) { Buy.UNDO -> Store.economy.undos; Buy.HINT -> Store.economy.hints; Buy.SLOT -> Store.economy.slots }
    val (title, price, icon) = when (b) {
        Buy.UNDO -> Triple(stringResource(R.string.buy_undo), Economy.PRICE_UNDO_PACK, Icon.UNDO)
        Buy.HINT -> Triple(stringResource(R.string.buy_hint), Economy.PRICE_HINT, Icon.HINT)
        Buy.SLOT -> Triple(stringResource(if (ctl.world == World.ROPE) R.string.buy_snip else R.string.buy_slot), Economy.PRICE_SLOT, if (ctl.world == World.ROPE) Icon.SCISSORS else Icon.PLUS)
    }
    var notEnough by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Audio.play(Sfx.POPUP) }
    Scrim(onDismiss = onClose) {
        PopIn {
            Panel(Modifier.padding(30.dp), glow = LColors.Gold) {
                Box(Modifier.size(70.dp).background(LColors.Purple, CircleShape), contentAlignment = Alignment.Center) { GameIcon(icon, Modifier.size(38.dp)) }
                Spacer(Modifier.height(10.dp))
                Text(title, style = titleStyle(22.sp))
                Text(stringResource(R.string.you_have_n, owned), style = bodyStyle(13.sp, LColors.TextDim))
                Spacer(Modifier.height(6.dp))
                Chip(Icon.COIN, "${Store.economy.coins}", LColors.GoldDark)
                if (notEnough) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.need_more_coins, (price - Store.economy.coins).coerceAtLeast(1)), style = bodyStyle(14.sp, LColors.Coral))
                }
                Spacer(Modifier.height(14.dp))
                CandyButton(stringResource(R.string.buy_for, price), Modifier.width(240.dp), icon = Icon.COIN) {
                    val ok = when (b) { Buy.UNDO -> ctl.buyUndos(); Buy.HINT -> ctl.buyHint(); Buy.SLOT -> ctl.buySlot() }
                    if (ok) onClose() else { notEnough = true; Audio.play(Sfx.ERROR) }
                }
                if (BuildConfig.FAKE_ADS) {
                    Spacer(Modifier.height(10.dp))
                    CandyButton(stringResource(R.string.watch_ad_free), Modifier.width(240.dp), color = LColors.Teal, icon = Icon.PLAY) {
                        onWatchAd {
                            when (b) { Buy.UNDO -> Store.economy.addUndos(5); Buy.HINT -> Store.economy.addHints(1); Buy.SLOT -> Store.economy.addSlots(1) }
                            Audio.play(Sfx.BOOSTER)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.earn_coins_hint), style = bodyStyle(12.sp, LColors.TextDim).copy(textAlign = TextAlign.Center), modifier = Modifier.width(250.dp))
                Text(stringResource(R.string.cancel), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.padding(6.dp).clickableNoRipple { Audio.play(Sfx.BACK); onClose() })
            }
        }
    }
}

@Composable
private fun WinPanel(ctl: GameController, route: Route.Game) {
    var shownStars by remember { mutableIntStateOf(0) }
    val coins = remember { mutableIntStateOf(0) }
    // wallet: starts at the balance before this win, then fills up as the coins fly in
    val walletEnd = remember { Store.economy.coins }
    val wallet = remember { mutableIntStateOf((walletEnd - ctl.coinsEarned).coerceAtLeast(0)) }
    val walletBump = remember { Animatable(1f) }
    val flights = remember { List(COIN_FLIGHTS) { Animatable(0f) } }
    LaunchedEffect(Unit) {
        Audio.play(Sfx.POPUP)
        delay(350)
        for (i in 1..ctl.stars) {
            shownStars = i
            Audio.play(when (i) { 1 -> Sfx.STAR1; 2 -> Sfx.STAR2; else -> Sfx.STAR3 })
            delay(330)
        }
        val target = ctl.coinsEarned
        val steps = 12
        for (k in 1..steps) { coins.intValue = target * k / steps; if (k % 3 == 0) Audio.play(Sfx.COIN, 0.6f); delay(40) }
        if (target <= 0) return@LaunchedEffect
        delay(250)
        if (Store.settings.reducedMotion) { wallet.intValue = walletEnd; Haptics.tick(); return@LaunchedEffect }
        // coins hop from the "+N" chip into the wallet, one after another
        val start = wallet.intValue
        coroutineScope {
            flights.forEachIndexed { i, a ->
                launch {
                    delay(i * 70L)
                    a.animateTo(1f, tween(420))
                    wallet.intValue = start + (walletEnd - start) * (i + 1) / flights.size
                    Audio.play(Sfx.COIN, 0.45f, 1f + i * 0.04f)
                    Haptics.tick()
                    walletBump.snapTo(1.18f); walletBump.animateTo(1f, spring(0.45f, 600f))
                    a.snapTo(2f) // landed: hide
                }
            }
        }
    }
    val glowT = rememberInfiniteTransition(label = "win").animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "r")
    Scrim {
        Box(contentAlignment = Alignment.TopCenter) {
            // rays are drawn once; only the cached layer rotates
            Canvas(Modifier.size(380.dp).graphicsLayer { rotationZ = glowT.value; alpha = 0.55f }) {
                for (k in 0 until 12) {
                    val a = Math.toRadians((k * 30).toDouble())
                    drawLine(Brush.linearGradient(listOf(LColors.Gold.copy(alpha = 0.6f), Color.Transparent), center, center + Offset((kotlin.math.cos(a) * size.width / 2).toFloat(), (kotlin.math.sin(a) * size.height / 2).toFloat())),
                        center, center + Offset((kotlin.math.cos(a) * size.width / 2).toFloat(), (kotlin.math.sin(a) * size.height / 2).toFloat()), 26.dp.toPx())
                }
            }
            PopIn {
                Panel(Modifier.padding(top = 70.dp, start = 26.dp, end = 26.dp), glow = LColors.Gold) {
                    Lumo(size = 96.dp, mood = 1)
                    val title = when { route.daily -> stringResource(R.string.daily_done); ctl.nova -> stringResource(R.string.nova_cleared); else -> stringResource(R.string.level_complete) }
                    Text(title, style = titleStyle(30.sp, LColors.Gold))
                    Text(if (route.daily) worldName(route.world) else stringResource(R.string.level_n, route.level), style = bodyStyle(15.sp, LColors.TextDim))
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        for (i in 1..3) {
                            val s = remember { Animatable(0f) }
                            LaunchedEffect(shownStars >= i) { if (shownStars >= i) s.animateTo(1f, spring(0.4f, 400f)) }
                            Box(Modifier.size(if (i == 2) 64.dp else 52.dp), contentAlignment = Alignment.Center) {
                                GameIcon(Icon.STAR, Modifier.fillMaxSize(), Color.White.copy(alpha = 0.18f))
                                GameIcon(Icon.STAR, Modifier.fillMaxSize().graphicsLayer { scaleX = s.value; scaleY = s.value }, LColors.Gold)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.moves_par, ctl.moves, ctl.par), style = bodyStyle(14.sp, LColors.TextDim))
                    if (ctl.streakBonusDays > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.background(Brush.horizontalGradient(listOf(LColors.Coral, LColors.Magenta)), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GameIcon(Icon.FLAME, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.streak_bonus_won, ctl.streakBonusDays, com.ngstudio.lumosort.data.Daily.STREAK_BONUS), style = titleStyle(14.sp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    CoinTransfer(coins, wallet, walletBump, flights)
                    Spacer(Modifier.height(18.dp))
                    if (route.daily) {
                        CandyButton(stringResource(R.string.home), Modifier.width(250.dp), icon = Icon.HOME) { Nav.backHome(1) }
                    } else {
                        if (route.level < LEVELS_PER_WORLD) CandyButton(stringResource(R.string.next_level), Modifier.width(250.dp), icon = Icon.NEXT) {
                            if (BuildConfig.DEBUG) android.util.Log.i("LumoQA", "NEXT pressed", Throwable())
                            Nav.replaceTop(Route.Game(route.world, route.level + 1))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CandyButton(stringResource(R.string.replay), Modifier.width(120.dp), color = LColors.Teal, height = 48.dp, fontSize = 17.sp) {
                                Nav.replaceTop(route.copy(nonce = System.nanoTime()))
                            }
                            CandyButton(stringResource(R.string.map), Modifier.width(120.dp), color = LColors.Purple, textColor = Color.White, height = 48.dp, fontSize = 17.sp) {
                                Nav.backToMap(route.world)
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val COIN_FLIGHTS = 6

/** "+N" chip on the left, wallet on the right, with coins arcing between them. Own scope so the count-up only recomposes this row. */
@Composable
private fun CoinTransfer(
    coins: androidx.compose.runtime.State<Int>,
    wallet: androidx.compose.runtime.State<Int>,
    bump: Animatable<Float, *>,
    flights: List<Animatable<Float, *>>,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.width(250.dp).height(44.dp)) {
        Chip(Icon.COIN, "+${coins.value}", LColors.GoldDark, Modifier.align(Alignment.CenterStart))
        GameIcon(Icon.NEXT, Modifier.size(16.dp).align(Alignment.Center), Color.White.copy(alpha = 0.45f))
        Box(Modifier.align(Alignment.CenterEnd).graphicsLayer { scaleX = bump.value; scaleY = bump.value }) {
            Chip(Icon.COIN, "%,d".format(wallet.value), LColors.Purple)
        }
        val fromX = with(density) { 22.dp.toPx() }
        val toX = with(density) { 200.dp.toPx() }
        val lift = with(density) { 34.dp.toPx() }
        for (a in flights) {
            val t = a.value
            if (t <= 0f || t >= 1.5f) continue
            GameIcon(Icon.COIN, Modifier.size(20.dp).align(Alignment.CenterStart).graphicsLayer {
                translationX = fromX + (toX - fromX) * t
                translationY = -lift * kotlin.math.sin(Math.PI * t).toFloat()
                val sc = 1f - 0.25f * t; scaleX = sc; scaleY = sc
            }, LColors.Gold)
        }
    }
}

@Composable
fun worldName(w: World): String = stringResource(
    when (w) {
        World.WATER -> R.string.world_water; World.BIRD -> R.string.world_bird; World.NUT -> R.string.world_nut; World.ROPE -> R.string.world_rope
        World.LOOP -> R.string.world_loop; World.GOODS -> R.string.world_goods; World.REEF -> R.string.world_reef
    }
)

@Suppress("unused") private val unusedFill = Modifier.fillMaxWidth()
