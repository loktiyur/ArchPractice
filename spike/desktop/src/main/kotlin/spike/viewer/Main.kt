package spike.viewer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mikepenz.markdown.m3.Markdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.event.KeyEvent
import java.io.File
import javax.swing.JFrame
import kotlin.system.exitProcess

data class Options(val measure: Boolean, val copyTest: Boolean, val noVsync: Boolean, val variant: Variant, val out: File)

fun parse(args: Array<String>) = Options(
    measure = "--measure" in args,
    copyTest = "--copytest" in args,
    noVsync = "--no-vsync" in args,
    variant = if ("--variant=B" in args) Variant.B else Variant.A,
    out = File(args.firstOrNull { it.startsWith("--out=") }?.removePrefix("--out=") ?: "build/measure"),
)

fun main(args: Array<String>) {
    val options = parse(args)
    System.setProperty("spike.args", args.joinToString(" "))
    if ("--snapshots" in args) {
        runSnapshots(File(options.out, "snapshots"))
        exitProcess(0)
    }
    if ("--bench" in args) {
        writeReport(options.out, "bench", runBench())
        exitProcess(0)
    }
    // Must be set before the first window: vsync off shows the real frame cost instead of the 60 Hz cadence.
    if (options.noVsync) System.setProperty("skiko.vsync.enabled", "false")
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "ArchPractice spike M2.1: code viewer",
            state = rememberWindowState(width = 1400.dp, height = 900.dp),
        ) {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Surface { App(options, window) }
            }
        }
    }
}

/** UI state; the measurement script drives the same fields as the buttons. */
class ViewerState(initial: Variant) {
    var path by mutableStateOf(Sample.BIG_JAVA)
    var variant by mutableStateOf(initial)
    var highlighter by mutableStateOf<SyntaxHighlighter>(LibraryHighlighter)
    var showTask by mutableStateOf(false)
    var file by mutableStateOf<RenderedFile?>(null)
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)
    var generation by mutableStateOf(0) // bumping it recreates the code view (fresh selection state)
    var codeBounds = Rect.Zero // in window pixels
    val listStates = HashMap<String, LazyListState>()
    val scrollStates = HashMap<String, ScrollState>()
    fun listState() = listStates.getOrPut(path) { LazyListState() }
    fun scrollState() = scrollStates.getOrPut(path) { ScrollState(0) }
}

@Composable
fun App(options: Options, frame: JFrame) {
    val state = remember { ViewerState(options.variant) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    LaunchedEffect(state.path, state.highlighter) {
        val path = state.path
        val h = state.highlighter
        state.file = withContext(Dispatchers.Default) { render(path, Sample.read(path), h) }
    }
    LaunchedEffect(Unit) {
        if (options.measure || options.copyTest) keepInFront(frame)
        if (options.measure) {
            state.busy = true
            val report = runMeasurement(state, density, options)
            writeReport(options.out, if (options.noVsync) "measure-novsync" else "measure-vsync", report)
            exitProcess(0)
        }
        if (options.copyTest) {
            state.busy = true
            // A crash inside Compose's selection code can leave the scene stuck: give up after 3 minutes.
            Thread { Thread.sleep(180_000); log("watchdog: copy test did not finish"); exitProcess(2) }.apply { isDaemon = true }.start()
            val report = selectionTest(state, frame, density, File(options.out, "copytest-progress.txt"))
            writeReport(options.out, "copytest", report)
            exitProcess(0)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Toolbar(state) { action ->
            scope.launch {
                state.busy = true
                try {
                    when (action) {
                        "measure" -> writeReport(options.out, "measure-ui", runMeasurement(state, density, options)).also {
                            state.status = "Measurement written to ${it.path}"
                        }
                        "copytest" -> {
                            val r = selectionTest(state, frame, density, File(options.out, "copytest-progress.txt"))
                            state.status = r.lines().joinToString("  |  ")
                            writeReport(options.out, "copytest-ui", r)
                        }
                    }
                } finally {
                    state.busy = false
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.weight(1f)) {
            FileTree(Sample.paths, selected = state.path, modifier = Modifier.width(300.dp).fillMaxHeight()) {
                state.path = it; state.showTask = false
            }
            VerticalDivider()
            Box(Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { state.codeBounds = it.boundsInWindow() }) {
                val file = state.file
                when {
                    state.showTask -> TaskText()
                    file == null || file.path != state.path -> Text("Loading…", Modifier.padding(16.dp))
                    else -> key(state.generation, state.variant, file) {
                        if (state.variant == Variant.A) LazyCodeView(file, state.listState())
                        else SingleTextCodeView(file, state.scrollState(), textField = state.variant == Variant.C)
                    }
                }
            }
        }
        HorizontalDivider()
        val f = state.file
        Text(
            text = (if (f != null) "${f.path}  ·  ${f.lines.size} lines  ·  ${state.highlighter.name}: " +
                "highlight %.1f ms, build %.1f ms".format(f.highlightMillis, f.buildMillis) else "") +
                (if (state.status.isNotEmpty()) "  ·  ${state.status}" else ""),
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().background(Color(0xFFF7F7F7)).padding(horizontal = 12.dp, vertical = 4.dp),
            maxLines = 2,
        )
    }
    DrawProbeBox(Modifier.size(1.dp))
    }
}

@Composable
private fun Toolbar(state: ViewerState, onAction: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp)) {
        for (v in Variant.entries) {
            Toggle(v.label, state.variant == v && !state.showTask) { state.variant = v; state.showTask = false }
        }
        Spacer(Modifier.width(16.dp))
        for (h in listOf(LibraryHighlighter, HandTokenizer)) {
            Toggle(h.name, state.highlighter == h) { state.highlighter = h }
        }
        Spacer(Modifier.width(16.dp))
        Toggle("Task text (Markdown)", state.showTask) { state.showTask = !state.showTask }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { onAction("copytest") }, enabled = !state.busy) { Text("Copy self-test") }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = { onAction("measure") }, enabled = !state.busy) { Text("Measure") }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    val m = Modifier.padding(end = 6.dp)
    if (on) Button(onClick, m) { Text(label) } else OutlinedButton(onClick, m) { Text(label) }
}

@Composable
fun FileTree(paths: List<String>, selected: String, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    val roots = remember(paths) { buildTree(paths) }
    var expanded by remember { mutableStateOf(allDirPaths(roots)) }
    val rows = remember(roots, expanded) { visibleRows(roots, expanded) }
    LazyColumn(modifier.background(Color(0xFFFAFAFA))) {
        items(rows, key = { it.node.path }) { row ->
            val n = row.node
            Text(
                text = (if (n.isDir) (if (n.path in expanded) "▾ " else "▸ ") else "   ") + n.name,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (n.path == selected) Color(0xFFDCE6F7) else Color.Transparent)
                    .clickable { if (n.isDir) expanded = if (n.path in expanded) expanded - n.path else expanded + n.path else onOpen(n.path) }
                    .padding(start = (8 + row.depth * 14).dp, top = 3.dp, bottom = 3.dp),
            )
        }
    }
}

@Composable
private fun TaskText() {
    val text = remember { Sample.taskMarkdown() }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Markdown(text)
    }
}

// ---------------------------------------------------------------------------------------------
// Measurement and the selection self-test. Both drive the real window.

/**
 * macOS throttles an occluded window to about 3 frames per second (no draws), which spoils the numbers.
 * Keep the window on top while the scripts run.
 */
fun keepInFront(frame: JFrame) {
    frame.isAlwaysOnTop = true
    frame.toFront()
    runCatching { java.awt.Desktop.getDesktop().requestForeground(true) }
    // Diagnostics: is the window active / focused while the scripts run?
    Thread {
        while (true) {
            Thread.sleep(2000)
            log("window active=${frame.isActive} focused=${frame.isFocused} showing=${frame.isShowing} state=${frame.extendedState}")
        }
    }.apply { isDaemon = true }.start()
}

fun log(msg: String) = System.err.println("[spike %tT.%<tL] %s".format(System.currentTimeMillis(), msg))

private suspend fun showVariant(state: ViewerState, v: Variant, path: String = Sample.BIG_JAVA) {
    log("showVariant $v $path")
    state.showTask = false
    state.path = path
    state.variant = v
    snapshotFlow { state.file }.filter { it?.path == path }.first()
    log("file ready, awaiting frames")
    awaitFrames(10)
    log("frames ok")
}

private suspend fun scrollToTop(state: ViewerState) {
    if (state.variant == Variant.A) state.listState().scrollToItem(0) else state.scrollState().scrollTo(0)
    settle(200)
}

private suspend fun runMeasurement(state: ViewerState, density: Density, options: Options): String {
    val out = StringBuilder()
    out.appendLine("# M2.1 code-viewer measurement (vsync ${if (options.noVsync) "OFF" else "ON"})")
    out.append(environment())
    showVariant(state, Variant.A)
    val f = state.file!!
    out.appendLine("file=${f.path} lines=${f.lines.size} chars=${f.text.length} highlighter=${state.highlighter.name}")
    out.appendLine("highlight=%.1f ms build(AnnotatedStrings)=%.1f ms".format(f.highlightMillis, f.buildMillis))
    out.appendLine("Columns: intervals = frame-to-frame (withFrameNanos); work = frame start -> end of code-view draw (CPU)")
    out.appendLine("A run is INVALID if the median frame interval is >= 20 ms (macOS throttles an inactive/occluded window to ~3 fps).")
    out.append(withContext(Dispatchers.Default) { highlighterBenchmark(f.text, f.path) })
    for (v in Variant.entries) {
        // Opening: switch from the other variant to this one, recording the frames of the first layout.
        val other = if (v == Variant.A) Variant.B else Variant.A
        state.variant = other; awaitFrames(20)
        val open = recordFrames { state.variant = v; awaitFrames(30) }
        out.appendLine("\n## Variant ${v.label}")
        out.appendLine("open (switch + 30 frames): max interval %.1f ms, max work %.1f ms".format(open.intervals.max, open.work.max))
        for (run in 1..2) {
            log("variant $v S1 run $run")
            scrollToTop(state)
            if (!awaitUnthrottled()) log("still throttled after 60 s; recording anyway")
            log("at top")
            val rec = recordFrames {
                log("script start")
                if (v == Variant.A) {
                    val ls = state.listState()
                    val itemPx = with(density) { 18.dp.toPx() }
                    val total = itemPx * f.lines.size - ls.layoutInfo.viewportSize.height
                    log("A total=$total")
                    ls.animateScrollBy(total, tween(10_000, easing = LinearEasing))
                    log("A done")
                } else {
                    val ss = state.scrollState()
                    ss.animateScrollBy(ss.maxValue.toFloat(), tween(10_000, easing = LinearEasing))
                }
            }
            out.appendLine("S1 run $run, animateScrollBy top->bottom over 10 s (linear):")
            out.appendLine(rec.toString())
        }
        scrollToTop(state)
        awaitUnthrottled()
        val rec2 = recordFrames {
            if (v == Variant.A) state.listState().animateScrollToItem(f.lines.size - 1)
            else state.scrollState().animateScrollTo(state.scrollState().maxValue)
        }
        out.appendLine(if (v == Variant.A) "S2 animateScrollToItem(last):" else "S2 animateScrollTo(maxValue):")
        out.appendLine(rec2.toString())
    }
    return out.toString()
}

/**
 * Selection self-test for both variants, checked against the file bytes. Each result is logged at once, because the
 * last case (shift-click in variant A after the anchor line scrolled away) is expected to crash Compose's selection code.
 */
private suspend fun selectionTest(state: ViewerState, frame: JFrame, density: Density, progress: File): String {
    val out = StringBuilder("## Selection self-test (synthetic AWT events, system clipboard)\n")
    progress.parentFile.mkdirs(); progress.writeText(out.toString())
    fun record(line: String) { out.appendLine(line); progress.appendText(line + "\n"); log(line) }
    frame.toFront(); frame.requestFocus()
    log("components: ${Awt.describe(frame)}")
    val lineH = with(density) { 18.dp.toPx() }
    fun pt(px: Float) = (px / density.density).toInt()

    suspend fun case(path: String, v: Variant, kind: String) {
        state.generation++
        showVariant(state, v, path)
        val file = state.file!!
        val b = state.codeBounds
        val gutterPx = with(density) { ((file.lines.size.toString().length * 8 + 20).dp + 8.dp).toPx() }
        val name = "${path.substringAfterLast('/')} variant ${v.name}"
        scrollToTop(state)
        Awt.setClipboard(SENTINEL)
        when (kind) {
            "selectAll" -> {
                Awt.click(frame, pt(b.left + gutterPx + 40), pt(b.top + lineH / 2)); settle()
                Awt.cmd(frame, KeyEvent.VK_A, 'a'); settle()
                Awt.cmd(frame, KeyEvent.VK_C, 'c'); settle(500)
                record("$name Cmd+A, Cmd+C: ${compareCopy(file.text, Awt.readClipboard())}")
            }
            "visibleRange" -> { // lines 1..n (n <= 10), all on screen
                val n = minOf(10, file.lines.size)
                Awt.click(frame, pt(b.left + gutterPx + 1), pt(b.top + lineH / 2)); settle()
                Awt.click(frame, pt(b.right - 40), pt(b.top + (n - 1) * lineH + lineH / 2), shift = true); settle()
                Awt.cmd(frame, KeyEvent.VK_C, 'c'); settle(500)
                val expected = file.text.trimEnd('\n').lines().take(n).joinToString("\n")
                record("$name click line 1 + shift-click line $n (on screen), Cmd+C: ${compareCopy(expected, Awt.readClipboard())}")
            }
            "dragPastBottom" -> { // press on line 1, drag below the bottom edge and hold for 4 s (does it auto-scroll?)
                val x = pt(b.left + gutterPx + 1)
                Awt.press(frame, x, pt(b.top + lineH / 2)); settle(100)
                record("$name: dragging past the bottom edge…")
                repeat(80) { k ->
                    Awt.drag(frame, pt(b.right - 40), pt(b.bottom + 10 + (k % 2))); delay(50)
                }
                Awt.release(frame, pt(b.right - 40), pt(b.bottom + 10)); settle()
                Awt.cmd(frame, KeyEvent.VK_C, 'c'); settle(500)
                val got = Awt.readClipboard()
                val copiedLines = if (got == null || got == SENTINEL) 0 else got.lines().size
                record("$name drag from line 1 past the bottom edge for 4 s, Cmd+C: $copiedLines of ${file.lines.size} lines copied; " +
                    compareCopy(file.text.trimEnd('\n'), got))
            }
            "wholeRange" -> { // anchor at line 1, scroll to the end, shift-click the last line
                Awt.click(frame, pt(b.left + gutterPx + 1), pt(b.top + lineH / 2)); settle()
                val lastLineCenterY: Float = if (v == Variant.A) {
                    val ls = state.listState()
                    ls.scrollToItem(file.lines.size - 1); settle()
                    b.top + ls.layoutInfo.visibleItemsInfo.last().offset + lineH / 2
                } else {
                    val ss = state.scrollState()
                    ss.scrollTo(ss.maxValue); settle()
                    b.top + (file.lines.size - 1) * lineH - ss.value + lineH / 2
                }
                record("$name: shift-click on the last line (anchor line 1 is off screen now)…")
                Awt.click(frame, pt(b.right - 40), pt(lastLineCenterY), shift = true); settle()
                Awt.cmd(frame, KeyEvent.VK_C, 'c'); settle(500)
                record("$name click line 1 + scroll + shift-click last line, Cmd+C: ${compareCopy(file.text.trimEnd('\n'), Awt.readClipboard())}")
            }
        }
    }

    for (path in listOf(Sample.LONG_LINE_JAVA, Sample.BIG_JAVA)) {
        for (v in listOf(Variant.B, Variant.C)) {
            case(path, v, "selectAll")
            case(path, v, "visibleRange")
            case(path, v, "wholeRange")
        }
        case(path, Variant.A, "selectAll")
        case(path, Variant.A, "visibleRange")
    }
    case(Sample.BIG_JAVA, Variant.B, "dragPastBottom")
    case(Sample.BIG_JAVA, Variant.C, "dragPastBottom")
    // Last, because both are expected to crash Compose's selection code once the anchor line is disposed.
    if ("--a-drag" in System.getProperty("spike.args", "")) case(Sample.BIG_JAVA, Variant.A, "dragPastBottom")
    else case(Sample.BIG_JAVA, Variant.A, "wholeRange")
    return out.toString()
}
