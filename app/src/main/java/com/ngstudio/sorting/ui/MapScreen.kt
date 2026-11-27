package com.ngstudio.sorting.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngstudio.core.LEVELS_PER_WORLD
import com.ngstudio.core.World
import com.ngstudio.sorting.BuildConfig
import com.ngstudio.sorting.R
import com.ngstudio.sorting.audio.Audio
import com.ngstudio.sorting.audio.Sfx
import com.ngstudio.sorting.audio.Track
import com.ngstudio.sorting.data.Store

private val adjectives = listOf("Silver", "Sleepy", "Golden", "Hidden", "Gentle", "Wandering", "Twin", "Velvet", "Crystal", "Whispering", "Amber", "Frosted", "Dancing", "Quiet", "Radiant", "Misty")
private val nouns = listOf("Lantern", "Harp", "Comet", "Feather", "Anchor", "Crown", "Kite", "Lotus", "Owl", "Whale", "Fox", "Bell", "Compass", "Sparrow", "Teapot", "Violin", "Acorn", "Lighthouse", "Moth", "Pearl", "Key", "Ribbon", "Shell")

fun constellationName(row: Int) = "${adjectives[(row * 7) % adjectives.size]} ${nouns[(row * 11 + row / 16) % nouns.size]}"

@Composable
fun MapScreen(world: World) {
    val prog = Store.progress.getValue(world)
    val version = prog.version
    val current = prog.current
    val state = rememberLazyListState(initialFirstVisibleItemIndex = ((current - 1) / 10 - 1).coerceAtLeast(0))
    var locked by remember { mutableStateOf<Int?>(null) }
    var showAd by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { Audio.playMusic(Track.MENU) }
    val col = worldColors.getValue(world)
    NightSky(tint = col) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Icon.BACK, size = 46.dp) { Nav.pop() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(worldName(world), style = titleStyle(26.sp))
                    Text(stringResource(R.string.star_path), style = bodyStyle(12.sp, LColors.TextDim))
                }
                Chip(Icon.STAR, "${prog.starCount}", LColors.Purple)
            }
            LazyColumn(state = state, modifier = Modifier.weight(1f).navigationBarsPadding()) {
                items(LEVELS_PER_WORLD / 10, key = { it }) { row ->
                    if (row % 5 == 0) ChapterHeader(world, row / 5)
                    ConstellationRow(world, row, current, version, col) { level ->
                        if (prog.isUnlocked(level)) Nav.push(Route.Game(world, level)) else { Audio.play(Sfx.POPUP); locked = level }
                    }
                }
            }
        }
        locked?.let { level ->
            UnlockDialog(world, level, current, onClose = { locked = null }, onWatch = { showAd = level; locked = null })
        }
        showAd?.let { level ->
            FakeAdOverlay {
                prog.unlock(level)
                showAd = null
                Nav.push(Route.Game(world, level))
            }
        }
    }
}

@Composable
private fun ChapterHeader(world: World, chapter: Int) {
    val names = when (world) {
        World.WATER -> listOf("Lagoon", "Deep Blue", "Violet Depths", "Emerald Reef")
        World.BIRD -> listOf("Dawn", "Bright Day", "Sunset", "Dusk")
        World.NUT -> listOf("Teal Bench", "Night Shift", "Blueprint", "Green Room")
        World.ROPE -> listOf("Golden Hour", "Clear Sky", "Red Evening", "Twilight")
        World.LOOP -> listOf("Bubblegum Belt", "Mint Line", "Toffee Works", "Lime Fizz")
        World.GOODS -> listOf("First Lanterns", "Blue Hour", "Festival Lights", "Moon Stalls")
        World.REEF -> listOf("Shallows", "Kelp Garden", "Pink Coral", "Sunlit Shelf")
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(2.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, LColors.Gold))))
        Text(stringResource(R.string.chapter_n, chapter + 1, names[chapter % names.size]), style = titleStyle(15.sp, LColors.Gold), modifier = Modifier.padding(horizontal = 10.dp))
        Box(Modifier.weight(1f).height(2.dp).background(Brush.horizontalGradient(listOf(LColors.Gold, Color.Transparent))))
    }
}

@Composable
private fun ConstellationRow(world: World, row: Int, current: Int, version: Int, col: Color, onTap: (Int) -> Unit) {
    val prog = Store.progress.getValue(world)
    val pulse = rememberInfiniteTransition(label = "n").animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
    val twinkle by rememberInfiniteTransition(label = "tw").animateFloat(0f, 6.28f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "t")
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
        .background(Color(0x33120728), RoundedCornerShape(26.dp))
        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(26.dp))
        .padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(constellationName(row), style = bodyStyle(13.sp, LColors.Cream), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.levels_range, row * 10 + 1, row * 10 + 10), style = bodyStyle(11.sp, LColors.TextDim))
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(138.dp)) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val pts = List(10) { i -> Offset(wPx * (0.075f + i * 0.0915f), hPx * (if (i % 2 == 0) 0.34f else 0.66f) + (if (i == 9) -hPx * 0.08f else 0f)) }
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0 until 9) {
                    val done = prog.isCompleted(row * 10 + i + 1)
                    drawLine(if (done) LColors.Gold.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.15f), pts[i], pts[i + 1], (if (done) 3 else 2).dp.toPx())
                }
                for (k in 0 until 6) {
                    val x = ((row * 37 + k * 53) % 100) / 100f * size.width; val y = ((row * 17 + k * 29) % 100) / 100f * size.height
                    drawCircle(Color.White.copy(alpha = 0.2f + 0.2f * kotlin.math.sin(twinkle + k)), 1.5.dp.toPx(), Offset(x, y))
                }
            }
            for (i in 0 until 10) {
                val level = row * 10 + i + 1
                val unlocked = prog.isUnlocked(level)
                val done = prog.isCompleted(level)
                val isCurrent = level == current
                val nova = i == 9
                val sizeDp = if (nova) 54.dp else 42.dp
                val density = androidx.compose.ui.platform.LocalDensity.current
                val ox = with(density) { pts[i].x.toDp() } - sizeDp / 2
                val oy = with(density) { pts[i].y.toDp() } - sizeDp / 2
                Box(Modifier.offset(ox, oy).size(sizeDp).then(if (isCurrent) Modifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value } else Modifier).clickableNoRipple { onTap(level) }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2
                        if (done || isCurrent) drawCircle(Brush.radialGradient(listOf((if (nova) LColors.Gold else col).copy(alpha = 0.6f), Color.Transparent)), r * 1.5f)
                        val fill = when { done -> if (nova) LColors.Gold else col; unlocked -> LColors.Plum; else -> Color(0xFF2A2340) }
                        if (nova) {
                            val p = androidx.compose.ui.graphics.Path(); starPath(p, size.width / 2, size.height / 2, r, r * 0.55f)
                            drawPath(p, fill); drawPath(p, Color.White.copy(alpha = if (unlocked) 0.8f else 0.25f), style = Stroke(2.dp.toPx()))
                        } else {
                            drawCircle(fill, r * 0.9f)
                            drawCircle(Color.White.copy(alpha = if (unlocked) 0.8f else 0.2f), r * 0.9f, style = Stroke(2.dp.toPx()))
                            drawCircle(Color.White.copy(alpha = 0.25f), r * 0.3f, Offset(size.width * 0.38f, size.height * 0.36f))
                        }
                    }
                    if (unlocked) Text("$level", style = titleStyle(if (level >= 1000) 11.sp else 13.sp, if (done && nova) LColors.Ink else Color.White))
                    else GameIcon(Icon.LOCK, Modifier.size(16.dp), Color.White.copy(alpha = 0.45f))
                }
                if (done) StarRow(prog.starsOf(level), Modifier.offset(ox + sizeDp / 2 - 22.dp, oy + sizeDp - 2.dp), size = 14.dp)
                if (isCurrent) Box(Modifier.offset(ox + sizeDp / 2 - 22.dp, oy - 40.dp)) { Lumo(size = 44.dp) }
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") version
}

@Composable
private fun UnlockDialog(world: World, level: Int, current: Int, onClose: () -> Unit, onWatch: () -> Unit) {
    Scrim(onDismiss = onClose) {
        PopIn {
            Panel(Modifier.padding(30.dp), glow = LColors.Purple) {
                Box(Modifier.size(80.dp).background(LColors.Plum, CircleShape), contentAlignment = Alignment.Center) { GameIcon(Icon.LOCK, Modifier.size(40.dp), LColors.Gold) }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.level_locked, level), style = titleStyle(24.sp))
                Spacer(Modifier.height(6.dp))
                if (BuildConfig.FAKE_ADS) {
                    Text(stringResource(R.string.unlock_with_ad), style = bodyStyle(15.sp, LColors.Cream).copy(textAlign = TextAlign.Center))
                    Spacer(Modifier.height(16.dp))
                    CandyButton(stringResource(R.string.watch_ad), Modifier.width(240.dp), color = LColors.Teal, icon = Icon.PLAY, onClick = onWatch)
                    Spacer(Modifier.height(10.dp))
                    CandyButton(stringResource(R.string.play_level_n, current), Modifier.width(240.dp), color = LColors.Gold) { onClose(); Nav.push(Route.Game(world, current)) }
                } else {
                    Text(stringResource(R.string.finish_first, current), style = bodyStyle(15.sp, LColors.Cream).copy(textAlign = TextAlign.Center))
                    Spacer(Modifier.height(16.dp))
                    CandyButton(stringResource(R.string.play_level_n, current), Modifier.width(240.dp), icon = Icon.PLAY) { onClose(); Nav.push(Route.Game(world, current)) }
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.cancel), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.padding(6.dp).clickableNoRipple(onClose))
            }
        }
    }
}

@Suppress("unused") private val unusedArr = Arrangement.Center
