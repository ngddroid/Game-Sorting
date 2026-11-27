package com.ngstudio.tools

import com.ngstudio.core.World
import java.io.File

object Report {
    fun write(w: World, slots: List<Slot>, dir: File) {
        dir.mkdirs()
        val csv = StringBuilder("level,row,tier,nova,params,par,stuck_rate,percentile,mds\n")
        for (s in slots) {
            csv.append("${s.level},${(s.level - 1) / 10 + 1},${s.tier},${s.nova},\"${s.params}\",${s.par},${"%.3f".format(s.cand.stuck)},${"%.3f".format(s.pct)},${"%.2f".format(s.mds)}\n")
        }
        File(dir, "report_${w.id}.csv").writeText(csv.toString())
        // per-tier summary
        val md = StringBuilder("# ${w.id} levels\n\n| Tier | From level | Parameters | Mean par | Mean stuck rate |\n|---|---|---|---|---|\n")
        for ((t, group) in slots.filter { it.tier >= 0 && !it.nova }.groupBy { it.tier }.toSortedMap()) {
            md.append("| $t | ${group.first().level} | ${group.first().params} | ${"%.1f".format(group.map { it.par }.average())} | ${"%.2f".format(group.map { it.cand.stuck }.average())} |\n")
        }
        File(dir, "summary_${w.id}.md").writeText(md.toString())
    }

    /** SVG chart of the row-average difficulty score for each world. */
    fun chart(dir: File) {
        val colors = mapOf("water" to "#2EC4B6", "bird" to "#FF6B6B", "nut" to "#FFC23D", "rope" to "#8E5CFF")
        val sb = StringBuilder("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 420" font-family="sans-serif"><rect width="1000" height="420" fill="#1B0B3B"/>""")
        sb.append("""<text x="20" y="28" fill="#fff" font-size="18">Row-average difficulty score (0–100) by level, all worlds</text>""")
        var legendX = 20
        for ((name, col) in colors) {
            val f = File(dir, "report_$name.csv")
            if (!f.exists()) continue
            val mds = f.readLines().drop(1).map { it.split(',').last().toDouble() }
            val max = mds.maxOrNull() ?: 1.0
            val rows = mds.chunked(10).map { it.average() / max * 100 }
            val pts = rows.mapIndexed { i, v -> "${40 + i * 1.9},${390 - v * 3.4}" }.joinToString(" ")
            sb.append("""<polyline fill="none" stroke="$col" stroke-width="2" points="$pts"/>""")
            sb.append("""<rect x="$legendX" y="40" width="14" height="14" fill="$col"/><text x="${legendX + 20}" y="52" fill="#fff" font-size="13">$name</text>""")
            legendX += 110
        }
        sb.append("""<text x="40" y="410" fill="#aaa" font-size="11">level 1</text><text x="930" y="410" fill="#aaa" font-size="11">level 5000</text></svg>""")
        File(dir, "difficulty_chart.svg").writeText(sb.toString())
    }
}
