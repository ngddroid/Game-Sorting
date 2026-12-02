package com.ngstudio.lumosort.data

import android.content.Context
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeCodec
import com.ngstudio.core.rope.RopeLevel
import com.ngstudio.core.sort.SortCodec
import com.ngstudio.core.sort.SortLevel
import java.time.LocalDate

/** Worlds hidden from the home screen (their code and levels stay in the app). Remove a world here to show it again. */
val hiddenWorlds: Set<World> = setOf(World.LOOP, World.REEF)

/** Worlds shown on the home screen, in display order. */
val shownWorlds: List<World> = World.entries.filter { it !in hiddenWorlds }

/** Loads the generated level files from assets. */
object Levels {
    private val main = HashMap<World, List<String>>()
    private val daily = HashMap<World, List<String>>()
    @Volatile var ready = false; private set

    fun preload(ctx: Context) {
        for (w in World.entries) {
            main[w] = read(ctx, "levels/${w.id}.txt")
            daily[w] = read(ctx, "levels/daily_${w.id}.txt")
        }
        ready = true
    }

    private fun read(ctx: Context, path: String): List<String> =
        runCatching { ctx.assets.open(path).bufferedReader().readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())

    fun count(w: World) = main[w]?.size ?: 0

    fun line(w: World, level: Int, isDaily: Boolean = false): String {
        val list = if (isDaily) daily[w] else main[w]
        require(!list.isNullOrEmpty()) { "levels not loaded" }
        return if (isDaily) list[(level - 1).mod(list.size)] else list[(level - 1).coerceIn(0, list.size - 1)]
    }

    fun sort(w: World, level: Int, isDaily: Boolean = false): SortLevel = SortCodec.decode(line(w, level, isDaily))
    fun rope(w: World, level: Int, isDaily: Boolean = false): RopeLevel = RopeCodec.decode(line(w, level, isDaily))
    fun loop(w: World, level: Int, isDaily: Boolean = false) = com.ngstudio.core.loop.LoopCodec.decode(line(w, level, isDaily))
    fun goods(w: World, level: Int, isDaily: Boolean = false) = com.ngstudio.core.goods.GoodsCodec.decode(line(w, level, isDaily))
    fun reef(w: World, level: Int, isDaily: Boolean = false) = com.ngstudio.core.reef.ReefCodec.decode(line(w, level, isDaily))

    /** Daily challenge index for a date (1-based, wraps the 366 pool). */
    fun dailyIndex(d: LocalDate = LocalDate.now()): Int = (d.toEpochDay() % 366).toInt() + 1
}

/** Rewarded ads abstraction. Debug builds simulate an ad; release has none until an SDK is added. */
interface AdGateway {
    val available: Boolean
}

object FakeAds : AdGateway { override val available = true }
object NoAds : AdGateway { override val available = false }

/** Achievements: id, title, description, target, reward coins, progress provider. */
class Achievement(val id: String, val title: String, val desc: String, val target: Int, val reward: Int, val progress: () -> Int)

object Achievements {
    val all: List<Achievement> by lazy {
        val list = ArrayList<Achievement>()
        val names = mapOf(World.WATER to "Aqua Lab", World.BIRD to "Nest Grove", World.NUT to "Bolt Forge", World.ROPE to "Knot Harbor",
            World.LOOP to "Candy Loop", World.GOODS to "Lantern Market", World.REEF to "Bubble Reef")
        for (w in shownWorlds) {
            for ((t, r) in listOf(10 to 50, 50 to 100, 100 to 200, 250 to 300, 500 to 500, 1000 to 800)) {
                list.add(Achievement("${w.id}.$t", "${names[w]} ×$t", "Finish $t levels in ${names[w]}", t, r) { Store.progress.getValue(w).completedCount })
            }
        }
        list.add(Achievement("stars.100", "Star Collector", "Earn 100 stars", 100, 150) { Store.totalStars() })
        list.add(Achievement("stars.1000", "Galaxy of Stars", "Earn 1,000 stars", 1000, 600) { Store.totalStars() })
        list.add(Achievement("perfect.25", "Flawless", "Get 3 stars on 25 levels", 25, 150) { Store.stats.perfect })
        list.add(Achievement("perfect.250", "Perfectionist", "Get 3 stars on 250 levels", 250, 500) { Store.stats.perfect })
        list.add(Achievement("nova.10", "Nova Hunter", "Beat 10 Nova levels", 10, 200) { Store.stats.novas })
        list.add(Achievement("nova.100", "Supernova", "Beat 100 Nova levels", 100, 700) { Store.stats.novas })
        list.add(Achievement("noundo.50", "No Going Back", "Win 50 levels without undo", 50, 250) { Store.stats.noUndo })
        list.add(Achievement("daily.7", "Daily Habit", "Finish 7 daily challenges", 7, 150) { Store.stats.dailies })
        list.add(Achievement("daily.30", "Devoted", "Finish 30 daily challenges", 30, 400) { Store.stats.dailies })
        list.add(Achievement("all4", "World Traveller", "Finish level 10 in every world", shownWorlds.size, 300) {
            shownWorlds.count { Store.progress.getValue(it).isCompleted(10) }
        })
        list.add(Achievement("moves.10000", "Busy Hands", "Make 10,000 moves", 10000, 300) { Store.stats.moves })
        list.add(Achievement("time.3600", "Hour of Calm", "Play for one hour", 3600, 200) { Store.stats.playSeconds })
        list
    }

    fun claimable() = all.count { !Store.flags.claimed(it.id) && it.progress() >= it.target }
}

/** Cosmetic catalog for the Style tab. Slot ids are read by the renderers. */
class StyleItem(val slot: String, val index: Int, val name: String, val price: Int) {
    val id get() = "$slot.$index"
}

object StyleCatalog {
    const val WATER_FLASK = "water.flask"
    const val WATER_SCENE = "water.scene"
    const val BIRD_SCENE = "bird.scene"
    const val NUT_FINISH = "nut.finish"
    const val NUT_SCENE = "nut.scene"
    const val ROPE_STYLE = "rope.style"
    const val ROPE_SCENE = "rope.scene"
    const val LOOP_SCENE = "loop.scene"
    const val GOODS_SCENE = "goods.scene"
    const val REEF_SCENE = "reef.scene"

    val items: Map<World, List<StyleItem>> = mapOf(
        World.WATER to listOf(
            StyleItem(WATER_FLASK, 0, "Classic Tube", 0), StyleItem(WATER_FLASK, 1, "Round Flask", 400), StyleItem(WATER_FLASK, 2, "Potion Bottle", 700),
            StyleItem(WATER_SCENE, 0, "Lagoon Lab", 0), StyleItem(WATER_SCENE, 1, "Midnight Reef", 500), StyleItem(WATER_SCENE, 2, "Aurora Ice", 900),
        ),
        World.BIRD to listOf(
            StyleItem(BIRD_SCENE, 0, "Dawn Meadow", 0), StyleItem(BIRD_SCENE, 1, "Cherry Blossom", 500), StyleItem(BIRD_SCENE, 2, "Snowy Pines", 800),
        ),
        World.NUT to listOf(
            StyleItem(NUT_FINISH, 0, "Candy Gloss", 0), StyleItem(NUT_FINISH, 1, "Polished Chrome", 600), StyleItem(NUT_FINISH, 2, "Gemstone", 1000),
            StyleItem(NUT_SCENE, 0, "Teal Workshop", 0), StyleItem(NUT_SCENE, 1, "Copper Forge", 500),
        ),
        World.ROPE to listOf(
            StyleItem(ROPE_STYLE, 0, "Twisted Cotton", 0), StyleItem(ROPE_STYLE, 1, "Braided Cord", 500), StyleItem(ROPE_STYLE, 2, "Neon Glow", 900),
            StyleItem(ROPE_SCENE, 0, "Sunset Harbor", 0), StyleItem(ROPE_SCENE, 1, "Moonlit Pier", 600),
        ),
        World.LOOP to listOf(StyleItem(LOOP_SCENE, 0, "Candy Factory", 0), StyleItem(LOOP_SCENE, 1, "Midnight Sweets", 600)),
        World.GOODS to listOf(StyleItem(GOODS_SCENE, 0, "Lantern Market", 0), StyleItem(GOODS_SCENE, 1, "Festival Night", 600)),
        World.REEF to listOf(StyleItem(REEF_SCENE, 0, "Coral Lagoon", 0), StyleItem(REEF_SCENE, 1, "Twilight Deep", 600)),
    )
}
