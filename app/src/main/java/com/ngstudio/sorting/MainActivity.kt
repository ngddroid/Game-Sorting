package com.ngstudio.sorting

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ngstudio.sorting.audio.Audio
import com.ngstudio.sorting.ui.LumoRoot

class MainActivity : ComponentActivity() {
    private val updateLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.navigationBars())
        }
        if (BuildConfig.DEBUG) readTestIntent(intent)
        val t0 = System.nanoTime()
        setContent { LumoRoot() }
        com.ngstudio.sorting.data.InAppUpdate.attach(this, updateLauncher)
        if (com.ngstudio.sorting.engine.GameView.PERF) window.decorView.post { android.util.Log.i("LumoPerf", "first frame posted ${(System.nanoTime() - t0) / 1000000}ms") }
    }

    override fun onDestroy() {
        com.ngstudio.sorting.data.InAppUpdate.detach()
        super.onDestroy()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (BuildConfig.DEBUG) { readTestIntent(intent); com.ngstudio.sorting.ui.Nav.pendingTest?.let { com.ngstudio.sorting.ui.Nav.resetTo(com.ngstudio.sorting.ui.Route.Home()); com.ngstudio.sorting.ui.Nav.push(it); com.ngstudio.sorting.ui.Nav.pendingTest = null } }
    }

    /** Debug only: `adb shell am start -n com.ngstudio.sorting/.MainActivity --es world bird --ei level 12` */
    private fun readTestIntent(i: android.content.Intent?) {
        com.ngstudio.sorting.ui.Nav.autoplay = false
        com.ngstudio.sorting.ui.Nav.autoplayRoute = null
        val screen = i?.getStringExtra("screen")
        if (screen != null) {
            com.ngstudio.sorting.data.Store.settings.setOnboarded()
            com.ngstudio.sorting.ui.Nav.pendingTest = when {
                screen == "settings" -> com.ngstudio.sorting.ui.Route.Settings
                screen.startsWith("legal:") -> com.ngstudio.sorting.ui.Route.Legal(screen.substringAfter(':'))
                screen.startsWith("map:") -> com.ngstudio.sorting.ui.Route.Map(com.ngstudio.core.World.fromId(screen.substringAfter(':')))
                screen.startsWith("home:") -> { com.ngstudio.sorting.ui.Nav.resetTo(com.ngstudio.sorting.ui.Route.Home(screen.substringAfter(':').toInt())); null }
                else -> null
            }
            return
        }
        val w = i?.getStringExtra("world") ?: return
        com.ngstudio.sorting.engine.GameView.SPEED = i.getFloatExtra("speed", 1f)
        com.ngstudio.sorting.engine.GameView.PERF = i.getBooleanExtra("perf", false)
        val level = i.getIntExtra("level", 1)
        com.ngstudio.sorting.ui.Nav.autoplay = i.getBooleanExtra("autoplay", false)
        val world = runCatching { com.ngstudio.core.World.fromId(w) }.getOrNull() ?: return
        com.ngstudio.sorting.data.Store.progress.getValue(world).unlock(level)
        com.ngstudio.sorting.data.Store.settings.setOnboarded()
        if (i.getBooleanExtra("nointro", false)) com.ngstudio.sorting.worlds.Mechanic.entries.forEach { com.ngstudio.sorting.data.Store.flags.markSeen(it.key) }
        // e.g. --es style water.flask:1  (equip a Style Studio item for testing)
        i.getStringExtra("style")?.split(':')?.takeIf { it.size == 2 }?.let { (slot, idx) ->
            com.ngstudio.sorting.data.Store.style.buy("$slot.$idx"); com.ngstudio.sorting.data.Store.style.equip(slot, idx.toInt())
        }
        com.ngstudio.sorting.ui.Nav.pendingTest = com.ngstudio.sorting.ui.Route.Game(world, level, i.getBooleanExtra("daily", false))
        if (com.ngstudio.sorting.ui.Nav.autoplay) com.ngstudio.sorting.ui.Nav.autoplayRoute = com.ngstudio.sorting.ui.Nav.pendingTest
    }

    override fun onPause() { super.onPause(); Audio.onPause() }
    override fun onResume() { super.onResume(); Audio.onResume(); com.ngstudio.sorting.data.InAppUpdate.check() }
}
