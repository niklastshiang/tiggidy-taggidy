package ng.tshia.tiggidytaggidy.spike.colours

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import java.io.File
import ng.tshia.tiggidytaggidy.shell.theme.toOklch
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Runs every way over the covers in `work/covers` and writes `work/report.html` (each cover beside
 * a small song view in each way's colours, light and dark) and `work/summary.md` (the numbers of
 * RESULTS.md). Not a test of anything: Robolectric's native graphics decode the covers and run
 * androidx.palette on this computer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportTest {
    private val work = File(System.getProperty("spike.work"))

    private fun hex(argb: Int) = "#%06X".format(argb and 0xFFFFFF)

    private fun view(roles: Roles, label: String, fails: Int): String {
        fun c(role: String) = hex(roles.getValue(role))
        return """
            <div class="view" style="background:${c("background")};color:${c("onBackground")}">
              <div class="t" style="color:${c("primary")}">Song title</div>
              <div class="a">Artist</div>
              <div class="v" style="color:${c("onSurfaceVariant")}">9 of 11 · $label</div>
              <div class="card" style="background:${c("primaryContainer")};color:${c("onSurface")}">
                First line of the lyrics<br><span style="color:${c("onSurfaceVariant")}">second line</span>
                <span class="pill" style="background:${c("primary")};color:${c("onPrimary")}">0:39</span>
              </div>
              <div class="row" style="background:${c("surfaceContainer")};color:${c("onSurface")}">Album
                <span style="color:${c("onSurfaceVariant")}">Mezzanine</span></div>
              <div class="row" style="background:${c("surfaceContainerHigh")};color:${c("onSurface")}">Genre
                <span class="pill" style="background:${c("secondaryContainer")};color:${c("onSecondaryContainer")}">Trip Hop</span></div>
              <div class="f">${if (fails == 0) "every pair ≥ 4.5" else "<b>$fails pairs below 4.5</b>"}</div>
            </div>"""
    }

    @Test
    fun report() {
        val files = File(work, "covers").listFiles()!!.sortedBy { it.name }
        val html = StringBuilder(HEAD)
        val failing = ways.associate { it.id to mutableMapOf<String, MutableList<Double>>() }
        val failedCovers = ways.associate { it.id to mutableSetOf<String>() }
        val failedMaterial = ways.associate { it.id to mutableSetOf<String>() }
        val noColour = ways.associate { it.id to mutableListOf<String>() }
        val lowest = ways.associate { it.id to mutableListOf<Double>() }
        val seeds = StringBuilder("| Cover | " + ways.joinToString(" | ") { it.id } + " |\n")
        seeds.append("|---|" + ways.joinToString("") { "---|" } + "\n")
        for (file in files) {
            val cover = BitmapFactory.decodeFile(file.path)
            val name = file.nameWithoutExtension
            html.append("<h2>$name</h2><div class=\"line\"><img src=\"covers/${file.name}\">")
            seeds.append("| $name |")
            for (way in ways) {
                val outcome = way.make(cover)
                if (outcome.seed == null) noColour.getValue(way.id) += name
                val seed = outcome.seed
                seeds.append(
                    if (seed == null) " none |"
                    else " ${hex(seed)}, hue ${"%.0f".format(Color(seed).toOklch().h)} |"
                )
                html.append("<div class=\"way\"><div class=\"n\">${way.name}")
                html.append(
                    if (seed == null) " · no colour, the app's scheme</div>"
                    else " · <span class=\"seed\" style=\"background:${hex(seed)}\"></span></div>"
                )
                for ((roles, dark) in listOf(outcome.light to false, outcome.dark to true)) {
                    val all = contrasts(roles, dark)
                    lowest.getValue(way.id) += all.minOf { it.second }
                    val short = all.filter { it.second < ENOUGH }
                    for ((pair, ratio) in short) {
                        val key = "${pair.text}/${pair.on}, ${if (dark) "dark" else "light"}"
                        failing.getValue(way.id).getOrPut(key) { mutableListOf() } += ratio
                        failedCovers.getValue(way.id) += name
                        if (!pair.own) failedMaterial.getValue(way.id) += name
                    }
                    html.append(view(roles, if (dark) "dark" else "light", short.size))
                }
                html.append("</div>")
            }
            seeds.append("\n")
            html.append("</div>")
        }
        html.append("</body></html>")
        File(work, "report.html").writeText(html.toString())

        val summary = StringBuilder()
        summary.append("| Way | Covers without a colour | Covers with one of Material's pairs below 4.5 | Covers with any pair below 4.5 | Lowest contrast | Pairs below 4.5 (how many schemes, lowest) |\n|---|---|---|---|---|---|\n")
        for (way in ways) {
            val pairs =
                failing.getValue(way.id).entries.sortedBy { it.key }.joinToString("; ") {
                    "${it.key}: ${it.value.size}, ${"%.2f".format(it.value.min())}"
                }
            summary.append(
                "| ${way.name} | ${noColour.getValue(way.id).size} (${noColour.getValue(way.id).joinToString()}) | " +
                    "${failedMaterial.getValue(way.id).size} of ${files.size} | " +
                    "${failedCovers.getValue(way.id).size} of ${files.size} | " +
                    "${"%.2f".format(lowest.getValue(way.id).min())} | ${pairs.ifEmpty { "none" }} |\n"
            )
        }
        summary.append("\n").append(seeds)
        File(work, "summary.md").writeText(summary.toString())
        println(summary)
    }

    /** How the own tones hold their contrast on any hue a cover can have: every tenth of a degree. */
    @Test
    fun everyHue() {
        var lowest = Double.MAX_VALUE
        var where = ""
        val short = mutableMapOf<String, Int>()
        for (tenth in 0 until 3600) {
            for (dark in listOf(false, true)) {
                val scheme = ng.tshia.tiggidytaggidy.shell.theme.schemeFor(tenth / 10.0, dark)
                for ((pair, ratio) in contrasts(rolesOf(scheme), dark)) {
                    if (ratio < lowest) {
                        lowest = ratio
                        where = "${pair.text}/${pair.on} at ${tenth / 10.0}, dark=$dark"
                    }
                    if (ratio < ENOUGH) short.merge("${pair.text}/${pair.on}, dark=$dark", 1, Int::plus)
                }
            }
        }
        val text = "lowest ${"%.3f".format(lowest)} ($where); below 4.5: ${short.ifEmpty { "none" }}"
        File(work, "every-hue.txt").writeText(text)
    }

    private companion object {
        const val HEAD =
            """<!DOCTYPE html><html><head><meta charset="utf-8"><title>Cover colours</title><style>
body{font-family:sans-serif;background:#888;margin:16px}
h2{margin:18px 0 6px;color:#fff}
.line{display:flex;gap:12px;align-items:flex-start;flex-wrap:wrap}
img{width:220px;height:220px;border-radius:0 0 24px 24px}
.way{display:flex;flex-wrap:wrap;gap:6px;width:420px}
.n{width:100%;font-size:12px;color:#fff}
.seed{display:inline-block;width:28px;height:12px;border:1px solid #fff}
.view{width:190px;padding:10px;border-radius:14px;font-size:12px}
.t{font-size:24px;font-weight:800}.a{font-size:15px}.v{margin:4px 0}
.card{border-radius:16px;padding:8px;margin:6px 0;font-size:14px}
.row{border-radius:6px;padding:6px 8px;margin-top:3px;display:flex;justify-content:space-between}
.pill{border-radius:99px;padding:1px 8px;font-size:11px}.f{margin-top:6px;font-size:11px}
</style></head><body>
"""
    }
}
