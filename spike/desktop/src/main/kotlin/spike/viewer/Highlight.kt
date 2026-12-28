package spike.viewer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes

enum class Lang { JAVA, PYTHON, OTHER;
    companion object {
        fun of(path: String) = when {
            path.endsWith(".java") -> JAVA
            path.endsWith(".py") -> PYTHON
            else -> OTHER
        }
    }
}

/** One coloured range of the source text, `[start, end)`. */
data class Span(val start: Int, val end: Int, val color: Color, val bold: Boolean = false)

/** The seam of §5.8: the app depends on this, not on a library. */
interface SyntaxHighlighter {
    val name: String
    fun highlight(code: String, lang: Lang): List<Span>
}

/** SnipMeDev Highlights (dev.snipme:highlights). */
object LibraryHighlighter : SyntaxHighlighter {
    override val name = "Highlights 1.2.0"
    private val theme = SyntaxThemes.darcula(darkMode = false)

    override fun highlight(code: String, lang: Lang): List<Span> {
        val language = when (lang) {
            Lang.JAVA -> SyntaxLanguage.JAVA
            Lang.PYTHON -> SyntaxLanguage.PYTHON
            Lang.OTHER -> return emptyList()
        }
        val result = Highlights.Builder().code(code).language(language).theme(theme).build().getHighlights()
        return result.mapNotNull { h ->
            val loc = h.location
            if (loc.start >= loc.end || loc.end > code.length) return@mapNotNull null
            when (h) {
                is ColorHighlight -> Span(loc.start, loc.end, Color(0xFF000000.toInt() or h.rgb))
                is BoldHighlight -> Span(loc.start, loc.end, Color.Unspecified, bold = true)
                else -> null
            }
        }
    }
}

/**
 * The fallback: a small hand-written tokenizer (keywords, strings, comments, numbers, annotations).
 * One pass, no regex. Java and Python only.
 */
object HandTokenizer : SyntaxHighlighter {
    override val name = "Hand tokenizer"

    private val keyword = Color(0xFF0033B3)
    private val string = Color(0xFF067D17)
    private val comment = Color(0xFF8C8C8C)
    private val number = Color(0xFF1750EB)
    private val annotation = Color(0xFF9E880D)

    private val javaKeywords = """
        abstract assert boolean break byte case catch char class const continue default do double else enum
        extends final finally float for goto if implements import instanceof int interface long native new
        package private protected public return short static strictfp super switch synchronized this throw
        throws transient try void volatile while var record sealed permits yield true false null
    """.split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()

    private val pythonKeywords = """
        False None True and as assert async await break class continue def del elif else except finally for
        from global if import in is lambda nonlocal not or pass raise return try while with yield self
    """.split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()

    override fun highlight(code: String, lang: Lang): List<Span> {
        if (lang == Lang.OTHER) return emptyList()
        val keywords = if (lang == Lang.JAVA) javaKeywords else pythonKeywords
        val spans = ArrayList<Span>(code.length / 8)
        var i = 0
        val n = code.length
        fun at(k: Int) = if (k < n) code[k] else '\u0000'
        while (i < n) {
            val c = code[i]
            when {
                // Comments
                lang == Lang.JAVA && c == '/' && at(i + 1) == '/' || lang == Lang.PYTHON && c == '#' -> {
                    val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                    spans += Span(i, end, comment); i = end
                }
                lang == Lang.JAVA && c == '/' && at(i + 1) == '*' -> {
                    val end = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    spans += Span(i, end, comment); i = end
                }
                // Triple-quoted strings: Java text blocks and Python docstrings
                (c == '"' || c == '\'' && lang == Lang.PYTHON) && at(i + 1) == c && at(i + 2) == c -> {
                    val q = "$c$c$c"
                    val end = code.indexOf(q, i + 3).let { if (it < 0) n else it + 3 }
                    spans += Span(i, end, string); i = end
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && code[j] != c && code[j] != '\n') j += if (code[j] == '\\') 2 else 1
                    val end = minOf(j + 1, n)
                    spans += Span(i, end, string); i = end
                }
                c == '@' && at(i + 1).isJavaIdentifierStart() -> {
                    var j = i + 1
                    while (j < n && (code[j].isJavaIdentifierPart() || code[j] == '.')) j++
                    spans += Span(i, j, annotation); i = j
                }
                c.isDigit() -> {
                    var j = i
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                    spans += Span(i, j, number); i = j
                }
                c.isJavaIdentifierStart() -> {
                    var j = i
                    while (j < n && code[j].isJavaIdentifierPart()) j++
                    if (code.substring(i, j) in keywords) spans += Span(i, j, keyword, bold = true)
                    i = j
                }
                else -> i++
            }
        }
        return spans
    }
}

/** A file prepared for both variants: the whole text (variant B) and one string per line (variant A). */
class RenderedFile(
    val path: String,
    val text: String,
    val full: AnnotatedString,
    val lines: List<AnnotatedString>,
    val maxLineLength: Int,
    val highlightMillis: Double,
    val buildMillis: Double,
)

fun SpanStyle(span: Span) = SpanStyle(
    color = span.color,
    fontWeight = if (span.bold) FontWeight.Bold else null,
)

fun render(path: String, text: String, highlighter: SyntaxHighlighter): RenderedFile {
    val t0 = System.nanoTime()
    val spans = highlighter.highlight(text, Lang.of(path)).sortedBy { it.start }
    val t1 = System.nanoTime()

    val full = AnnotatedString.Builder(text).apply {
        for (s in spans) addStyle(SpanStyle(s), s.start, s.end)
    }.toAnnotatedString()

    // Line ranges; a trailing '\n' does not start an extra (empty) line.
    val starts = ArrayList<Int>().apply { add(0) }
    for (k in text.indices) if (text[k] == '\n' && k + 1 < text.length) starts.add(k + 1)
    val lines = ArrayList<AnnotatedString>(starts.size)
    var first = 0 // first span that may still touch the current line (spans are sorted by start)
    var maxLen = 0
    for ((li, start) in starts.withIndex()) {
        val end = if (li + 1 < starts.size) starts[li + 1] - 1 else text.length.let { if (text.endsWith('\n')) it - 1 else it }
        maxLen = maxOf(maxLen, end - start)
        val b = AnnotatedString.Builder(text.substring(start, end))
        while (first < spans.size && spans[first].end <= start) first++
        var k = first
        while (k < spans.size && spans[k].start < end) {
            val s = spans[k]
            val a = maxOf(s.start, start) - start
            val z = minOf(s.end, end) - start
            if (a < z) b.addStyle(SpanStyle(s), a, z)
            k++
        }
        lines += b.toAnnotatedString()
    }
    val t2 = System.nanoTime()
    return RenderedFile(path, text, full, lines, maxLen, (t1 - t0) / 1e6, (t2 - t1) / 1e6)
}
