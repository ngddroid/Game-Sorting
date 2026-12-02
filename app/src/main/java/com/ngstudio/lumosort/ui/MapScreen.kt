package com.ngstudio.lumosort.ui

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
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
import com.ngstudio.lumosort.BuildConfig
import com.ngstudio.lumosort.R
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Sfx
import com.ngstudio.lumosort.audio.Track
import com.ngstudio.lumosort.data.Store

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
            val currentRow = (current - 1) / 10
            val scope = rememberCoroutineScope()
            val away by remember(currentRow) {
                derivedStateOf {
                    val visible = state.layoutInfo.visibleItemsInfo
                    visible.isNotEmpty() && visible.none { it.index == currentRow }
                }
            }
            Box(Modifier.weight(1f).navigationBarsPadding()) {
                LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                    items(LEVELS_PER_WORLD / 10, key = { it }) { row ->
                        if (row % 5 == 0) ChapterCard(world, row / 5, version)
                        LevelGroup(world, row, current, version, col) { level ->
                            if (prog.isUnlocked(level)) Nav.push(Route.Game(world, level)) else { Audio.play(Sfx.POPUP); locked = level }
                        }
                    }
                }
                // "Back to Level N" pill when the current level has scrolled out of view
                androidx.compose.animation.AnimatedVisibility(
                    away, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                    enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f),
                ) {
                    val up = state.firstVisibleItemIndex > currentRow
                    Row(
                        Modifier.clip(RoundedCornerShape(24.dp)).background(LColors.Gold)
                            .border(2.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                            .clickableNoRipple { uiTap(); scope.launch { state.animateScrollToItem((currentRow - 1).coerceAtLeast(0)) } }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GameIcon(Icon.NEXT, Modifier.size(16.dp).graphicsLayer { rotationZ = if (up) -90f else 90f }, LColors.Ink)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.back_to_level, current), style = titleStyle(15.sp, LColors.Ink))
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

private fun chapterNames(world: World) = when (world) {
    World.WATER -> listOf("Lagoon", "Deep Blue", "Violet Depths", "Emerald Reef")
    World.BIRD -> listOf("Dawn", "Bright Day", "Sunset", "Dusk")
    World.NUT -> listOf("Teal Bench", "Night Shift", "Blueprint", "Green Room")
    World.ROPE -> listOf("Golden Hour", "Clear Sky", "Red Evening", "Twilight")
    World.LOOP -> listOf("Bubblegum Belt", "Mint Line", "Toffee Works", "Lime Fizz")
    World.GOODS -> listOf("First Lanterns", "Blue Hour", "Festival Lights", "Moon Stalls")
    World.REEF -> listOf("Shallows", "Kelp Garden", "Pink Coral", "Sunlit Shelf")
}

/** Chapter = 50 levels (5 groups of 10): title, levels cleared and a progress bar. */
@Composable
private fun ChapterCard(world: World, chapter: Int, version: Int) {
    val prog = Store.progress.getValue(world)
    val first = chapter * 50 + 1
    val last = minOf(first + 49, LEVELS_PER_WORLD)
    val total = last - first + 1
    val done = remember(version, chapter) { (first..last).count { prog.isCompleted(it) } }
    val names = chapterNames(world)
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(20.dp)).background(LColors.Plum.copy(alpha = 0.9f))
            .border(1.dp, if (done == total) LColors.Gold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chapter_n, chapter + 1, names[chapter % names.size]), style = titleStyle(16.sp, LColors.Gold).copy(textAlign = TextAlign.Start), modifier = Modifier.weight(1f))
            if (done == total) { GameIcon(Icon.CHECK, Modifier.size(16.dp), LColors.Gold); Spacer(Modifier.width(4.dp)) }
            Text("$done/$total", style = bodyStyle(13.sp, LColors.Cream))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x55000000), RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth((done / total.toFloat()).coerceIn(0.02f, 1f)).height(8.dp).background(LColors.Gold, RoundedCornerShape(4.dp)))
        }
    }
}

/** One group of 10 levels: a title row, then two rows of five tiles (the 10th is the Nova level). */
@Composable
private fun LevelGroup(world: World, row: Int, current: Int, version: Int, col: Color, onTap: (Int) -> Unit) {
    val prog = Store.progress.getValue(world)
    val calm = Store.settings.reducedMotion
    val first = row * 10 + 1
    val rowDone = (first..first + 9).count { prog.isCompleted(it) }
    val rowStars = (first..first + 9).sumOf { prog.starsOf(it) }
    val complete = rowDone == 10
    // groups that are still far ahead fade back so the levels in front of the player stand out
    val ahead = !prog.isUnlocked(first) && first > current
    Column(Modifier.fillMaxWidth().alpha(if (ahead) 0.55f else 1f).padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(constellationName(row), style = titleStyle(14.sp, if (complete) LColors.Gold else if (ahead) LColors.TextDim else LColors.Cream).copy(textAlign = TextAlign.Start), modifier = Modifier.weight(1f))
            if (rowDone > 0) {
                GameIcon(Icon.STAR, Modifier.size(12.dp), LColors.Gold); Spacer(Modifier.width(3.dp))
                Text(stringResource(R.string.row_stars, rowStars, 30), style = bodyStyle(11.sp, LColors.Gold))
                Spacer(Modifier.width(10.dp))
            }
            Text(stringResource(R.string.levels_range, first, first + 9), style = bodyStyle(11.sp, LColors.TextDim))
        }
        Spacer(Modifier.height(8.dp))
        for (r in 0 until 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in 0 until 5) LevelTile(world, first + r * 5 + c, current, col, calm, Modifier.weight(1f), onTap)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    @Suppress("UNUSED_EXPRESSION") version
}

/**
 * Square level tile. Done = world colour with its stars; current = gold with a play mark (gently pulsing);
 * unlocked = plum; locked = dark with a padlock. Every 10th level is a Nova tile drawn as a big star.
 */
@Composable
private fun LevelTile(world: World, level: Int, current: Int, col: Color, calm: Boolean, modifier: Modifier, onTap: (Int) -> Unit) {
    val prog = Store.progress.getValue(world)
    val unlocked = prog.isUnlocked(level)
    val done = prog.isCompleted(level)
    val nova = level % 10 == 0
    val isCurrent = level == current && !done
    val shape = RoundedCornerShape(14.dp)
    val bg = when {
        isCurrent -> LColors.Gold
        done && nova -> LColors.Gold
        done -> col
        unlocked -> LColors.Purple
        else -> Color(0xFF2A2350)
    }
    val light = bg.luminance() > 0.42f
    val ink = if (light) LColors.Ink else Color.White
    val scale = if (isCurrent && !calm) {
        rememberInfiniteTransition(label = "cur").animateFloat(1f, 1.06f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "s").value
    } else 1f
    Box(modifier.aspectRatio(1f)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(shape).background(bg)
                .border(if (isCurrent) 2.5.dp else 1.dp, when { isCurrent -> Color.White; unlocked || done -> Color.White.copy(alpha = 0.35f); else -> Color.White.copy(alpha = 0.10f) }, shape)
                .clickableNoRipple { onTap(level) },
            contentAlignment = Alignment.Center,
        ) {
            // soft gloss on the top half of lit tiles
            if (unlocked || done) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.45f)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent))))
            when {
                nova && !isCurrent -> {
                    GameIcon(Icon.STAR, Modifier.fillMaxSize(0.62f), when { done -> Color.White; unlocked -> LColors.Gold; else -> Color.White.copy(alpha = 0.14f) })
                    if (!unlocked) GameIcon(Icon.LOCK, Modifier.size(14.dp), Color.White.copy(alpha = 0.55f))
                    else if (!done) Text("$level", style = titleStyle(11.sp, LColors.Ink))
                }
                !unlocked -> GameIcon(Icon.LOCK, Modifier.size(18.dp), Color.White.copy(alpha = 0.38f))
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$level", style = titleStyle(if (level >= 1000) 12.sp else if (level >= 100) 14.sp else 17.sp, ink))
                    when {
                        isCurrent -> GameIcon(Icon.PLAY, Modifier.size(12.dp), LColors.Ink)
                        done -> Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                            val n = prog.starsOf(level)
                            for (i in 0 until 3) GameIcon(Icon.STAR, Modifier.size(9.dp),
                                if (i < n) (if (light) LColors.Ink else LColors.Gold) else ink.copy(alpha = 0.28f))
                        }
                    }
                }
            }
        }
        // Lumo peeks over the level you're on
        if (isCurrent) Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-12).dp)) { Lumo(size = 26.dp) }
    }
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
                Text(stringResource(R.string.cancel), style = bodyStyle(16.sp, LColors.TextDim), modifier = Modifier.padding(6.dp).clickableNoRipple { Audio.play(Sfx.BACK); onClose() })
            }
        }
    }
}

@Suppress("unused") private val unusedArr = Arrangement.Center
