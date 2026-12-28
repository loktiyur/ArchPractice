package spike.viewer

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

enum class Variant(val label: String) {
    A("A: LazyColumn of lines"),
    B("B: one Text + gutter column"),
    C("C: read-only BasicTextField + gutter"),
}

val codeStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp, color = Color(0xFF202020))
val gutterStyle = codeStyle.copy(color = Color(0xFF9A9A9A), textAlign = TextAlign.End)
private val gutterBg = Color(0xFFF3F3F3)
private val lineHeightDp = 18.dp

/**
 * A 1-pixel probe drawn last in the window, every frame (it reads [tick], which the frame recorder bumps).
 * "Work" = frame start -> this draw: composition, layout and draw recording of the whole window (not GPU time).
 */
object DrawProbe {
    @Volatile var lastDrawEndNanos = 0L
    val tick = androidx.compose.runtime.mutableLongStateOf(0L)
}

@Composable
fun DrawProbeBox(modifier: Modifier = Modifier) = androidx.compose.foundation.layout.Spacer(
    modifier.drawWithContent {
        DrawProbe.tick.longValue // read in the draw phase: redraw on every tick
        DrawProbe.lastDrawEndNanos = System.nanoTime()
    },
)

@Composable
private fun gutterWidth(lineCount: Int) = (lineCount.toString().length * 8 + 20).dp

/**
 * Variant A: a `LazyColumn` with one row per line; the gutter is part of each row but does not
 * scroll horizontally (the code part is shifted by a shared horizontal offset).
 */
@Composable
fun LazyCodeView(file: RenderedFile, listState: LazyListState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val charWidthPx = remember(measurer) { measurer.measure("M".repeat(100), codeStyle).size.width / 100f }
    val gutterW = gutterWidth(file.lines.size)
    var viewportPx by remember { mutableIntStateOf(0) }
    val contentPx = (file.maxLineLength * charWidthPx + with(density) { (gutterW + 24.dp).toPx() }).roundToInt()
    val maxH = (contentPx - viewportPx).coerceAtLeast(0)
    val hOffset: MutableFloatState = remember(file.path) { mutableFloatStateOf(0f) }
    val hScroll = rememberScrollableState { delta ->
        val old = hOffset.floatValue
        val new = (old + delta).coerceIn(0f, maxH.toFloat())
        hOffset.floatValue = new
        new - old
    }

    Box(modifier.fillMaxSize().onSizeChanged { viewportPx = it.width }) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().scrollable(hScroll, Orientation.Horizontal),
            ) {
                items(file.lines.size) { i ->
                    Row(Modifier.fillMaxWidth().height(lineHeightDp)) {
                        DisableSelection {
                            Text(
                                text = (i + 1).toString(),
                                style = gutterStyle,
                                modifier = Modifier.width(gutterW).fillMaxHeight().background(gutterBg).padding(end = 8.dp),
                            )
                        }
                        Box(Modifier.weight(1f).clipToBounds().padding(start = 8.dp)) {
                            Text(
                                text = file.lines[i],
                                style = codeStyle,
                                softWrap = false,
                                maxLines = 1,
                                modifier = Modifier
                                    .wrapContentWidth(Alignment.Start, unbounded = true)
                                    .offset { IntOffset(-hOffset.floatValue.roundToInt(), 0) },
                            )
                        }
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        HorizontalScrollbar(
            adapter = object : androidx.compose.foundation.v2.ScrollbarAdapter {
                override val scrollOffset get() = hOffset.floatValue.toDouble()
                override val contentSize get() = contentPx.toDouble()
                override val viewportSize get() = viewportPx.toDouble()
                override suspend fun scrollTo(scrollOffset: Double) {
                    hOffset.floatValue = scrollOffset.toFloat().coerceIn(0f, maxH.toFloat())
                }
            },
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
        )
    }
}

/**
 * Variant B: the whole file as one read-only `Text` with an `AnnotatedString` in a `SelectionContainer`,
 * and the line numbers as a separate column. Both scroll vertically together.
 */
@Composable
fun SingleTextCodeView(file: RenderedFile, vScroll: ScrollState, textField: Boolean, modifier: Modifier = Modifier) {
    val hScroll = remember(file.path) { ScrollState(0) }
    val gutterText = remember(file) { (1..file.lines.size).joinToString("\n") }
    val density = LocalDensity.current
    var viewportPx by remember { mutableIntStateOf(0) }
    // The text is at least as wide as the viewport, so a click right of a short line still hits the text.
    val minTextWidth = with(density) { viewportPx.toDp() } - gutterWidth(file.lines.size) - 16.dp
    var value by remember(file) { mutableStateOf(TextFieldValue(file.full)) }
    Box(modifier.fillMaxSize().onSizeChanged { viewportPx = it.width }) {
        Row(Modifier.fillMaxSize().verticalScroll(vScroll)) {
            Text(
                text = gutterText,
                style = gutterStyle,
                modifier = Modifier.width(gutterWidth(file.lines.size)).background(gutterBg).padding(end = 8.dp),
            )
            Box(Modifier.weight(1f).horizontalScroll(hScroll).padding(start = 8.dp)) {
                if (textField) {
                    // Variant C: a read-only text field has Cmd+A, selection and Cmd+C built in.
                    BasicTextField(
                        value = value,
                        onValueChange = { if (it.text == file.text) value = it.copy(annotatedString = file.full) },
                        readOnly = true,
                        textStyle = codeStyle,
                        singleLine = false,
                        modifier = Modifier.widthIn(min = minTextWidth.coerceAtLeast(0.dp)),
                    )
                } else {
                    SelectionContainer {
                        Text(
                            text = file.full,
                            style = codeStyle,
                            softWrap = false,
                            modifier = Modifier.widthIn(min = minTextWidth.coerceAtLeast(0.dp)),
                        )
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(vScroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        HorizontalScrollbar(rememberScrollbarAdapter(hScroll), Modifier.align(Alignment.BottomStart).fillMaxWidth())
    }
}

/** Plain `BasicText` wrapper so this file does not depend on Material for code text. */
@Composable
private fun Text(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) = androidx.compose.foundation.text.BasicText(text, modifier, style)

@Composable
private fun Text(
    text: androidx.compose.ui.text.AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
) = androidx.compose.foundation.text.BasicText(text, modifier, style, softWrap = softWrap, maxLines = maxLines)
