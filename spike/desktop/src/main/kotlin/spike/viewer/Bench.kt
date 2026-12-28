package spike.viewer

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density

/**
 * Headless benchmark: renders each variant offscreen with `ImageComposeScene` (CPU raster, no window, no vsync)
 * and scrolls it top to bottom in the same steps as the windowed script. Not throttled by macOS, so it is
 * repeatable, but it measures Skia's CPU rasteriser, not the Metal path the window uses. Use it to compare variants.
 */
fun runBench(): String = buildString {
    appendLine("# M2.1 headless benchmark (ImageComposeScene, 2200x1600 px at density 2, CPU raster)")
    append(environment())
    val text = Sample.read(Sample.BIG_JAVA)
    val file = render(Sample.BIG_JAVA, text, LibraryHighlighter)
    appendLine("file=${file.path} lines=${file.lines.size}")
    appendLine("Each frame: scroll by a fixed step (600 steps top->bottom), then render(); times in ms.")
    for (v in Variant.entries) {
        repeat(2) { run ->
            val list = LazyListState()
            val scroll = ScrollState(0)
            val t0 = System.nanoTime()
            val scene = ImageComposeScene(2200, 1600, Density(2f)) {
                if (v == Variant.A) LazyCodeView(file, list) else SingleTextCodeView(file, scroll, textField = v == Variant.C)
            }
            var clock = 0L
            scene.render(clock)
            scene.render(16_666_667L.also { clock = it }) // second frame: scrollbars, sizes settle
            val openMs = (System.nanoTime() - t0) / 1e6
            val total = if (v == Variant.A) 36f * file.lines.size - 1600f else scroll.maxValue.toFloat()
            val step = total / 600
            val frames = ArrayList<Double>(600)
            repeat(600) {
                val s = System.nanoTime()
                if (v == Variant.A) list.dispatchRawDelta(step) else scroll.dispatchRawDelta(step)
                clock += 16_666_667L
                scene.render(clock)
                frames += (System.nanoTime() - s) / 1e6
            }
            val atEnd = if (v == Variant.A) !list.canScrollForward else scroll.value >= scroll.maxValue - 1
            scene.close()
            appendLine("${v.label} run ${run + 1}: open+2 frames %.1f ms; scroll frames: ${Stats.of(frames, overMs = 16.7)}; reached end=$atEnd".format(openMs))
        }
    }
}

/** Renders a few screens offscreen to PNG files, to check highlighting, gutter alignment and Markdown by eye. */
fun runSnapshots(dir: java.io.File) {
    dir.mkdirs()
    fun shot(name: String, w: Int = 1600, h: Int = 1000, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(w, h, Density(2f)) {
            androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.lightColorScheme()) {
                androidx.compose.material3.Surface { content() }
            }
        }
        // Several frames with pauses: the Markdown renderer parses on a background dispatcher.
        var t = 0L
        repeat(10) { scene.render(t); t += 16_666_667L; Thread.sleep(50) }
        val png = scene.render(t).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
        java.io.File(dir, "$name.png").writeBytes(png)
        scene.close()
    }
    val pyPath = "billing-worker/billing/invoices/core.py"
    for (h in listOf(LibraryHighlighter, HandTokenizer)) {
        val tag = if (h == LibraryHighlighter) "lib" else "hand"
        val java = render(Sample.BIG_JAVA, Sample.read(Sample.BIG_JAVA), h)
        val py = render(pyPath, Sample.read(pyPath), h)
        shot("java-A-$tag") { LazyCodeView(java, LazyListState()) }
        shot("java-B-$tag") { SingleTextCodeView(java, ScrollState(0), textField = false) }
        if (h == LibraryHighlighter) shot("java-B-bottom") { SingleTextCodeView(java, ScrollState(10_000_000), textField = false) }
        shot("python-A-$tag") { LazyCodeView(py, LazyListState()) }
    }
    val long = render(Sample.LONG_LINE_JAVA, Sample.read(Sample.LONG_LINE_JAVA), LibraryHighlighter)
    shot("longline-A") { LazyCodeView(long, LazyListState()) }
    shot("longline-C") { SingleTextCodeView(long, ScrollState(0), textField = true) }
    shot("tree") { FileTree(Sample.paths, Sample.BIG_JAVA) {} }
    shot("markdown", h = 1600) { com.mikepenz.markdown.m3.Markdown(Sample.taskMarkdown()) }
    println("Snapshots written to ${dir.absolutePath}")
}
