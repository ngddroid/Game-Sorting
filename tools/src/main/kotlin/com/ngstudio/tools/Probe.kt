package com.ngstudio.tools

import com.ngstudio.core.goods.GoodsCodec
import com.ngstudio.core.goods.GoodsLevel
import com.ngstudio.core.goods.GoodsSolver
import com.ngstudio.core.loop.LoopCodec
import com.ngstudio.core.loop.LoopLevel
import com.ngstudio.core.loop.LoopSolver
import com.ngstudio.core.reef.ReefCodec
import com.ngstudio.core.reef.ReefSolver
import com.ngstudio.core.sort.Locks
import java.io.File

/**
 * Runs the in-game solver setup (same extra jar / spare shelf and budgets as the app) on chosen levels
 * and reports time, peak heap and whether a move was found. Usage: probe <loop|goods|reef> <budget> <level...>
 */
fun probe(args: List<String>) {
    val file = args[0]; val world = file.removePrefix("daily_"); val budget = args[1].toInt()
    val levels = args.drop(2).flatMap { a -> if ('-' in a) { val (x, y) = a.split('-').map(String::toInt); (x..y).toList() } else listOf(a.toInt()) }
    val lines = File("app/src/main/assets/levels/$file.txt").readLines().filter { it.isNotBlank() }
    val rt = Runtime.getRuntime()
    var fails = 0
    for (lv in levels) {
        val line = lines[lv - 1]
        System.gc(); val before = rt.totalMemory() - rt.freeMemory()
        var peak = before
        val sampler = Thread { while (!Thread.currentThread().isInterrupted) { peak = maxOf(peak, rt.totalMemory() - rt.freeMemory()); try { Thread.sleep(5) } catch (_: InterruptedException) { break } } }
        sampler.isDaemon = true; sampler.start()
        val t0 = System.nanoTime()
        val (found, info) = when (world) {
            "loop" -> {
                val raw = LoopCodec.decode(line)
                val l = LoopLevel(raw.capacity, raw.belt, raw.jars + listOf(IntArray(0)), raw.locks + intArrayOf(Locks.make(Locks.BOOSTER, 0)), raw.par, raw.score)
                val r = LoopSolver.hint(l.toPos(), budget)
                (r.moves != null) to "nodes=${r.nodes} exhausted=${r.exhausted} len=${r.moves?.size}"
            }
            "goods" -> {
                val raw = GoodsCodec.decode(line)
                val l = GoodsLevel(raw.shelves + listOf(listOf(IntArray(3) { -1 })), raw.locks + intArrayOf(GoodsLevel.SPARE), raw.hiddenBack, raw.par, raw.score)
                val r = when (System.getenv("MODE")) { "full" -> GoodsSolver.hint(l.toPos(), budget); "open" -> GoodsSolver.smart(l.toPos(), budget, pruned = false); "noise" -> { var res = GoodsSolver.smart(l.toPos(), budget); var k = 1; val tries = System.getenv("TRIES").toInt(); val amp = System.getenv("AMP").toInt(); while (res.moves == null && k <= tries) { res = GoodsSolver.smart(l.toPos(), budget / tries, seed = k.toLong(), noise = amp); k++ }; res }; else -> GoodsSolver.smart(l.toPos(), budget) }
                val ok = r.moves?.let { GoodsSolver.replay(l, it) } ?: false
                (r.moves != null) to "nodes=${r.nodes} exhausted=${r.exhausted} len=${r.moves?.size} par=${raw.par} replay=$ok"
            }
            "water", "bird", "nut" -> {
                val raw = com.ngstudio.core.sort.SortCodec.decode(line)
                val l = com.ngstudio.core.sort.SortLevel(raw.kind, raw.capacity, raw.tubes + listOf(IntArray(0)), raw.locks + intArrayOf(Locks.make(Locks.BOOSTER, 0)), raw.par, raw.score)
                var r = com.ngstudio.core.sort.SortSolver.best(l.toPos(), budget, 3)
                if (!r.solved) r = com.ngstudio.core.sort.SortSolver.dfs(l.toPos(), budget * 3)
                (r.moves != null) to "nodes=${r.nodes} exhausted=${r.exhausted} len=${r.moves?.size}"
            }
            else -> {
                val raw = ReefCodec.decode(line)
                val r = ReefSolver.solve(raw.toPos(), budget)
                (r.moves != null) to "nodes=${r.nodes} exhausted=${r.exhausted} len=${r.moves?.size}"
            }
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        sampler.interrupt(); sampler.join()
        if (!found) fails++
        println("$world L$lv ${if (found) "OK  " else "FAIL"} ${ms}ms peak=${(peak - before) / 1_048_576}MB $info")
    }
    println("fails=$fails/${levels.size}")
}
