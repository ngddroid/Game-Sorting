package com.ngstudio.lumosort

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.ui.LumoRoot
import com.ngstudio.lumosort.ui.Nav
import com.ngstudio.lumosort.ui.Route

class MainActivity : ComponentActivity() {
    private val updateLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // the system launch screen is plain white like the NG Studio intro after it: drop it at once
        if (savedInstanceState == null) Nav.systemSplash = true
        installSplashScreen().setOnExitAnimationListener { it.remove(); Nav.systemSplash = false }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.navigationBars())
        }
        if (BuildConfig.DEBUG) {
            readTestIntent(intent)
            // QA / test launches skip the studio intro
            if (Nav.top == Route.Studio && (Nav.pendingTest != null || intent?.hasExtra("screen") == true)) Nav.resetTo(Route.Splash)
        }
        val t0 = System.nanoTime()
        setContent { LumoRoot() }
        com.ngstudio.lumosort.data.InAppUpdate.attach(this, updateLauncher)
        if (com.ngstudio.lumosort.engine.GameView.PERF) window.decorView.post { android.util.Log.i("LumoPerf", "first frame posted ${(System.nanoTime() - t0) / 1000000}ms") }
    }

    override fun onDestroy() {
        com.ngstudio.lumosort.data.InAppUpdate.detach()
        super.onDestroy()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (BuildConfig.DEBUG) { readTestIntent(intent); com.ngstudio.lumosort.ui.Nav.pendingTest?.let { com.ngstudio.lumosort.ui.Nav.resetTo(com.ngstudio.lumosort.ui.Route.Home()); com.ngstudio.lumosort.ui.Nav.push(it); com.ngstudio.lumosort.ui.Nav.pendingTest = null } }
    }

    /** Debug only: `adb shell am start -n com.ngstudio.lumosort/.MainActivity --es world bird --ei level 12` */
    private fun readTestIntent(i: android.content.Intent?) {
        com.ngstudio.lumosort.ui.Nav.autoplay = false
        com.ngstudio.lumosort.ui.Nav.autoplayRoute = null
        val screen = i?.getStringExtra("screen")
        if (screen != null) {
            com.ngstudio.lumosort.data.Store.settings.setOnboarded()
            com.ngstudio.lumosort.ui.Nav.pendingTest = when {
                screen == "settings" -> com.ngstudio.lumosort.ui.Route.Settings
                screen.startsWith("legal:") -> com.ngstudio.lumosort.ui.Route.Legal(screen.substringAfter(':'))
                screen.startsWith("map:") -> com.ngstudio.lumosort.ui.Route.Map(com.ngstudio.core.World.fromId(screen.substringAfter(':')))
                screen.startsWith("home:") -> { com.ngstudio.lumosort.ui.Nav.resetTo(com.ngstudio.lumosort.ui.Route.Home(screen.substringAfter(':').toInt())); null }
                else -> null
            }
            return
        }
        val w = i?.getStringExtra("world") ?: return
        com.ngstudio.lumosort.engine.GameView.SPEED = i.getFloatExtra("speed", 1f)
        com.ngstudio.lumosort.engine.GameView.PERF = i.getBooleanExtra("perf", false)
        val level = i.getIntExtra("level", 1)
        com.ngstudio.lumosort.ui.Nav.autoplay = i.getBooleanExtra("autoplay", false)
        val world = runCatching { com.ngstudio.core.World.fromId(w) }.getOrNull() ?: return
        com.ngstudio.lumosort.data.Store.progress.getValue(world).unlock(level)
        com.ngstudio.lumosort.data.Store.settings.setOnboarded()
        if (i.getBooleanExtra("nointro", false)) com.ngstudio.lumosort.worlds.Mechanic.entries.forEach { com.ngstudio.lumosort.data.Store.flags.markSeen(it.key) }
        // e.g. --es style water.flask:1  (equip a Style Studio item for testing)
        i.getStringExtra("style")?.split(':')?.takeIf { it.size == 2 }?.let { (slot, idx) ->
            com.ngstudio.lumosort.data.Store.style.buy("$slot.$idx"); com.ngstudio.lumosort.data.Store.style.equip(slot, idx.toInt())
        }
        com.ngstudio.lumosort.ui.Nav.pendingTest = com.ngstudio.lumosort.ui.Route.Game(world, level, i.getBooleanExtra("daily", false))
        if (com.ngstudio.lumosort.ui.Nav.autoplay) com.ngstudio.lumosort.ui.Nav.autoplayRoute = com.ngstudio.lumosort.ui.Nav.pendingTest
    }

    override fun onPause() { super.onPause(); Audio.onPause() }
    override fun onResume() { super.onResume(); Audio.onResume(); com.ngstudio.lumosort.data.InAppUpdate.check() }
}
