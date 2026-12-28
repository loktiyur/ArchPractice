package spike.viewer

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.awt.Component
import java.awt.Point
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlin.math.ceil

/** Frame statistics in milliseconds. `intervals` are frame-to-frame times; `work` is frame start to code-view draw end. */
data class Stats(val count: Int, val mean: Double, val p50: Double, val p95: Double, val p99: Double, val max: Double, val over: Int, val overMs: Double) {
    override fun toString() =
        "count=%d mean=%.2f p50=%.2f p95=%.2f p99=%.2f max=%.2f over%.1fms=%d".format(count, mean, p50, p95, p99, max, overMs, over)

    companion object {
        /** Nearest-rank percentiles. */
        fun of(valuesMs: List<Double>, overMs: Double = 25.0): Stats {
            if (valuesMs.isEmpty()) return Stats(0, 0.0, 0.0, 0.0, 0.0, 0.0, 0, overMs)
            val s = valuesMs.sorted()
            fun p(q: Double) = s[(ceil(q * s.size).toInt() - 1).coerceIn(0, s.size - 1)]
            return Stats(s.size, s.average(), p(0.50), p(0.95), p(0.99), s.last(), s.count { it > overMs }, overMs)
        }
    }
}

data class FrameRecording(val intervals: Stats, val work: Stats) {
    /** Throttled (occluded or inactive window): frames come at about 3 per second, so the run says nothing. */
    val valid get() = intervals.count > 0 && intervals.p50 < 20.0
    override fun toString() =
        "  intervals: $intervals\n  work:      $work\n  valid:     ${if (valid) "yes" else "INVALID (median interval %.0f ms: window throttled by macOS)".format(intervals.p50)}"
}

/** Times each highlighter on the same text: 2 warm-up runs, then 5 measured runs. */
fun highlighterBenchmark(text: String, path: String): String = buildString {
    for (h in listOf(LibraryHighlighter, HandTokenizer)) {
        val times = (1..7).map {
            val t0 = System.nanoTime()
            val spans = h.highlight(text, Lang.of(path))
            ((System.nanoTime() - t0) / 1e6) to spans.size
        }
        val measured = times.drop(2).map { it.first }.sorted()
        appendLine("highlighter ${h.name}: first run %.1f ms, warm median %.1f ms, min %.1f ms, spans %d".format(
            times.first().first, measured[measured.size / 2], measured.first(), times.last().second))
    }
}

/**
 * Runs [script] while a `withFrameNanos` loop records every frame. Must be called from a coroutine that has
 * Compose's frame clock (e.g. `rememberCoroutineScope()` or `LaunchedEffect`).
 */
suspend fun recordFrames(script: suspend () -> Unit): FrameRecording = coroutineScope {
    val intervals = ArrayList<Double>(2048)
    val work = ArrayList<Double>(2048)
    val recorder = launch {
        var lastFrame = -1L
        var lastStart = -1L
        while (isActive) {
            withFrameNanos { frameNanos ->
                val now = System.nanoTime()
                if (lastFrame >= 0) intervals += (frameNanos - lastFrame) / 1e6
                // The previous frame's work: from its start until its code-view draw finished.
                val drawEnd = DrawProbe.lastDrawEndNanos
                if (lastStart >= 0 && drawEnd > lastStart) work += (drawEnd - lastStart) / 1e6
                lastFrame = frameNanos
                lastStart = now
                DrawProbe.tick.longValue = frameNanos
            }
        }
    }
    withFrameNanos { } // start aligned with a frame
    script()
    withFrameNanos { }
    recorder.cancel()
    FrameRecording(Stats.of(intervals), Stats.of(work))
}

suspend fun awaitFrames(n: Int) = repeat(n) { withFrameNanos { } }

/** Waits (up to [maxWaitMs]) until frames arrive at full rate again; returns false if the window stays throttled. */
suspend fun awaitUnthrottled(maxWaitMs: Long = 60_000): Boolean {
    val deadline = System.currentTimeMillis() + maxWaitMs
    while (System.currentTimeMillis() < deadline) {
        val t0 = System.nanoTime()
        awaitFrames(10)
        if ((System.nanoTime() - t0) / 1e6 / 10 < 20.0) return true
    }
    return false
}

/** Writes the report to stdout and to a timestamped file under [dir]. */
fun writeReport(dir: File, name: String, text: String): File {
    dir.mkdirs()
    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    val f = File(dir, "$name-$stamp.txt")
    f.writeText(text)
    println(text)
    println("Report written to ${f.absolutePath}")
    return f
}

fun environment(): String = buildString {
    appendLine("os=${System.getProperty("os.name")} ${System.getProperty("os.version")} arch=${System.getProperty("os.arch")}")
    appendLine("java=${System.getProperty("java.vendor")} ${System.getProperty("java.runtime.version")}")
    appendLine("skiko.vsync.enabled=${System.getProperty("skiko.vsync.enabled") ?: "(default: true)"}")
    appendLine("refreshRate=${java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate} Hz")
}

// ---- Synthetic input and the system clipboard (for the selection self-test) ----

object Awt {
    private val queue get() = Toolkit.getDefaultToolkit().systemEventQueue
    private val clipboard get() = Toolkit.getDefaultToolkit().systemClipboard

    fun setClipboard(text: String) = clipboard.setContents(StringSelection(text), null)

    fun readClipboard(): String? = runCatching { clipboard.getData(DataFlavor.stringFlavor) as String }.getOrNull()

    /** The component that Compose listens on, under a point given in window content coordinates (AWT points). */
    private fun target(frame: JFrame, x: Int, y: Int): Pair<Component, Point> {
        val pane = frame.contentPane
        val c = SwingUtilities.getDeepestComponentAt(pane, x, y) ?: pane
        return c to SwingUtilities.convertPoint(pane, x, y, c)
    }

    fun click(frame: JFrame, x: Int, y: Int, shift: Boolean = false) {
        val (c, p) = target(frame, x, y)
        val mods = InputEvent.BUTTON1_DOWN_MASK or (if (shift) InputEvent.SHIFT_DOWN_MASK else 0)
        val t = System.currentTimeMillis()
        queue.postEvent(MouseEvent(c, MouseEvent.MOUSE_MOVED, t, if (shift) InputEvent.SHIFT_DOWN_MASK else 0, p.x, p.y, 0, false, MouseEvent.NOBUTTON))
        queue.postEvent(MouseEvent(c, MouseEvent.MOUSE_PRESSED, t + 1, mods, p.x, p.y, 1, false, MouseEvent.BUTTON1))
        queue.postEvent(MouseEvent(c, MouseEvent.MOUSE_RELEASED, t + 2, mods and InputEvent.BUTTON1_DOWN_MASK.inv(), p.x, p.y, 1, false, MouseEvent.BUTTON1))
        queue.postEvent(MouseEvent(c, MouseEvent.MOUSE_CLICKED, t + 3, mods and InputEvent.BUTTON1_DOWN_MASK.inv(), p.x, p.y, 1, false, MouseEvent.BUTTON1))
    }

    fun press(frame: JFrame, x: Int, y: Int) = mouse(frame, MouseEvent.MOUSE_PRESSED, x, y, InputEvent.BUTTON1_DOWN_MASK, 1)
    fun drag(frame: JFrame, x: Int, y: Int) = mouse(frame, MouseEvent.MOUSE_DRAGGED, x, y, InputEvent.BUTTON1_DOWN_MASK, 0)
    fun release(frame: JFrame, x: Int, y: Int) = mouse(frame, MouseEvent.MOUSE_RELEASED, x, y, 0, 1)

    private fun mouse(frame: JFrame, id: Int, x: Int, y: Int, mods: Int, clicks: Int) {
        // Coordinates may lie outside the window (dragging past the bottom edge): use the canvas under the window centre.
        val pane = frame.contentPane
        val c = SwingUtilities.getDeepestComponentAt(pane, pane.width / 2, pane.height / 2) ?: pane
        val p = SwingUtilities.convertPoint(pane, x, y, c)
        queue.postEvent(MouseEvent(c, id, System.currentTimeMillis(), mods, p.x, p.y, clicks, false, MouseEvent.BUTTON1))
    }

    /**
     * Cmd+<key>. AWT routes key events only to the focus owner, and the window is often inactive while the script runs
     * (macOS does not let an app activate itself), so the events go straight to the key listeners Compose installed.
     */
    fun cmd(frame: JFrame, keyCode: Int, char: Char) {
        val listeners = generateSequence(target(frame, frame.contentPane.width / 2, frame.contentPane.height / 2).first) { it.parent }
            .flatMap { comp -> comp.keyListeners.map { comp to it } }.toList()
        val t = System.currentTimeMillis()
        val meta = InputEvent.META_DOWN_MASK
        for ((comp, l) in listeners) {
            l.keyPressed(KeyEvent(comp, KeyEvent.KEY_PRESSED, t, meta, KeyEvent.VK_META, KeyEvent.CHAR_UNDEFINED))
            l.keyPressed(KeyEvent(comp, KeyEvent.KEY_PRESSED, t + 1, meta, keyCode, char))
            l.keyReleased(KeyEvent(comp, KeyEvent.KEY_RELEASED, t + 2, meta, keyCode, char))
            l.keyReleased(KeyEvent(comp, KeyEvent.KEY_RELEASED, t + 3, 0, KeyEvent.VK_META, KeyEvent.CHAR_UNDEFINED))
        }
        if (listeners.isEmpty()) System.err.println("no key listeners found")
    }

    fun describe(frame: JFrame): String {
        val c = target(frame, frame.contentPane.width / 2, frame.contentPane.height / 2).first
        return generateSequence(c) { it.parent }.joinToString(" <- ") { "${it.javaClass.simpleName}(keyL=${it.keyListeners.size})" }
    }
}

/** Compares the clipboard with the file, byte by byte (UTF-8), and describes the difference. */
fun compareCopy(expected: String, actual: String?): String {
    if (actual == null) return "FAIL: clipboard empty or not text"
    if (actual == SENTINEL) return "FAIL: nothing was copied (clipboard still holds the sentinel)"
    val e = expected.toByteArray(Charsets.UTF_8)
    val a = actual.toByteArray(Charsets.UTF_8)
    if (e.contentEquals(a)) return "PASS: byte-identical (${a.size} bytes, ${expected.count { it == '\n' }} newlines)"
    val firstDiff = (0 until minOf(actual.length, expected.length)).firstOrNull { actual[it] != expected[it] } ?: minOf(actual.length, expected.length)
    val lineOfDiff = expected.substring(0, minOf(firstDiff, expected.length)).count { it == '\n' } + 1
    val onlyTrailingNewline = expected.trimEnd('\n') == actual.trimEnd('\n')
    return buildString {
        append("FAIL: expected ${e.size} bytes / ${expected.lines().size} lines, got ${a.size} bytes / ${actual.lines().size} lines; ")
        append("first difference at char $firstDiff (line $lineOfDiff)")
        if (onlyTrailingNewline) append("; differs only in trailing newlines")
        append("; got starts with: ${actual.take(60).replace("\n", "\\n").replace("\t", "\\t")}")
    }
}

const val SENTINEL = "<<spike-clipboard-sentinel>>"

suspend fun settle(ms: Long = 300) {
    delay(ms)
    awaitFrames(3)
}
