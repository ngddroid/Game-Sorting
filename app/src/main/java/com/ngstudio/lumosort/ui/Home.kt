package com.ngstudio.lumosort.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngstudio.core.LEVELS_PER_WORLD
import com.ngstudio.core.World
import com.ngstudio.lumosort.R
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.audio.Track
import com.ngstudio.lumosort.data.Achievements
import com.ngstudio.lumosort.data.Daily
import com.ngstudio.lumosort.data.Levels
import com.ngstudio.lumosort.data.Store
import com.ngstudio.lumosort.data.StyleCatalog
import com.ngstudio.lumosort.data.StyleItem
import com.ngstudio.lumosort.data.shownWorlds
import com.ngstudio.lumosort.engine.Backdrops
import com.ngstudio.lumosort.engine.BirdPainter
import com.ngstudio.lumosort.engine.NutPainter
import com.ngstudio.lumosort.engine.Palette
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.sin

val worldColors = mapOf(
    World.WATER to LColors.Teal, World.BIRD to LColors.Coral, World.NUT to LColors.Gold, World.ROPE to LColors.Purple,
    World.LOOP to androidx.compose.ui.graphics.Color(0xFFFF6FB5), World.GOODS to androidx.compose.ui.graphics.Color(0xFFFF8F3A), World.REEF to LColors.Sky,
)

@Composable
fun HomeScreen(initialTab: Int) {
    var tab by remember { mutableIntStateOf(initialTab) }
    var giftOpen by remember { mutableStateOf(false) }
    var exitOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Audio.playMusic(Track.MENU) }
    // Home is the root screen: back first returns to the Play tab, then asks before leaving the app
    androidx.activity.compose.BackHandler(enabled = Nav.stack.size == 1 && !exitOpen && !giftOpen) {
        if (tab != 0) { Audio.play(Sfx.BACK); tab = 0 } else { Audio.play(Sfx.POPUP); exitOpen = true }
    }
    NightSky {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            HomeTopBar(onGift = { giftOpen = true })
            Box(Modifier.weight(1f)) {
                AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) }, label = "tab") { t ->
                    when (t) {
                        0 -> PlayTab(onDaily = { tab = 1 })
                        1 -> DailyTab()
                        2 -> StyleTab()
                        else -> TrophiesTab()
                    }
                }
            }
            BottomBar(tab) { tab = it }
        }
        if (giftOpen) GiftDialog { giftOpen = false }
        if (exitOpen) ExitDialog(onStay = { exitOpen = false })
        // after a few wins, offer the daily reminder once (this is also where Android asks for notification permission)
        var reminderPrompt by remember { mutableStateOf(!Store.settings.reminderAsked && !Store.settings.reminder && Store.stats.levels >= 3) }
        if (reminderPrompt && !giftOpen && !exitOpen) ReminderPrompt { reminderPrompt = false }
        // a downloaded Play update is waiting
        if (com.ngstudio.lumosort.data.InAppUpdate.readyToInstall) UpdateReadyCard(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 86.dp))
    }
}

/** Themed opt-in for the daily reminder (and, on Android 13+, the notification permission). */
@Composable
private fun ReminderPrompt(onDone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val s = Store.settings
    val finish = { on: Boolean ->
        s.markReminderAsked(); s.setReminder(on); com.ngstudio.lumosort.data.Reminder.sync(ctx)
        com.ngstudio.lumosort.data.Telemetry.reminder(on, "prompt"); onDone()
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> finish(granted) }
    LaunchedEffect(Unit) { Audio.play(Sfx.POPUP) }
    Scrim {
        PopIn {
            Panel(Modifier.padding(28.dp), glow = LColors.Gold) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    GameIcon(Icon.CALENDAR, Modifier.size(64.dp).offset(x = 16.dp, y = (-6).dp), LColors.Purple)
                    Lumo(Modifier.align(Alignment.BottomStart), size = 64.dp, mood = 1)
                }
                Text(stringResource(R.string.reminder_prompt_t), style = titleStyle(24.sp))
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.reminder_prompt_b), style = bodyStyle(15.sp, LColors.Cream).copy(textAlign = TextAlign.Center), modifier = Modifier.width(250.dp))
                Spacer(Modifier.height(16.dp))
                CandyButton(stringResource(R.string.reminder_prompt_yes), Modifier.width(240.dp), icon = Icon.CHECK) {
                    if (com.ngstudio.lumosort.data.Reminder.needsPermission(ctx) && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else finish(true)
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.reminder_prompt_no), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.padding(6.dp).clickableNoRipple { Audio.play(Sfx.BACK); finish(false) })
            }
        }
    }
}

/** "Update ready" card: a Play update finished downloading in the background. */
@Composable
private fun UpdateReadyCard(modifier: Modifier) {
    Row(
        modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(LColors.Teal, LColors.Purple)))
            .border(2.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(20.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lumo(size = 44.dp, mood = 1)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.update_ready), style = titleStyle(15.sp).copy(textAlign = TextAlign.Start), modifier = Modifier.weight(1f))
        CandyButton(stringResource(R.string.update_restart), Modifier.width(110.dp), height = 42.dp, fontSize = 15.sp) {
            com.ngstudio.lumosort.data.InAppUpdate.install()
        }
    }
}

/** "Leaving so soon?" — night-sky panel with a sleepy moon, a reason to come back, Stay / Exit. */
@Composable
private fun ExitDialog(onStay: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val dailyLeft = remember { shownWorlds.count { !Store.daily.isDone(it) } }
    val streak = remember { Store.daily.streak() }
    val playedToday = remember { Store.daily.anyDone(Store.daily.today()) }
    val reason = when {
        streak > 0 && !playedToday -> stringResource(R.string.exit_streak_risk, streak)
        dailyLeft > 0 -> stringResource(R.string.exit_daily_left, dailyLeft)
        streak > 0 -> stringResource(R.string.exit_streak_safe, streak)
        else -> stringResource(R.string.exit_default)
    }
    val stay = { Audio.play(Sfx.BACK); onStay() }
    androidx.activity.compose.BackHandler { stay() }
    val tw by rememberInfiniteTransition(label = "ex").animateFloat(0f, 6.28f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "t")
    Scrim(onDismiss = stay) {
        PopIn {
            Panel(Modifier.padding(28.dp), glow = LColors.Purple) {
                Box(Modifier.size(width = 200.dp, height = 110.dp), contentAlignment = Alignment.Center) {
                    // crescent moon + twinkling stars behind Lumo
                    Canvas(Modifier.fillMaxSize()) {
                        val mx = size.width * 0.72f; val my = size.height * 0.34f; val mr = size.height * 0.26f
                        drawCircle(LColors.Gold.copy(alpha = 0.18f), mr * 1.6f, Offset(mx, my))
                        drawCircle(LColors.Gold, mr, Offset(mx, my))
                        drawCircle(Color(0xFF2A1458), mr * 0.86f, Offset(mx + mr * 0.42f, my - mr * 0.22f))
                        val pts = listOf(0.12f to 0.25f, 0.28f to 0.08f, 0.9f to 0.78f, 0.06f to 0.7f, 0.5f to 0.12f)
                        pts.forEachIndexed { k, (fx, fy) ->
                            val a = 0.35f + 0.45f * ((kotlin.math.sin(tw + k * 1.3f) + 1f) / 2f)
                            drawCircle(Color.White.copy(alpha = a), (if (k % 2 == 0) 2.2f else 1.6f) * density, Offset(size.width * fx, size.height * fy))
                        }
                    }
                    Lumo(Modifier.align(Alignment.BottomCenter).offset(x = (-18).dp), size = 92.dp, mood = 0)
                }
                Text(stringResource(R.string.exit_title), style = titleStyle(26.sp))
                Spacer(Modifier.height(6.dp))
                Text(reason, style = bodyStyle(15.sp, LColors.Cream).copy(textAlign = TextAlign.Center), modifier = Modifier.width(250.dp))
                Spacer(Modifier.height(18.dp))
                CandyButton(stringResource(R.string.exit_stay), Modifier.width(240.dp), icon = Icon.PLAY, onClick = stay)
                Spacer(Modifier.height(10.dp))
                CandyButton(stringResource(R.string.exit_leave), Modifier.width(240.dp), color = LColors.Plum, textColor = Color.White, height = 48.dp, fontSize = 17.sp) {
                    Audio.play(Sfx.BACK)
                    activity?.finish()
                }
            }
        }
    }
}

@Composable
private fun HomeTopBar(onGift: () -> Unit) {
    val eco = Store.economy
    val (_, claimed) = remember(Store.daily.version) { Store.daily.giftState() }
    val pulse = rememberInfiniteTransition(label = "g").animateFloat(0.92f, 1.08f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "p")
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(Icon.COIN, "${eco.coins}", LColors.GoldDark)
        Chip(Icon.STAR, "${Store.totalStars()}", LColors.Purple)
        Spacer(Modifier.weight(1f))
        if (!claimed) Box(Modifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }) { RoundButton(Icon.GIFT, size = 44.dp, color = LColors.Coral, badge = "!", onClick = onGift) }
        RoundButton(Icon.GEAR, size = 44.dp, color = LColors.Plum) { Nav.push(Route.Settings) }
    }
}

@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit) {
    val claimable = remember(Store.flags.version, Store.totalCompleted()) { Achievements.claimable() }
    val items = listOf(
        Triple(Icon.PLAY, stringResource(R.string.tab_play), 0),
        Triple(Icon.CALENDAR, stringResource(R.string.tab_daily), 0),
        Triple(Icon.PALETTE, stringResource(R.string.tab_style), 0),
        Triple(Icon.TROPHY, stringResource(R.string.tab_trophies), claimable),
    )
    Row(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xEE2A1458), Color(0xFF160832))))
            .border(1.dp, Color.White.copy(alpha = 0.12f))
            .navigationBarsPadding().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        items.forEachIndexed { i, (icon, label, badge) ->
            val sel = i == tab
            Column(
                Modifier.weight(1f).clickableNoRipple { if (!sel) { Audio.play(Sfx.TOGGLE); onTab(i) } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 58.dp, height = 36.dp).background(if (sel) LColors.Gold else Color.Transparent, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        GameIcon(icon, Modifier.size(24.dp), if (sel) LColors.Ink else Color.White.copy(alpha = 0.75f))
                    }
                    if (badge > 0) Box(Modifier.align(Alignment.TopEnd).size(18.dp).background(LColors.Coral, CircleShape), contentAlignment = Alignment.Center) {
                        Text("$badge", style = titleStyle(10.sp))
                    }
                }
                Text(label, style = bodyStyle(12.sp, if (sel) LColors.Gold else Color.White.copy(alpha = 0.75f)))
            }
        }
    }
}

// ------------------------------------------------------------------ Play tab
@Composable
private fun PlayTab(onDaily: () -> Unit) {
    val last = Store.flags.lastWorld().takeIf { it in shownWorlds } ?: shownWorlds.first()
    val lastProgress = Store.progress.getValue(last)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Lumo(size = 78.dp, mood = 1)
            Column {
                Text(stringResource(R.string.greeting), style = titleStyle(24.sp).copy(textAlign = TextAlign.Start))
                Text(stringResource(R.string.greeting_sub), style = bodyStyle(14.sp, LColors.TextDim))
            }
        }
        Spacer(Modifier.height(8.dp))
        CandyButton(
            stringResource(R.string.continue_world, worldName(last), lastProgress.current),
            Modifier.fillMaxWidth(), height = 64.dp, fontSize = 21.sp, icon = Icon.PLAY,
        ) { Nav.push(Route.Game(last, lastProgress.current)) }
        Spacer(Modifier.height(16.dp))
        SectionTitle(stringResource(R.string.worlds))
        Spacer(Modifier.height(8.dp))
        val worlds = shownWorlds
        for (pair in worlds.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (wd in pair) WorldCard(wd, Modifier.weight(1f))
                if (pair.size == 1) NewWorldsCard(Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
        DailyBanner(onDaily)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun WorldCard(w: World, modifier: Modifier) {
    val prog = Store.progress.getValue(w)
    val col = worldColors.getValue(w)
    val t by rememberInfiniteTransition(label = "wc").animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "t")
    Column(
        modifier
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(lighten(col, 0.1f).copy(alpha = 0.95f), darken(col, 0.45f))))
            .border(2.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(26.dp))
            .clickableNoRipple { Nav.push(Route.Map(w)) }
            .padding(10.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.12f).clip(RoundedCornerShape(18.dp))
                .border(1.5.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
        ) {
            val offset = w.ordinal * 1.37f
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { cv ->
                    val c = cv.nativeCanvas
                    when (w) {
                        World.WATER -> MiniScenes.water(c, size.width, size.height, t + offset, density)
                        World.BIRD -> MiniScenes.birds(c, size.width, size.height, t + offset, density)
                        World.NUT -> MiniScenes.nuts(c, size.width, size.height, t + offset, density)
                        World.ROPE -> MiniScenes.ropes(c, size.width, size.height, t + offset, density)
                        World.LOOP -> MiniScenes.loop(c, size.width, size.height, t + offset, density)
                        World.GOODS -> MiniScenes.goods(c, size.width, size.height, t + offset, density)
                        World.REEF -> MiniScenes.reef(c, size.width, size.height, t + offset, density)
                    }
                }
                // glass sheen over the vignette
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent), 0f, size.height * 0.35f), size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.35f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(worldName(w), style = titleStyle(18.sp).copy(textAlign = TextAlign.Start))
        Text(stringResource(R.string.level_of, prog.current, LEVELS_PER_WORLD), style = bodyStyle(12.sp, Color.White.copy(alpha = 0.85f)))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x55000000), RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth((prog.completedCount / LEVELS_PER_WORLD.toFloat()).coerceAtLeast(0.02f)).height(8.dp).background(Color.White, RoundedCornerShape(4.dp)))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GameIcon(Icon.STAR, Modifier.size(14.dp), LColors.Gold); Spacer(Modifier.width(4.dp))
            Text("${prog.starCount}", style = bodyStyle(12.sp))
        }
    }
}

/** Fills the empty grid cell next to the last world: total progress across all worlds. */
@Composable
private fun NewWorldsCard(modifier: Modifier) {
    val done = Store.totalCompleted()
    val total = LEVELS_PER_WORLD * shownWorlds.size
    Column(
        modifier.clip(RoundedCornerShape(26.dp)).background(Brush.verticalGradient(listOf(Color(0x553C1D78), Color(0x55120728))))
            .border(2.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(26.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Lumo(size = 90.dp, mood = 1)
        Text(stringResource(R.string.all_worlds), style = titleStyle(17.sp))
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.levels_cleared, done, total), style = bodyStyle(12.sp, LColors.TextDim).copy(textAlign = TextAlign.Center))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x55000000), RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth((done / total.toFloat()).coerceAtLeast(0.02f)).height(8.dp).background(LColors.Gold, RoundedCornerShape(4.dp)))
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.stars_total, Store.totalStars()), style = bodyStyle(12.sp, LColors.Gold))
    }
}

@Composable
private fun DailyBanner(onClick: () -> Unit) {
    val done = shownWorlds.count { Store.daily.isDone(it) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(listOf(LColors.Magenta, LColors.Purple)))
            .border(2.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
            .clickableNoRipple(onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).background(Color(0x33FFFFFF), CircleShape), contentAlignment = Alignment.Center) { GameIcon(Icon.CALENDAR, Modifier.size(30.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.daily_challenges), style = titleStyle(19.sp).copy(textAlign = TextAlign.Start))
            Text(stringResource(R.string.daily_progress, done, shownWorlds.size, Store.daily.streak()), style = bodyStyle(13.sp, LColors.Cream))
        }
        GameIcon(Icon.NEXT, Modifier.size(20.dp))
    }
}

// ------------------------------------------------------------------ Daily tab
@Composable
private fun DailyTab() {
    val v = Store.daily.version
    val streak = remember(v) { Store.daily.streak() }
    val idx = Levels.dailyIndex()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.daily_challenges), style = titleStyle(26.sp), modifier = Modifier.weight(1f))
            Chip(Icon.FLAME, stringResource(R.string.streak_n, streak), LColors.Coral)
        }
        StreakBonusTrack(streak, v)
        Spacer(Modifier.height(10.dp))
        for (w in shownWorlds) {
            val done = remember(v) { Store.daily.isDone(w) }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp))
                    .background(Brush.horizontalGradient(listOf(darken(worldColors.getValue(w), 0.25f), darken(worldColors.getValue(w), 0.6f))))
                    .border(1.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(worldName(w), style = titleStyle(18.sp).copy(textAlign = TextAlign.Start))
                    Text(stringResource(R.string.daily_reward), style = bodyStyle(12.sp, LColors.Cream))
                }
                if (done) Row(verticalAlignment = Alignment.CenterVertically) {
                    GameIcon(Icon.CHECK, Modifier.size(22.dp), LColors.Green); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.done), style = titleStyle(16.sp, LColors.Green))
                } else CandyButton(stringResource(R.string.play), Modifier.width(110.dp), height = 44.dp, fontSize = 17.sp) { Nav.push(Route.Game(w, idx, daily = true)) }
            }
        }
        Spacer(Modifier.height(14.dp))
        SectionTitle(stringResource(R.string.calendar))
        Spacer(Modifier.height(6.dp))
        Calendar(v)
        Spacer(Modifier.height(14.dp))
        SectionTitle(stringResource(R.string.gift_track))
        Spacer(Modifier.height(6.dp))
        GiftTrack(v)
        Spacer(Modifier.height(20.dp))
    }
}

/** Seven flames that fill as the streak grows; the 7th pays [Daily.STREAK_BONUS] coins. */
@Composable
private fun StreakBonusTrack(streak: Int, version: Int) {
    val left = remember(version) { Store.daily.daysToStreakBonus() }
    val playedToday = remember(version) { Store.daily.anyDone(Store.daily.today()) }
    val filled = if (playedToday && streak > 0 && streak % Daily.STREAK_LENGTH == 0) Daily.STREAK_LENGTH else streak % Daily.STREAK_LENGTH
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x55120728)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until Daily.STREAK_LENGTH) {
                val on = i < filled
                Box(Modifier.weight(1f).height(26.dp).background(if (on) LColors.Coral else Color(0x22FFFFFF), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    if (i == Daily.STREAK_LENGTH - 1) GameIcon(Icon.COIN, Modifier.size(16.dp), if (on) Color.White else LColors.Gold)
                    else GameIcon(Icon.FLAME, Modifier.size(14.dp), if (on) Color.White else Color.White.copy(alpha = 0.3f))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val text = when {
            filled == Daily.STREAK_LENGTH -> stringResource(R.string.streak_bonus_earned, Daily.STREAK_BONUS)
            left == 1 -> stringResource(R.string.streak_bonus_today, Daily.STREAK_BONUS)
            else -> stringResource(R.string.streak_bonus_in, left, Daily.STREAK_BONUS)
        }
        Text(text, style = bodyStyle(12.sp, LColors.Cream))
    }
}

@Composable
private fun Calendar(version: Int) {
    val today = LocalDate.now()
    val first = today.withDayOfMonth(1)
    val days = today.lengthOfMonth()
    val offset = first.dayOfWeek.value - 1
    Column(Modifier.fillMaxWidth().background(Color(0x55120728), RoundedCornerShape(20.dp)).padding(12.dp)) {
        Text("${today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${today.year}", style = titleStyle(17.sp))
        Spacer(Modifier.height(6.dp))
        val cells = offset + days
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val d = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (d in 1..days) {
                            val date = first.withDayOfMonth(d)
                            val any = remember(version, d) { Store.daily.anyDone(date) }
                            val isToday = date == today
                            Box(
                                Modifier.fillMaxSize().background(if (any) LColors.Gold.copy(alpha = 0.85f) else Color(0x22FFFFFF), CircleShape)
                                    .then(if (isToday) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) { Text("$d", style = bodyStyle(12.sp, if (any) LColors.Ink else Color.White)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GiftTrack(version: Int) {
    val (idx, claimed) = remember(version) { Store.daily.giftState() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 0 until 7) {
            val done = i < idx || (i == idx && claimed)
            val now = i == idx && !claimed
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (now) LColors.Gold else if (done) LColors.Teal.copy(alpha = 0.6f) else Color(0x33FFFFFF))
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.day_n, i + 1), style = bodyStyle(10.sp, if (now) LColors.Ink else Color.White))
                GameIcon(if (done) Icon.CHECK else Icon.COIN, Modifier.size(18.dp), if (now) LColors.Ink else LColors.Gold)
                Text("${Daily.GIFT_COINS[i]}", style = bodyStyle(11.sp, if (now) LColors.Ink else Color.White))
            }
        }
    }
}

@Composable
private fun GiftDialog(onClose: () -> Unit) {
    val (idx, claimed) = remember { Store.daily.giftState() }
    var got by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { Audio.play(Sfx.POPUP) }
    Scrim(onDismiss = onClose) {
        PopIn {
            Panel(Modifier.padding(30.dp), glow = LColors.Gold) {
                Text(stringResource(R.string.daily_gift), style = titleStyle(28.sp, LColors.Gold))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) { GameIcon(Icon.GIFT, Modifier.fillMaxSize(), LColors.Purple) }
                Text(stringResource(R.string.day_n, idx + 1), style = bodyStyle(15.sp, LColors.TextDim))
                Chip(Icon.COIN, "+${Daily.GIFT_COINS[idx]}", LColors.GoldDark)
                Spacer(Modifier.height(16.dp))
                if (got < 0 && !claimed) CandyButton(stringResource(R.string.claim), Modifier.width(200.dp)) {
                    val i = Store.daily.claimGift()
                    if (i >= 0) { Store.economy.addCoins(Daily.GIFT_COINS[i]); Audio.play(Sfx.GIFT); com.ngstudio.lumosort.data.Telemetry.earnCoins(Daily.GIFT_COINS[i], "daily_gift"); got = i }
                } else CandyButton(stringResource(R.string.great), Modifier.width(200.dp), color = LColors.Teal, onClick = onClose)
            }
        }
    }
}

// ------------------------------------------------------------------ Style tab
@Composable
private fun StyleTab() {
    var world by remember { mutableStateOf(World.WATER) }
    var pending by remember { mutableStateOf<StyleItem?>(null) }
    val v = Store.style.version
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.style_studio), style = titleStyle(26.sp))
        Text(stringResource(R.string.style_sub), style = bodyStyle(13.sp, LColors.TextDim), modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(10.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (w in shownWorlds) {
                val sel = w == world
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(if (sel) worldColors.getValue(w) else Color(0x33FFFFFF))
                        .clickableNoRipple { if (!sel) { Audio.play(Sfx.TOGGLE); world = w } }.padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(worldName(w), style = bodyStyle(12.sp, if (sel) LColors.Ink else Color.White)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        val items = StyleCatalog.items.getValue(world)
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (it in pair) StyleCard(it, v, Modifier.weight(1f)) { item ->
                    if (Store.style.owns(item.id)) { Store.style.equip(item.slot, item.index); Audio.play(Sfx.TOGGLE) } else pending = item
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    pending?.let { item ->
        var short by remember { mutableStateOf(false) }
        Scrim(onDismiss = { pending = null }) {
            PopIn {
                Panel(Modifier.padding(30.dp), glow = LColors.Gold) {
                    Text(item.name, style = titleStyle(24.sp))
                    Spacer(Modifier.height(6.dp))
                    Chip(Icon.COIN, "${Store.economy.coins}", LColors.GoldDark)
                    if (short) Text(stringResource(R.string.not_enough_coins), style = bodyStyle(14.sp, LColors.Coral))
                    Spacer(Modifier.height(14.dp))
                    CandyButton(stringResource(R.string.buy_for, item.price), Modifier.width(220.dp), icon = Icon.COIN) {
                        if (Store.economy.spend(item.price)) { Store.style.buy(item.id); Store.style.equip(item.slot, item.index); Audio.play(Sfx.UNLOCK); com.ngstudio.lumosort.data.Telemetry.spendCoins(item.price, "style_" + item.id); pending = null }
                        else { short = true; Audio.play(Sfx.ERROR) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.cancel), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.padding(6.dp).clickableNoRipple { Audio.play(Sfx.BACK); pending = null })
                }
            }
        }
    }
}

@Composable
private fun StyleCard(item: StyleItem, version: Int, modifier: Modifier, onClick: (StyleItem) -> Unit) {
    val owned = remember(version) { Store.style.owns(item.id) }
    val equipped = remember(version) { Store.style.equipped(item.slot) == item.index }
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Color(0x55120728))
            .border(2.dp, if (equipped) LColors.Gold else Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .clickableNoRipple { onClick(item) }.padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ready = StylePreview.ready.intValue
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.3f).clip(RoundedCornerShape(14.dp))) {
            @Suppress("UNUSED_EXPRESSION") ready
            drawIntoCanvas { cv -> StylePreview.draw(cv.nativeCanvas, item, size.width, size.height) }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.name, style = titleStyle(15.sp))
        when {
            equipped -> Text(stringResource(R.string.equipped), style = bodyStyle(12.sp, LColors.Gold))
            owned -> Text(stringResource(R.string.owned), style = bodyStyle(12.sp, LColors.Green))
            else -> Row(verticalAlignment = Alignment.CenterVertically) { GameIcon(Icon.COIN, Modifier.size(14.dp), LColors.Gold); Spacer(Modifier.width(4.dp)); Text("${item.price}", style = bodyStyle(12.sp)) }
        }
    }
}

/** Draws a preview tile for a style item using the real renderers. */
object StylePreview {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>()
    private val pending = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    /** Bumped when a preview finishes rendering in the background. */
    val ready = androidx.compose.runtime.mutableIntStateOf(0)

    fun draw(c: android.graphics.Canvas, item: StyleItem, w: Float, h: Float) {
        val world = World.entries.firstOrNull { item.slot.startsWith(it.id + ".") } ?: World.ROPE
        val isScene = item.slot.endsWith("scene")
        val key = "${item.id}-${w.toInt()}"
        val bg = cache[key]
        if (bg == null) {
            p.color = Backdrops.fallback(world, if (isScene) item.index else 0, 0)
            c.drawRect(0f, 0f, w, h, p)
            if (pending.add(key)) com.ngstudio.lumosort.worlds.Bg.worker.execute {
                cache[key] = Backdrops.render(world, if (isScene) item.index else 0, 0, w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1), w / 160f)
                com.ngstudio.lumosort.worlds.Bg.main.post { ready.intValue++ }
            }
            return
        }
        c.drawBitmap(bg, 0f, 0f, p)
        when (item.slot) {
            StyleCatalog.WATER_FLASK -> {
                val g = com.ngstudio.lumosort.engine.FlaskGeom(item.index, w * 0.22f, h * 0.75f)
                c.save(); c.translate(w / 2, h * 0.1f)
                p.color = 0x33FFFFFF; c.drawPath(g.interior, p)
                c.save(); c.clipPath(g.interior)
                p.color = Palette.of(4); c.drawRect(-w, h * 0.45f, w, h, p)
                p.color = Palette.of(7); c.drawRect(-w, h * 0.3f, w, h * 0.45f, p)
                c.restore()
                p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = w * 0.015f; p.color = 0xCCFFFFFF.toInt(); c.drawPath(g.outline, p)
                p.style = android.graphics.Paint.Style.FILL
                c.restore()
            }
            StyleCatalog.NUT_FINISH -> for (k in 0 until 3) NutPainter.draw(c, w * (0.25f + k * 0.25f), h * 0.45f, w * 0.24f, intArrayOf(0, 1, 2)[k], 0f, item.index, false, false)
            StyleCatalog.ROPE_STYLE -> {
                p.style = android.graphics.Paint.Style.STROKE; p.strokeCap = android.graphics.Paint.Cap.ROUND
                p.strokeWidth = h * 0.09f
                p.color = if (item.index == 2) 0x664CC9F0 else Palette.dark(1); c.drawLine(w * 0.15f, h * 0.3f, w * 0.85f, h * 0.7f, p)
                p.strokeWidth = h * (if (item.index == 2) 0.04f else 0.07f)
                p.color = if (item.index == 2) 0xFFBFF6FF.toInt() else Palette.of(1); c.drawLine(w * 0.15f, h * 0.3f, w * 0.85f, h * 0.7f, p)
                if (item.index != 2) { p.color = Palette.dark(1); p.strokeWidth = h * 0.015f
                    var x = 0.18f; while (x < 0.84f) { c.drawLine(w * x, h * (0.3f + (x - 0.15f) * 0.57f) - h * 0.03f, w * (x + 0.02f), h * (0.3f + (x - 0.15f) * 0.57f) + h * 0.03f, p); x += if (item.index == 1) 0.035f else 0.05f } }
                p.style = android.graphics.Paint.Style.FILL
            }
            StyleCatalog.BIRD_SCENE -> BirdPainter.draw(c, w * 0.5f, h * 0.82f, h * 0.5f, 3 + item.index, true)
            else -> {}
        }
    }
}

// ------------------------------------------------------------------ Trophies tab
@Composable
private fun TrophiesTab() {
    val v = Store.flags.version
    val st = Store.stats
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.tab_trophies), style = titleStyle(26.sp))
        Spacer(Modifier.height(10.dp))
        if (st.levels == 0) FirstRunStats() else {
        val stats = listOf(
            stringResource(R.string.st_levels) to "${st.levels}", stringResource(R.string.st_stars) to "${Store.totalStars()}",
            stringResource(R.string.st_perfect) to "${st.perfect}", stringResource(R.string.st_novas) to "${st.novas}",
            stringResource(R.string.st_daily) to "${st.dailies}", stringResource(R.string.st_time) to "${st.playSeconds / 3600}h ${(st.playSeconds / 60) % 60}m",
        )
        stats.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value) in row) Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0x55120728)).padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(value, style = titleStyle(20.sp, LColors.Gold))
                    Text(label, style = bodyStyle(11.sp, LColors.TextDim).copy(textAlign = TextAlign.Center))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        }
        Spacer(Modifier.height(8.dp))
        val all = Achievements.all
        val unlocked = remember(v) { all.count { Store.flags.claimed(it.id) } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.achievements), Modifier.weight(1f))
            Text(stringResource(R.string.unlocked_of, unlocked, all.size), style = bodyStyle(12.sp, LColors.Gold))
        }
        Spacer(Modifier.height(6.dp))
        // Achievements come in chains (e.g. "Aqua Lab ×10 → ×50 → ×100"). Show only what matters per chain:
        // every reward ready to claim, then the next tier being worked on (or the top tier once the chain is done).
        val list = remember(v) {
            all.groupBy { it.id.substringBeforeLast('.', it.id) }.values.flatMap { chain ->
                val ready = chain.filter { !Store.flags.claimed(it.id) && it.progress() >= it.target }
                val next = chain.firstOrNull { !Store.flags.claimed(it.id) && it.progress() < it.target }
                ready + listOfNotNull(next ?: chain.last().takeIf { ready.isEmpty() })
            }.sortedBy { a -> when { Store.flags.claimed(a.id) -> 2; a.progress() >= a.target -> 0; else -> 1 } }
        }
        for (a in list) {
            val prog = a.progress().coerceAtMost(a.target)
            val claimed = Store.flags.claimed(a.id)
            val ready = !claimed && prog >= a.target
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (ready) LColors.Gold.copy(alpha = 0.25f) else Color(0x44120728))
                    .border(1.5.dp, if (ready) LColors.Gold else Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).background(if (claimed) LColors.Teal else LColors.Plum, CircleShape), contentAlignment = Alignment.Center) {
                    GameIcon(if (claimed) Icon.CHECK else Icon.TROPHY, Modifier.size(22.dp), if (claimed) Color.White else LColors.Gold)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.title, style = titleStyle(15.sp).copy(textAlign = TextAlign.Start))
                    Text(a.desc, style = bodyStyle(12.sp, LColors.TextDim))
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0x55000000), RoundedCornerShape(3.dp))) {
                        Box(Modifier.fillMaxWidth((prog / a.target.toFloat()).coerceIn(0.02f, 1f)).height(6.dp).background(LColors.Gold, RoundedCornerShape(3.dp)))
                    }
                }
                Spacer(Modifier.width(10.dp))
                if (ready) CandyButton("+${a.reward}", Modifier.width(84.dp), height = 38.dp, fontSize = 14.sp) {
                    Store.flags.claim(a.id); Store.economy.addCoins(a.reward); Audio.play(Sfx.ACHIEVEMENT); com.ngstudio.lumosort.audio.Haptics.click(); com.ngstudio.lumosort.data.Telemetry.achievement(a.id); com.ngstudio.lumosort.data.Telemetry.earnCoins(a.reward, "achievement")
                } else if (claimed) Text(stringResource(R.string.done), style = bodyStyle(12.sp, LColors.Green))
                else Text("$prog/${a.target}", style = bodyStyle(12.sp, LColors.TextDim))
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** Shown on the Trophies tab before the first win, instead of a grid of zeros. */
@Composable
private fun FirstRunStats() {
    val last = Store.flags.lastWorld().takeIf { it in shownWorlds } ?: shownWorlds.first()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0x55120728))
            .border(1.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(22.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Lumo(size = 72.dp, mood = 1)
        Text(stringResource(R.string.stats_empty_t), style = titleStyle(19.sp))
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.stats_empty_b), style = bodyStyle(13.sp, LColors.TextDim).copy(textAlign = TextAlign.Center))
        Spacer(Modifier.height(12.dp))
        CandyButton(stringResource(R.string.play_first_level), Modifier.width(230.dp), height = 50.dp, fontSize = 18.sp, icon = Icon.PLAY) {
            Nav.push(Route.Game(last, Store.progress.getValue(last).current))
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Suppress("unused") private val unusedOffset = Offset.Zero
