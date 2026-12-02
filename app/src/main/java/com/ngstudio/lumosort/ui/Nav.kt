package com.ngstudio.lumosort.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ngstudio.core.World
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Sfx
import kotlinx.coroutines.delay

sealed interface Route {
    /** NG Studio intro: the first screen of every cold start. */
    data object Studio : Route
    data object Splash : Route
    data object Onboarding : Route
    data class Home(val tab: Int = 0) : Route
    data class Map(val world: World) : Route
    data class Game(val world: World, val level: Int, val daily: Boolean = false, val nonce: Long = System.nanoTime()) : Route
    data object Settings : Route
    data class Legal(val page: String) : Route
}

object Nav {
    val stack = mutableStateListOf<Route>(Route.Studio)
    /** Debug-only direct launch target. */
    var pendingTest: Route? = null
    /** Debug QA: levels play themselves with the solver. */
    var autoplay = false
    /** The single route autoplay may drive (the one launched by the QA intent). */
    var autoplayRoute: Route? = null
    val top: Route get() = stack.last()
    /** The white system launch screen is still up; the studio intro waits for it to go. */
    var systemSplash by mutableStateOf(true)

    fun push(r: Route) { stack.add(r) }
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.size - 1)
        Audio.play(Sfx.BACK)
        return true
    }
    fun replaceTop(r: Route) { stack[stack.size - 1] = r }
    fun resetTo(r: Route) { stack.clear(); stack.add(r) }

    /** Return to the level map of [w] (or push it if not in the stack). */
    fun backToMap(w: World) {
        val idx = stack.indexOfLast { it is Route.Map && it.world == w }
        if (idx >= 0) { while (stack.size > idx + 1) stack.removeAt(stack.size - 1) }
        else { stack[stack.size - 1] = Route.Map(w) }
    }

    fun backHome(tab: Int = 0) {
        resetTo(Route.Home(tab))
    }
}

@Composable
fun LumoRoot() {
    BackHandler(enabled = Nav.stack.size > 1) { Nav.pop() }
    Box(Modifier.fillMaxSize().background(LColors.Night)) {
        AnimatedContent(
            targetState = Nav.top,
            transitionSpec = {
                (fadeIn(tween(280)) + scaleIn(tween(320), initialScale = 0.96f)) togetherWith (fadeOut(tween(200)) + scaleOut(tween(220), targetScale = 1.03f))
            },
            contentKey = { it },
            label = "nav",
        ) { route ->
            when (route) {
                Route.Studio -> {
                    // in case the system launch screen never reports leaving
                    var waited by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { delay(3500); waited = true }
                    StudioIntroScreen(started = !Nav.systemSplash || waited) { Nav.resetTo(Route.Splash) }
                }
                Route.Splash -> SplashScreen()
                Route.Onboarding -> OnboardingScreen()
                is Route.Home -> HomeScreen(route.tab)
                is Route.Map -> MapScreen(route.world)
                is Route.Game -> GameScreen(route)
                Route.Settings -> SettingsScreen()
                is Route.Legal -> LegalScreen(route.page)
            }
        }
    }
}
