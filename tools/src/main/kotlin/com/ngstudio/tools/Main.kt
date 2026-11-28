package com.ngstudio.tools

import com.ngstudio.core.LongSet
import com.ngstudio.core.World
import com.ngstudio.core.rope.RopeBoard
import com.ngstudio.core.rope.RopeCodec
import com.ngstudio.core.rope.RopeSolver
import com.ngstudio.core.sort.Piece
import com.ngstudio.core.sort.SortCodec
import com.ngstudio.core.sort.SortSolver
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.system.exitProcess

private val LEVEL_DIR = File("app/src/main/assets/levels")
private val REPORT_DIR = File("tools/out")

fun main(args: Array<String>) {
    val cmd = args.firstOrNull() ?: "help"
    when (cmd) {
        "levels" -> generate(args.drop(1))
        "validate" -> exitProcess(if (validate()) 0 else 1)
        "calib" -> calib(World.fromId(args[1]))
        "tutorials" -> { for (w in listOf(World.WATER, World.BIRD, World.NUT)) { val t0 = System.currentTimeMillis(); Tutorials.sort(w) { println(it) }; println("${w.id} ${System.currentTimeMillis() - t0}ms") } }
        "retutor" -> retutor(World.fromId(args[1]))
        "probe" -> probe(args.drop(1))
        "tutorials2" -> { NewTutorials.loop { println(it) }; NewTutorials.goods { println(it) }; ReefGen.tutorials { println(it) } }
        "relayer" -> relayer(args.getOrNull(1) == "write")
        else -> println("usage: levels [water bird nut rope] | validate | calib <world>")
    }
}

/**
 * Knot Harbor stacking rule (a rope can't be lifted while another rope lies on top of it; a moved rope goes on top):
 * re-checks every rope level. A stored solution that is still legal is kept; otherwise the solver finds a new one and
 * par follows its length. `relayer` only reports; `relayer write` also rewrites the level files.
 */
private fun relayer(write: Boolean) {
    val threads = Runtime.getRuntime().availableProcessors()
    val pool = Executors.newFixedThreadPool(threads)
    for (name in listOf("rope.txt", "daily_rope.txt")) {
        val f = File(LEVEL_DIR, name)
        val lines = f.readLines().filter { it.isNotBlank() }
        val out = arrayOfNulls<String>(lines.size)
        val status = IntArray(lines.size) // 0 kept, 1 new solution, 2 unsolved
        val oldPar = IntArray(lines.size); val newPar = IntArray(lines.size)
        val tasks = lines.mapIndexed { i, line ->
            Callable {
                val parts = line.split('|')
                val l = RopeCodec.decode(line)
                val sol = RopeGen.decodeSolution(parts.getOrElse(9) { "" })
                oldPar[i] = l.par
                if (RopeSolver.replay(l, sol)) { out[i] = line; newPar[i] = l.par; return@Callable }
                var found: IntArray? = null
                for ((budget, w) in listOf(20_000 to 3, 80_000 to 2, 200_000 to 1)) {
                    val r = RopeSolver.best(RopeBoard.from(l), budget, w)
                    val m = r.moves
                    if (m != null && RopeSolver.replay(l, m)) { found = m; break }
                }
                if (found == null) { status[i] = 2; out[i] = line; newPar[i] = l.par; return@Callable }
                status[i] = 1; newPar[i] = found.size
                out[i] = RopeCodec.encode(l.withParScore(found.size, l.score)) + "|" + RopeGen.encodeSolution(found)
            }
        }
        pool.invokeAll(tasks).forEach { it.get() }
        val changed = status.count { it == 1 }; val failed = status.indices.filter { status[it] == 2 }
        val up = status.indices.filter { status[it] == 1 && newPar[it] > oldPar[it] }
        println("$name: ${lines.size} levels, ${lines.size - changed - failed.size} unchanged, $changed new solutions " +
            "(${up.size} need more moves, max +${up.maxOfOrNull { newPar[it] - oldPar[it] } ?: 0}), ${failed.size} unsolved")
        if (up.isNotEmpty()) println("  more moves at levels: " + up.take(40).joinToString(" ") { "L${it + 1}:${oldPar[it]}->${newPar[it]}" } + if (up.size > 40) " …" else "")
        if (failed.isNotEmpty()) println("  UNSOLVED: " + failed.take(60).joinToString(" ") { "L${it + 1}" })
        if (write && failed.isEmpty()) { f.writeText(out.joinToString("\n") + "\n"); println("  wrote $name") }
        else if (write) println("  NOT written ($name has unsolved levels)")
    }
    pool.shutdown()
}

private fun generate(worldArgs: List<String>) {
    val worlds = if (worldArgs.isEmpty()) World.entries.toList() else worldArgs.map { World.fromId(it) }
    val threads = Runtime.getRuntime().availableProcessors()
    val forge = Forge(LEVEL_DIR, REPORT_DIR, threads)
    val start = System.currentTimeMillis()
    val runners = worlds.map { w ->
        Thread(null, {
            val slots = forge.run(w)
            Report.write(w, slots, REPORT_DIR)
        }, "world-${w.id}", 64L shl 20)
    }
    runners.forEach { it.start() }
    runners.forEach { it.join() }
    forge.shutdown()
    Report.chart(REPORT_DIR)
    println("ALL DONE in ${(System.currentTimeMillis() - start) / 1000}s")
}

/** Quick look at the tier table: valid rate and hardness per tier (no files written). */
private fun calib(w: World) {
    val starts = Tiers.tierStarts(w)
    for (t in 0 until starts.size - 1) {
        val p: Any = when (w) { World.WATER -> Tiers.water[t]; World.NUT -> Tiers.nut[t]; World.BIRD -> Tiers.bird[t]; World.ROPE -> Tiers.rope[t]; World.LOOP -> NewTiers.loop[t]; World.GOODS -> NewTiers.goods[t]; World.REEF -> ReefTiers.list[t] }
        val t0 = System.currentTimeMillis()
        val pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())
        val res = pool.invokeAll((0 until 60).map { i ->
            Callable {
                when (p) {
                    is SortParams -> SortGen.candidate(w, p, 123_456L + t * 1000 + i)
                    is RopeParams -> RopeGen.candidate(p, 123_456L + t * 1000 + i)
                    is LoopParams -> LoopGen.candidate(p, 123_456L + t * 1000 + i)
                    is GoodsParams -> GoodsGen.candidate(p, 123_456L + t * 1000 + i)
                    is ReefParams -> ReefGen.candidate(p, 123_456L + t * 1000 + i)
                    else -> null
                }
            }
        }).mapNotNull { it.get() }
        pool.shutdown()
        val ms = System.currentTimeMillis() - t0
        val desc = when (p) { is SortParams -> p.describe(); is RopeParams -> p.describe(); is LoopParams -> p.describe(); is GoodsParams -> p.describe(); is ReefParams -> p.describe(); else -> "" }
        println("tier $t L${(starts[t] - 1) * 10 + 1}: $desc valid=${res.size}/60 stuck=${"%.2f".format(res.map { it.stuck }.average())} raw=${"%.3f".format(res.map { it.raw }.average())} ${ms}ms")
    }
}

/** Re-checks every shipped level from the asset files. */
fun validate(): Boolean {
    var ok = true
    val threads = Runtime.getRuntime().availableProcessors()
    val pool = Executors.newFixedThreadPool(threads) { r -> Thread(null, r, "val", 64L shl 20).apply { isDaemon = true } }
    for (w in World.entries) {
        val file = File(LEVEL_DIR, "${w.id}.txt")
        if (!file.exists()) { println("MISSING ${file.path}"); ok = false; continue }
        val lines = file.readLines().filter { it.isNotBlank() }
        val goodsSolutions = if (w == World.GOODS) File("tools/solutions/goods.txt").readLines() else emptyList()
        val errors = java.util.Collections.synchronizedList(ArrayList<String>())
        if (lines.size != 5000) errors.add("expected 5000 levels, found ${lines.size}")
        val seen = LongSet()
        val scores = DoubleArray(lines.size)
        val firstMechanic = HashMap<String, Int>()
        for ((i, line) in lines.withIndex()) {
            val lv = i + 1
            if (w == World.LOOP) {
                val l = com.ngstudio.core.loop.LoopCodec.decode(line)
                scores[i] = l.score.toDouble()
                if (!seen.add(l.toPos().hash())) errors.add("L$lv duplicate")
                if (l.jarCount > 10 || l.capacity > 6) errors.add("L$lv layout too big")
                for (t in l.jars) if (t.isNotEmpty() && Piece.hidden(t.last())) errors.add("L$lv mystery piece on top")
                if (l.hasHidden) firstMechanic.putIfAbsent("mystery candy", lv)
                if (l.hasLock) firstMechanic.putIfAbsent("sealed jar", lv)
                if (l.capacity > 4) firstMechanic.putIfAbsent("tall jars", lv)
            } else if (w == World.REEF) {
                val l = com.ngstudio.core.reef.ReefCodec.decode(line)
                scores[i] = l.score.toDouble()
                if (!seen.add(l.toPos().hash() xor (l.fishCount * 1_000_003L))) errors.add("L$lv duplicate")
                val counts = HashMap<Int, Int>()
                for (s in l.spots) for (b in s) for (f in b) counts[f] = (counts[f] ?: 0) + 1
                val need = HashMap<Int, Int>()
                for (o in l.orders) need[o] = (need[o] ?: 0) + 3
                if (counts != need) errors.add("L$lv fish do not match the requests")
                if (l.spots.size > 12 || l.spots.any { s -> s.any { it.size > 4 } }) errors.add("L$lv layout too big")
                if (l.hiddenDeep) firstMechanic.putIfAbsent("hidden deep bubbles", lv)
                if (l.maxDepth > 1) firstMechanic.putIfAbsent("deep bubbles", lv)
                if (l.tray < 6) firstMechanic.putIfAbsent("smaller tray", lv)
            } else if (w == World.GOODS) {
                val l = com.ngstudio.core.goods.GoodsCodec.decode(line)
                scores[i] = l.score.toDouble()
                if (!seen.add(l.toPos().hash())) errors.add("L$lv duplicate")
                if (l.shelfCount > 12) errors.add("L$lv too many shelves")
                val counts = HashMap<Int, Int>()
                for (sh in l.shelves) for (layer in sh) for (t in layer) if (t >= 0) counts[t] = (counts[t] ?: 0) + 1
                if (counts.values.any { it % 3 != 0 }) errors.add("L$lv item count not a multiple of 3")
                if (l.hiddenBack) firstMechanic.putIfAbsent("hidden stock", lv)
                if (l.hasLock) firstMechanic.putIfAbsent("padlocked cubby", lv)
                if (l.maxLayers > 2) firstMechanic.putIfAbsent("deep stock (3+ layers)", lv)
            } else if (w == World.ROPE) {
                val l = RopeCodec.decode(line)
                scores[i] = l.score.toDouble()
                if (!seen.add(RopeBoard.from(l).hash() xor (l.cols * 31L + l.rows))) errors.add("L$lv duplicate")
                if (l.cols > 6 || l.rows > 8) errors.add("L$lv grid too big")
                if (l.hasFixed) firstMechanic.putIfAbsent("fixed screws", lv)
                if (l.hasThreePeg) firstMechanic.putIfAbsent("three-peg ropes", lv)
                if (l.hasShort) firstMechanic.putIfAbsent("short ropes", lv)
                if (l.hasRocks) firstMechanic.putIfAbsent("rocks", lv)
            } else {
                val l = SortCodec.decode(line)
                scores[i] = l.score.toDouble()
                if (!seen.add(l.toPos().hash())) errors.add("L$lv duplicate")
                if (l.tubeCount > 18 || l.capacity > 6) errors.add("L$lv layout too big")
                for (t in l.tubes) if (t.isNotEmpty() && Piece.hidden(t.last())) errors.add("L$lv mystery piece on top")
                if (l.hasHidden) firstMechanic.putIfAbsent("mystery", lv)
                if (l.hasColorLock) firstMechanic.putIfAbsent("color lock", lv)
                if (l.hasSleep) firstMechanic.putIfAbsent("sleepy birds", lv)
                if (l.hasFlockLock) firstMechanic.putIfAbsent("vines", lv)
                if (l.capacity > 4) firstMechanic.putIfAbsent("capacity ${l.capacity}", lv)
                if (l.capacity > 5) firstMechanic.putIfAbsent("capacity 6", lv)
            }
        }
        // solvability, in parallel
        val tasks = lines.mapIndexed { i, line ->
            Callable {
                val lv = i + 1
                if (w == World.LOOP) {
                    val l = com.ngstudio.core.loop.LoopCodec.decode(line)
                    val pos = l.toPos()
                    if (pos.isWon()) errors.add("L$lv already solved")
                    var r = com.ngstudio.core.loop.LoopSolver.dfs(pos, 400_000)
                    if (!r.solved) r = com.ngstudio.core.loop.LoopSolver.best(pos, 400_000, 6)
                    if (!r.solved) errors.add("L$lv NOT proven solvable")
                    else if (!com.ngstudio.core.loop.LoopSolver.replay(pos, r.moves!!)) errors.add("L$lv solution replay failed")
                    if (lv <= 10 && !LoopGen.deadEndFree(pos)) errors.add("L$lv tutorial has a dead end")
                } else if (w == World.REEF) {
                    val l = com.ngstudio.core.reef.ReefCodec.decode(line)
                    val pos = l.toPos()
                    if (pos.isWon()) errors.add("L$lv already solved")
                    val r = com.ngstudio.core.reef.ReefSolver.solve(pos, 400_000)
                    if (!r.solved) errors.add("L$lv NOT proven solvable")
                    else if (!com.ngstudio.core.reef.ReefSolver.replay(l, r.moves!!)) errors.add("L$lv solution replay failed")
                    if (lv <= 10 && !ReefGen.tutorialSafe(l)) errors.add("L$lv tutorial: a simulated player got stuck")
                } else if (w == World.GOODS) {
                    val l = com.ngstudio.core.goods.GoodsCodec.decode(line)
                    val pos = l.toPos()
                    if (pos.isWon()) errors.add("L$lv already solved")
                    val sol = GoodsGen.decodeSolution(goodsSolutions.getOrElse(i) { "" })
                    if (!GoodsGen.replay(l, sol)) errors.add("L$lv stored solution does not replay")
                    if (sol.size != l.par) errors.add("L$lv par mismatch")
                    if (lv <= 10 && !GoodsGen.tutorialSafe(l)) errors.add("L$lv tutorial: a simulated player got stuck")
                } else if (w == World.ROPE) {
                    val parts = line.split('|')
                    val l = RopeCodec.decode(line)
                    if (RopeBoard.from(l).isSolved()) errors.add("L$lv already solved")
                    val sol = RopeGen.decodeSolution(parts.getOrElse(9) { "" })
                    if (!RopeSolver.replay(l, sol)) errors.add("L$lv stored solution does not replay")
                    if (sol.size != l.par) errors.add("L$lv par mismatch")
                } else {
                    val l = SortCodec.decode(line)
                    val pos = l.toPos()
                    if (pos.isWon()) errors.add("L$lv already solved")
                    var r = SortSolver.dfs(pos, 400_000)
                    if (!r.solved) r = SortSolver.best(pos, 400_000, 6)
                    if (!r.solved) errors.add("L$lv NOT proven solvable")
                    else if (!SortSolver.replay(pos, r.moves!!)) errors.add("L$lv solution replay failed")
                    if (lv <= 10 && !SortSolver.isDeadEndFree(pos)) errors.add("L$lv tutorial has a dead end")
                }
                Unit
            }
        }
        pool.invokeAll(tasks).forEach { it.get() }
        // rows: strictly increasing mean difficulty
        var prev = -1.0
        var rowFails = 0
        for (row in 0 until lines.size / 10) {
            val m = (0 until 10).map { scores[row * 10 + it] }.average()
            if (m <= prev) { rowFails++; if (rowFails < 5) errors.add("row ${row + 1} not harder than row $row") }
            prev = m
        }
        for ((name, lv) in firstMechanic) if (lv <= 10) errors.add("mechanic '$name' appears in tutorial level $lv")
        println("${w.id}: ${lines.size} levels, ${errors.size} problems; row-increase failures: $rowFails")
        println("   first appearance: " + firstMechanic.entries.sortedBy { it.value }.joinToString { "${it.key} L${it.value}" })
        errors.take(20).forEach { println("   ! $it") }
        if (errors.isNotEmpty()) ok = false
        // daily
        val daily = File(LEVEL_DIR, "daily_${w.id}.txt")
        if (!daily.exists() || daily.readLines().count { it.isNotBlank() } != 366) { println("   ! daily pool missing or wrong size"); ok = false }
    }
    pool.shutdownNow()
    println(if (ok) "VALIDATION PASSED" else "VALIDATION FAILED")
    return ok
}


/** Regenerates levels 1-10 of a world in place (the rest of the file is kept). */
private fun retutor(w: World) {
    val f = File(LEVEL_DIR, "${w.id}.txt")
    val lines = f.readLines().filter { it.isNotBlank() }.toMutableList()
    when (w) {
        World.GOODS -> {
            val tl = NewTutorials.goods { println(it) }
            val solFile = File("tools/solutions/goods.txt")
            val sols = solFile.readLines().toMutableList()
            for (i in 0 until 10) {
                lines[i] = com.ngstudio.core.goods.GoodsCodec.encode(tl[i])
                sols[i] = GoodsGen.encodeSolution(NewTutorials.bestSol[i]!!)
            }
            solFile.writeText(sols.joinToString("\n") + "\n")
        }
        World.REEF -> { val tl = ReefGen.tutorials { println(it) }; for (i in 0 until 10) lines[i] = com.ngstudio.core.reef.ReefCodec.encode(tl[i]) }
        World.LOOP -> { val tl = NewTutorials.loop { println(it) }; for (i in 0 until 10) lines[i] = com.ngstudio.core.loop.LoopCodec.encode(tl[i]) }
        else -> error("not supported")
    }
    f.writeText(lines.joinToString("\n") + "\n")
    println("replaced levels 1-10 of ${w.id}")
}
