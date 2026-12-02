package com.ngstudio.lumosort.data

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ngstudio.core.World
import com.ngstudio.lumosort.BuildConfig

/**
 * Firebase Analytics + Crashlytics in one place.
 *
 * Both follow Settings → "Share usage & crash data" ([Settings.shareData], on by default). Turning it off stops
 * collection immediately and wipes the analytics instance id. Nothing here sends names, emails or device ids:
 * only game events (world, level, stars, moves…) and crash reports.
 */
object Telemetry {
    private var fa: FirebaseAnalytics? = null

    fun init(ctx: Context) {
        fa = runCatching { FirebaseAnalytics.getInstance(ctx) }.getOrNull()
        applyConsent()
        runCatching {
            fa?.setUserProperty("build_type", if (BuildConfig.DEBUG) "debug" else "release")
            FirebaseCrashlytics.getInstance().setCustomKey("build_type", if (BuildConfig.DEBUG) "debug" else "release")
        }
    }

    /** Call after the setting changes. */
    fun applyConsent() {
        val on = Store.settings.shareData
        runCatching {
            fa?.setAnalyticsCollectionEnabled(on)
            if (!on) fa?.resetAnalyticsData()
            FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = on
        }
    }

    private fun log(name: String, vararg params: Pair<String, Any>) {
        val a = fa ?: return
        if (!Store.settings.shareData) return
        val b = Bundle()
        for ((k, v) in params) when (v) {
            is Int -> b.putLong(k, v.toLong())
            is Long -> b.putLong(k, v)
            is Double -> b.putDouble(k, v)
            is Boolean -> b.putString(k, if (v) "yes" else "no")
            else -> b.putString(k, v.toString())
        }
        runCatching { a.logEvent(name, b) }
    }

    // ---------------- game events ----------------
    fun levelStart(world: World, level: Int, daily: Boolean) {
        log(FirebaseAnalytics.Event.LEVEL_START, FirebaseAnalytics.Param.LEVEL_NAME to "${world.id}_$level", "world" to world.id, "level" to level, "daily" to daily)
        // crash reports show where the player was
        runCatching {
            val c = FirebaseCrashlytics.getInstance()
            c.setCustomKey("world", world.id); c.setCustomKey("level", level); c.setCustomKey("daily", daily)
        }
    }

    fun levelEnd(world: World, level: Int, daily: Boolean, stars: Int, moves: Int, par: Int, usedUndo: Boolean, usedHint: Boolean, firstClear: Boolean) =
        log(FirebaseAnalytics.Event.LEVEL_END, FirebaseAnalytics.Param.LEVEL_NAME to "${world.id}_$level", FirebaseAnalytics.Param.SUCCESS to "yes",
            "world" to world.id, "level" to level, "daily" to daily, "stars" to stars, "moves" to moves, "par" to par,
            "used_undo" to usedUndo, "used_hint" to usedHint, "first_clear" to firstClear)

    fun levelRestart(world: World, level: Int, moves: Int) = log("level_restart", "world" to world.id, "level" to level, "moves" to moves)
    fun deadEnd(world: World, level: Int, moves: Int) = log("level_dead_end", "world" to world.id, "level" to level, "moves" to moves)
    fun booster(world: World, level: Int, kind: String) = log("booster_use", "world" to world.id, "level" to level, "booster" to kind)

    fun earnCoins(amount: Int, source: String) =
        log(FirebaseAnalytics.Event.EARN_VIRTUAL_CURRENCY, FirebaseAnalytics.Param.VIRTUAL_CURRENCY_NAME to "coins", FirebaseAnalytics.Param.VALUE to amount, "source" to source)

    fun spendCoins(amount: Int, item: String) =
        log(FirebaseAnalytics.Event.SPEND_VIRTUAL_CURRENCY, FirebaseAnalytics.Param.VIRTUAL_CURRENCY_NAME to "coins", FirebaseAnalytics.Param.VALUE to amount, FirebaseAnalytics.Param.ITEM_NAME to item)

    fun tutorialBegin() = log(FirebaseAnalytics.Event.TUTORIAL_BEGIN)
    fun tutorialComplete() = log(FirebaseAnalytics.Event.TUTORIAL_COMPLETE)
    fun achievement(id: String) = log(FirebaseAnalytics.Event.UNLOCK_ACHIEVEMENT, FirebaseAnalytics.Param.ACHIEVEMENT_ID to id)
    fun reminder(on: Boolean, from: String) = log("daily_reminder", "enabled" to on, "from" to from)
    fun screen(name: String) = log(FirebaseAnalytics.Event.SCREEN_VIEW, FirebaseAnalytics.Param.SCREEN_NAME to name)
}
