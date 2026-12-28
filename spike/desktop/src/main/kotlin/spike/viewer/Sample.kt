package spike.viewer

/** The sample codebase, read from the classpath (`sample/index.txt` holds the flat file list). */
object Sample {
    val paths: List<String> by lazy {
        read("index.txt").lines().filter { it.isNotBlank() }
    }

    fun read(path: String): String {
        val stream = Sample::class.java.getResourceAsStream("/sample/$path") ?: error("missing resource sample/$path")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    fun taskMarkdown(): String =
        Sample::class.java.getResourceAsStream("/task.md")!!.use { it.readBytes().toString(Charsets.UTF_8) }

    const val BIG_JAVA = "orders-service/src/main/java/com/example/orders/legacy/LegacyOrderProcessor.java"
    const val LONG_LINE_JAVA = "orders-service/src/main/java/com/example/orders/legacy/PricingRules.java"
    const val LONG_LINE_PY = "billing-worker/billing/long_lines.py"
}

// ---- File tree: built from the flat path list, shown as a flat list of visible rows ----

data class TreeNode(val name: String, val path: String, val isDir: Boolean, val children: List<TreeNode> = emptyList())

data class TreeRow(val node: TreeNode, val depth: Int)

/** Builds a sorted tree (folders first, then files, each alphabetically) from `a/b/c.txt` paths. */
fun buildTree(paths: List<String>): List<TreeNode> {
    class MutableDir(val name: String, val path: String) {
        val dirs = linkedMapOf<String, MutableDir>()
        val files = mutableListOf<String>()

        fun freeze(): List<TreeNode> =
            dirs.values.sortedBy { it.name }.map { TreeNode(it.name, it.path, true, it.freeze()) } +
                files.sorted().map { TreeNode(it, if (path.isEmpty()) it else "$path/$it", false) }
    }
    val root = MutableDir("", "")
    for (p in paths) {
        val parts = p.split('/')
        var dir = root
        for (part in parts.dropLast(1)) {
            val childPath = if (dir.path.isEmpty()) part else "${dir.path}/$part"
            dir = dir.dirs.getOrPut(part) { MutableDir(part, childPath) }
        }
        dir.files += parts.last()
    }
    return root.freeze()
}

/** The rows a `LazyColumn` shows: every node whose ancestors are all expanded. */
fun visibleRows(roots: List<TreeNode>, expanded: Set<String>): List<TreeRow> {
    val out = mutableListOf<TreeRow>()
    fun walk(nodes: List<TreeNode>, depth: Int) {
        for (n in nodes) {
            out += TreeRow(n, depth)
            if (n.isDir && n.path in expanded) walk(n.children, depth + 1)
        }
    }
    walk(roots, 0)
    return out
}

fun allDirPaths(roots: List<TreeNode>): Set<String> =
    roots.flatMap { n -> if (n.isDir) listOf(n.path) + allDirPaths(n.children) else emptyList() }.toSet()
