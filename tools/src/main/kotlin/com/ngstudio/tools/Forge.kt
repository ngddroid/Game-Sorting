package com.ngstudio.tools

import com.ngstudio.core.LEVELS_PER_WORLD
import com.ngstudio.core.Rng
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeCodec
import com.ngstudio.core.rope.RopeLevel
import com.ngstudio.core.sort.SortCodec
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

/** One finished level slot. */
class Slot(
    val level: Int,
    val tier: Int,
    val nova: Boolean,
    val params: String,
    val cand: Candidate,
    val pct: Double,
    val mds: Double,
    var par: Int = 0,
    var line: String = "",
)

class Forge(private val outDir: File, private val reportDir: File, threads: Int) {
    private val pool: ExecutorService = Executors.newFixedThreadPool(threads) { r ->
        Thread(null, r, "forge", 64L shl 20).apply { isDaemon = true }
    }

    private fun log(msg: String) = synchronized(this) { println(msg); System.out.flush() }

    private fun worldSeed(w: World) = (w.ordinal + 1) * 1_000_000_000_000L

    private fun paramsFor(w: World, t: Int): Any = when (w) {
        World.WATER -> Tiers.water[t]; World.NUT -> Tiers.nut[t]; World.BIRD -> Tiers.bird[t]; World.ROPE -> Tiers.rope[t]
        World.LOOP -> NewTiers.loop[t]; World.GOODS -> NewTiers.goods[t]; World.REEF -> ReefTiers.list[t]
    }

    private fun novaParams(w: World, t: Int): Any {
        val p = paramsFor(w, t)
        return when (p) {
            is SortParams -> if (p.k < Tiers.maxK.getValue(w)) p.copy(k = p.k + 1) else p
            is RopeParams -> if (p.ropes < Tiers.MAX_ROPES) p.copy(ropes = p.ropes + 1) else p
            is LoopParams -> if (p.k < NewTiers.MAX_LOOP_K) p.copy(k = p.k + 1) else p
            is GoodsParams -> if (p.shelves < NewTiers.MAX_SHELVES) p.copy(shelves = p.shelves + 1) else p
            is ReefParams -> if (p.triples < ReefTiers.MAX_TRIPLES) p.copy(triples = p.triples + 2) else p.copy(chaos = 1.0)
            else -> p
        }
    }

    private fun describe(p: Any) = when (p) { is SortParams -> p.describe(); is RopeParams -> p.describe(); is LoopParams -> p.describe(); is GoodsParams -> p.describe(); is ReefParams -> p.describe(); else -> "" }

    private fun candidate(w: World, p: Any, seed: Long): Candidate? = when (p) {
        is SortParams -> SortGen.candidate(w, p, seed)
        is RopeParams -> RopeGen.candidate(p, seed)
        is LoopParams -> LoopGen.candidate(p, seed)
        is GoodsParams -> GoodsGen.candidate(p, seed)
        is ReefParams -> ReefGen.candidate(p, seed)
        else -> null
    }

    /** Calibration: sorted raw hardness of [n] valid candidates for params [p]. */
    private fun calibrate(w: World, p: Any, seedBase: Long, n: Int): DoubleArray {
        val list = ArrayList<Double>()
        var next = 0L
        while (list.size < n && next < 12_000) {
            val tasks = (next until next + 320).map { i -> Callable { candidate(w, p, seedBase + i) } }
            next += 320
            list.addAll(pool.invokeAll(tasks).mapNotNull { it.get()?.raw })
        }
        check(list.size >= 40) { "calibration failed for ${w.id} ${describe(p)}: only ${list.size} valid" }
        return list.take(n).sorted().toDoubleArray()
    }

    private fun percentile(sorted: DoubleArray, x: Double): Double {
        var lo = 0; var hi = sorted.size
        while (lo < hi) { val m = (lo + hi) / 2; if (sorted[m] < x) lo = m + 1 else hi = m }
        var eq = lo
        while (eq < sorted.size && sorted[eq] == x) eq++
        return ((lo + eq) / 2.0) / sorted.size
    }

    /** Picks a candidate close to the target percentile (deterministic: sequential attempts). */
    private fun pickSlot(w: World, p: Any, calib: DoubleArray, target: Double, seedBase: Long, window: Double, maxAttempts: Int, used: Set<Long>): Pair<Candidate, Double> {
        var best: Candidate? = null
        var bestPct = 0.0
        var bestErr = Double.MAX_VALUE
        var valid = 0
        for (a in 0 until 6000) {
            if (valid >= maxAttempts) break
            val c = candidate(w, p, seedBase + a) ?: continue
            valid++
            if (c.hash in used) continue
            val pct = percentile(calib, c.raw)
            val err = abs(pct - target)
            if (err < bestErr) { best = c; bestPct = pct; bestErr = err }
            if (err <= window) break
        }
        checkNotNull(best) { "no candidate for ${w.id} ${describe(p)}" }
        return best to bestPct
    }

    private fun pickNova(w: World, p: Any, seedBase: Long, used: Set<Long>): Candidate {
        var best: Candidate? = null
        var count = 0
        var a = 0
        while (count < 24 && a < 6000) {
            val c = candidate(w, p, seedBase + a++) ?: continue
            if (c.hash in used) continue
            count++
            if (best == null || c.raw > best.raw) best = c
        }
        return checkNotNull(best) { "no nova for ${w.id}" }
    }

    fun run(w: World): List<Slot> {
        val t0 = System.currentTimeMillis()
        log("== ${w.id}: tutorials")
        val slots = ArrayList<Slot>()
        val used = HashSet<Long>()
        if (w == World.LOOP) {
            for ((i, l) in NewTutorials.loop(::log).withIndex()) {
                val c = Candidate("", null, null, 0.0, 0.0, l.toPos().hash(), loop = l)
                used.add(c.hash)
                slots.add(Slot(i + 1, -1, false, "tutorial", c, 0.0, 0.1 * (i + 1)).also { it.par = l.par })
            }
        } else if (w == World.REEF) {
            for ((i, l) in ReefGen.tutorials(::log).withIndex()) {
                val c = Candidate("", null, null, 0.0, 0.0, l.toPos().hash() xor (l.fishCount * 1_000_003L), reef = l)
                used.add(c.hash)
                slots.add(Slot(i + 1, -1, false, "tutorial", c, 0.0, 0.1 * (i + 1)).also { it.par = l.par })
            }
        } else if (w == World.GOODS) {
            for ((i, l) in NewTutorials.goods(::log).withIndex()) {
                val c = Candidate("", null, null, 0.0, 0.0, l.toPos().hash() xor (l.itemCount * 7919L), goods = l, goodsSolution = NewTutorials.bestSol[i])
                used.add(c.hash)
                slots.add(Slot(i + 1, -1, false, "tutorial", c, 0.0, 0.1 * (i + 1)).also { it.par = l.par })
            }
        } else if (w == World.ROPE) {
            val (levels, sols) = Tutorials.rope(::log)
            for ((i, l) in levels.withIndex()) {
                val c = Candidate("", null, l, 0.0, 0.0, 0L, sols[i])
                slots.add(Slot(i + 1, -1, false, "tutorial", c, 0.0, 0.1 * (i + 1)).also { it.par = l.par })
            }
        } else {
            val levels = Tutorials.sort(w, ::log)
            for ((i, l) in levels.withIndex()) {
                val c = Candidate("", l, null, 0.0, 0.0, l.toPos().hash())
                used.add(c.hash)
                slots.add(Slot(i + 1, -1, false, "tutorial", c, 0.0, 0.1 * (i + 1)).also { it.par = l.par })
            }
        }
        val starts = Tiers.tierStarts(w)
        val tiers = starts.size - 1
        var prevMean = slots.map { it.mds }.average()
        for (t in 0 until tiers) {
            val p = paramsFor(w, t)
            val calib = calibrate(w, p, worldSeed(w) + 900_000_000_000L + t * 10_000_000L, 160)
            val firstLevel = (starts[t] - 1) * 10 + 1
            log("== ${w.id} tier $t from L$firstLevel (${starts[t + 1] - starts[t]} rows): ${describe(p)}  calib raw ${"%.3f".format(calib.first())}..${"%.3f".format(calib.last())} median ${"%.3f".format(calib[calib.size / 2])}")
            val len = starts[t + 1] - starts[t]
            for (row in starts[t] until starts[t + 1]) {
                val j = row - starts[t]
                var qRow = if (len <= 1) 0.5 else 0.15 + 0.75 * j / (len - 1)
                var attempt = 0
                var rowSlots: List<Slot>
                while (true) {
                    val window = if (attempt == 0) 0.035 else 0.015
                    val maxA = if (attempt == 0) 60 else 200
                    val tasks = ArrayList<Callable<Slot>>()
                    for (pIdx in 1..10) {
                        val level = (row - 1) * 10 + pIdx
                        val seedBase = worldSeed(w) + level * 100_000L + attempt * 10_000L
                        if (pIdx == 10) {
                            val np = novaParams(w, t)
                            tasks.add(Callable {
                                val c = pickNova(w, np, seedBase, used)
                                Slot(level, t, true, describe(np), c, 1.0, 10.0 * t + 12.0)
                            })
                        } else {
                            val target = (qRow + Tiers.wave[pIdx - 1]).coerceIn(0.02, 0.98)
                            tasks.add(Callable {
                                val (c, pct) = pickSlot(w, p, calib, target, seedBase, window, maxA, used)
                                Slot(level, t, false, describe(p), c, pct, 10.0 * t + 10.0 * pct)
                            })
                        }
                    }
                    rowSlots = pool.invokeAll(tasks).map { it.get() }
                    val hashes = rowSlots.map { it.cand.hash }
                    val dup = hashes.size != hashes.toSet().size || hashes.any { it in used }
                    val mean = rowSlots.map { it.mds }.average()
                    if (!dup && mean > prevMean + 0.02) { prevMean = mean; break }
                    attempt++
                    qRow = (qRow + 0.02).coerceAtMost(0.97)
                    check(attempt < 40) { "row $row of ${w.id} cannot be made harder than the previous row" }
                }
                // final par / solution in parallel
                val parTasks = rowSlots.map { s ->
                    Callable {
                        if (s.cand.reef != null) {
                            s.par = ReefGen.par(s.cand.reef)
                        } else if (s.cand.loop != null) {
                            s.par = LoopGen.par(s.cand.loop)
                        } else if (s.cand.goods != null) {
                            s.par = s.cand.goodsSolution!!.size
                        } else if (s.cand.sort != null) {
                            val par = SortGen.par(s.cand.sort)
                            s.par = par
                        } else {
                            val sol = RopeGen.finalSolution(s.cand.rope!!, s.cand.solution!!)
                            s.par = sol.size
                            s.line = RopeGen.encodeSolution(sol)
                        }
                        s
                    }
                }
                pool.invokeAll(parTasks).forEach { it.get() }
                for (s in rowSlots) used.add(s.cand.hash)
                slots.addAll(rowSlots)
                if (row % 25 == 0) log("   ${w.id} row $row/500 done (L${row * 10}) mean=${"%.2f".format(prevMean)}  ${(System.currentTimeMillis() - t0) / 1000}s")
            }
        }
        check(slots.size == LEVELS_PER_WORLD)
        // encode with par and a 0..100 difficulty score
        val maxMds = slots.maxOf { it.mds }
        for (s in slots) {
            val score = (s.mds / maxMds * 100.0).toFloat()
            s.line = if (s.cand.reef != null) {
                com.ngstudio.core.reef.ReefCodec.encode(s.cand.reef.withParScore(s.par, score))
            } else if (s.cand.loop != null) {
                com.ngstudio.core.loop.LoopCodec.encode(s.cand.loop.withParScore(s.par, score))
            } else if (s.cand.goods != null) {
                com.ngstudio.core.goods.GoodsCodec.encode(s.cand.goods.withParScore(s.par, score)) + "|" + GoodsGen.encodeSolution(s.cand.goodsSolution!!)
            } else if (s.cand.sort != null) {
                SortCodec.encode(s.cand.sort.withParScore(s.par, score))
            } else {
                val solStr = if (s.line.isNotEmpty()) s.line else RopeGen.encodeSolution(s.cand.solution!!)
                RopeCodec.encode(s.cand.rope!!.withParScore(s.par, score)) + "|" + solStr
            }
        }
        outDir.mkdirs()
        writeLevels(w.id, slots.map { it.line })
        log("== ${w.id}: wrote ${slots.size} levels in ${(System.currentTimeMillis() - t0) / 1000}s")
        writeDaily(w, used)
        return slots
    }

    /** 366 medium-difficulty daily challenges per world. */
    private fun writeDaily(w: World, used: MutableSet<Long>) {
        val tier = (Tiers.tierCount(w) * 0.35).toInt()
        val p = paramsFor(w, tier)
        val rng = Rng(worldSeed(w) + 77)
        val tasks = (0 until 366).map { d ->
            val seedBase = worldSeed(w) + 500_000_000_000L + d * 10_000L
            Callable {
                var a = 0
                var c: Candidate? = null
                while (c == null) c = candidate(w, p, seedBase + a++)
                c
            }
        }
        val cands = pool.invokeAll(tasks).map { it.get() }
        val lines = cands.mapIndexed { i, c ->
            if (c.reef != null) com.ngstudio.core.reef.ReefCodec.encode(c.reef.withParScore(ReefGen.par(c.reef), 50f))
            else if (c.loop != null) com.ngstudio.core.loop.LoopCodec.encode(c.loop.withParScore(LoopGen.par(c.loop), 50f))
            else if (c.goods != null) com.ngstudio.core.goods.GoodsCodec.encode(c.goods.withParScore(c.goodsSolution!!.size, 50f)) + "|" + GoodsGen.encodeSolution(c.goodsSolution)
            else if (c.sort != null) SortCodec.encode(c.sort.withParScore(SortGen.par(c.sort), 50f))
            else {
                val sol = RopeGen.finalSolution(c.rope!!, c.solution!!)
                RopeCodec.encode(c.rope.withParScore(sol.size, 50f)) + "|" + RopeGen.encodeSolution(sol)
            }.also { if (i == 0) rng.nextInt(2) }
        }
        writeLevels("daily_${w.id}", lines)
        log("== ${w.id}: wrote 366 daily challenges (${describe(p)})")
    }

    /** Market lines carry a stored solution after the 6th field: it goes to tools/solutions, not into the app. */
    private fun writeLevels(name: String, lines: List<String>) {
        if (name.endsWith("goods")) {
            File(outDir, "$name.txt").writeText(lines.joinToString("\n") { it.split('|').take(6).joinToString("|") } + "\n")
            File("tools/solutions").mkdirs()
            File("tools/solutions/$name.txt").writeText(lines.joinToString("\n") { it.split('|').getOrElse(6) { "" } } + "\n")
        } else File(outDir, "$name.txt").writeText(lines.joinToString("\n") + "\n")
    }

    fun shutdown() = pool.shutdownNow()

    @Suppress("unused")
    private fun unusedRope(l: RopeLevel) = l
}
