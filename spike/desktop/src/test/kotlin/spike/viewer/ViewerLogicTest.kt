package spike.viewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViewerLogicTest {
    @Test
    fun `tree puts folders first and shows only expanded children`() {
        val roots = buildTree(listOf("b/z.txt", "a.txt", "b/c/d.txt", "b/a.txt"))
        assertEquals(listOf("b", "a.txt"), roots.map { it.name })
        assertEquals(listOf("b", "a.txt"), visibleRows(roots, emptySet()).map { it.node.name })
        assertEquals(
            listOf("b" to 0, "c" to 1, "d.txt" to 2, "a.txt" to 1, "z.txt" to 1, "a.txt" to 0),
            visibleRows(roots, setOf("b", "b/c")).map { it.node.name to it.depth },
        )
        assertEquals(setOf("b", "b/c"), allDirPaths(roots))
    }

    @Test
    fun `sample index lists about 50 files and every file exists`() {
        assertTrue(Sample.paths.size in 40..60, "got ${Sample.paths.size}")
        Sample.paths.forEach { Sample.read(it) }
        assertTrue(Sample.read(Sample.BIG_JAVA).lines().size >= 2000)
        assertTrue(Sample.read(Sample.LONG_LINE_JAVA).lines().maxOf { it.length } >= 500)
    }

    @Test
    fun `hand tokenizer finds keywords, strings, comments and annotations in Java`() {
        val code = "@Override public int x = 42; // note\nString s = \"a \\\" b\"; /* c */"
        val spans = HandTokenizer.highlight(code, Lang.JAVA).map { code.substring(it.start, it.end) }
        assertEquals(listOf("@Override", "public", "int", "42", "// note", "\"a \\\" b\"", "/* c */"), spans)
    }

    @Test
    fun `hand tokenizer handles Python comments and triple quotes`() {
        val code = "def f():\n    \"\"\"doc \"x\" \"\"\"\n    return None  # done\n"
        val spans = HandTokenizer.highlight(code, Lang.PYTHON).map { code.substring(it.start, it.end) }
        assertEquals(listOf("def", "\"\"\"doc \"x\" \"\"\"", "return", "None", "# done"), spans)
    }

    @Test
    fun `render splits lines without a phantom last line and keeps the text exact`() {
        val text = "a\n\tb\n\nc\n"
        val f = render("x.java", text, HandTokenizer)
        assertEquals(listOf("a", "\tb", "", "c"), f.lines.map { it.text })
        assertEquals(text, f.full.text)
        assertEquals(2, f.maxLineLength)
    }

    @Test
    fun `per-line styles match the whole-file styles`() {
        val text = Sample.read(Sample.BIG_JAVA).take(3000)
        val f = render("x.java", text, LibraryHighlighter)
        var offset = 0
        for (line in f.lines) {
            for (r in line.spanStyles) {
                val whole = f.full.spanStyles.filter { it.start <= offset + r.start && it.end >= offset + r.end }
                assertTrue(whole.any { it.item == r.item }, "line style at ${offset + r.start} has no match")
            }
            offset += line.length + 1
        }
    }

    @Test
    fun `nearest-rank percentiles`() {
        val s = Stats.of((1..100).map { it.toDouble() }, overMs = 90.0)
        assertEquals(95.0, s.p95)
        assertEquals(50.0, s.p50)
        assertEquals(100.0, s.max)
        assertEquals(10, s.over)
    }

    @Test
    fun `copy comparison is byte-exact`() {
        assertTrue(compareCopy("é\n", "é\n").startsWith("PASS"))
        assertTrue(compareCopy("a\n", "a").contains("trailing newlines"))
        assertTrue(compareCopy("a", SENTINEL).contains("nothing was copied"))
    }
}
