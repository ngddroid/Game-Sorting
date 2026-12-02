package com.ngstudio.lumosort

import android.app.Application
import com.ngstudio.lumosort.audio.Audio
import com.ngstudio.lumosort.audio.Haptics
import com.ngstudio.lumosort.data.Levels
import com.ngstudio.lumosort.data.Store
import com.ngstudio.lumosort.ui.Fonts
import kotlin.concurrent.thread

class LumoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val t0 = System.nanoTime()
        Store.init(this)
        val t1 = System.nanoTime()
        Fonts.init(assets)
        val t2 = System.nanoTime()
        Audio.init(this)
        val t3 = System.nanoTime()
        Haptics.init(this)
        runCatching { com.ngstudio.lumosort.data.Reminder.sync(this) }
        com.ngstudio.lumosort.data.Telemetry.init(this)
        com.ngstudio.lumosort.data.Push.init(this)
        com.ngstudio.lumosort.engine.Sprites.init(assets)
        if (com.ngstudio.lumosort.engine.GameView.PERF) android.util.Log.i("LumoPerf", "app store ${(t1 - t0) / 1000000}ms fonts ${(t2 - t1) / 1000000}ms audio ${(t3 - t2) / 1000000}ms")
        // Warm the font cache off the main thread so the first frame doesn't block on font loading.
        thread(name = "font-warmup") {
            runCatching {
                val r = androidx.compose.ui.text.font.createFontFamilyResolver(this)
                val W = androidx.compose.ui.text.font.FontWeight
                for (wt in listOf(W.Medium, W.SemiBold, W.Bold)) r.resolve(Fonts.display, wt)
                for (wt in listOf(W.Normal, W.SemiBold, W.Bold, W.ExtraBold)) r.resolve(Fonts.body, wt)
            }
        }
        thread(name = "levels-preload") { Levels.preload(this) }
    }
}
