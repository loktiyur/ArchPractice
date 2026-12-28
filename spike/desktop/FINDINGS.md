# M2.1 findings: code viewer prototype

Machine: Apple M1, macOS 26.5.1, built-in 60 Hz Retina display, Temurin 25.0.5.1 (arm64). Compose Multiplatform 1.13.0, Kotlin 2.4.20, Gradle 9.9.4. Measured on 2026-12-28. Raw results are in [results/](results/).

## How to run
```
cd spike
./gradlew :desktop:run                                   # the app: file tree, variants A/B/C, highlighter toggle, Markdown task text
./gradlew :desktop:run --args="--measure"                # scripted scroll, vsync on (what users see)
./gradlew :desktop:run --args="--measure --no-vsync"     # same, vsync off (real frame cost)
./gradlew :desktop:run --args="--copytest"               # selection + Cmd+C self-test against the file bytes
./gradlew :desktop:run --args="--bench"                  # headless benchmark (ImageComposeScene), not throttled
./gradlew :desktop:run --args="--snapshots"              # offscreen PNGs of the screens
./gradlew :desktop:test                                  # unit tests (8)
./gradlew :desktop:generateSample                        # regenerates src/main/resources/sample (47 files)
```
**Keep the window in front while `--measure` runs (about 90 s).** macOS throttles an inactive or covered window to about 3 frames per second; the report marks such runs `INVALID` and waits up to 60 s for full speed.

## What was built
- **Sample codebase:** 47 generated files (Java service + Python worker, plus YAML, SQL, Markdown), with a 2,005-line Java file (`LegacyOrderProcessor.java`, includes a text block, a tab and `€`), a Java file with a 519-character line and a Python file with a 503-character line. Generator: `tools/GenerateSample.kt`.
- **File tree:** a `LazyColumn` of visible rows built from the flat path list, expand/collapse by click.
- **Three code-view variants** (toggle in the toolbar), all with a line-number gutter, no soft wrap, horizontal scroll:
  - **A:** `LazyColumn`, one row per line (gutter + `BasicText`), whole list in a `SelectionContainer`.
  - **B:** the whole file as one `BasicText` with an `AnnotatedString` in a `SelectionContainer`; the gutter is a separate column; both in one `verticalScroll`.
  - **C:** like B, but the text is a **read-only `BasicTextField`** (added because B has no Cmd+A, see below).
- **Highlighting** behind a `SyntaxHighlighter` interface: SnipMeDev Highlights and a hand-written tokenizer.
- **Markdown:** a task text (headings, ordered/unordered lists, inline code, a code block, a quote, a table) with the mikepenz renderer.

## Scrolling: the numbers
Script: open the 2,005-line file, `animateScrollBy` from top to bottom over 10 s, linear (S1, run twice), then `animateScrollToItem(last)` / `animateScrollTo(max)` (S2). Frame times from a `withFrameNanos` loop. *Interval* = frame-to-frame time. *Work* = frame start until the end of the window's draw recording (CPU; GPU time is not in it).

| Variant | vsync on: interval p95 / max / frames > 25 ms | vsync on: work p95 | vsync off: interval p95 (real frame cost) | First layout when the file opens |
|---|---|---|---|---|
| A LazyColumn | 17.45 / 19.2 ms / 0 (run 2: 17.48 / 19.6 / 0) | 1.4 ms | 14.7–14.9 ms | ~40 ms |
| B one Text | 17.51 / 57.7 ms / 1 (run 2: 17.49 / 34.4 / 1) | 0.4 ms | 5.8–5.9 ms | **~290–315 ms** |
| C read-only text field | 17.51 / 59.7 ms / 1 (run 2: 17.31 / 17.7 / 0) | 0.3 ms | 5.9–6.1 ms | **~330–360 ms** |

- **All three scroll smoothly.** With vsync on, every variant runs at the display's 60 Hz (median 16.67 ms); B and C show one slow frame (34–60 ms) in some runs, A none.
- **Reading D2 needs a decision (see Open questions):** with vsync on, the *interval* p95 is 17.3–17.6 ms for every variant, just above 16.7 ms, because frame timestamps jitter by about ±0.9 ms around the 16.67 ms vsync period. The real frame cost (vsync off) and the CPU work are far below 16.7 ms.
- **B and C pay once when a file opens:** laying out 2,000 lines as one paragraph blocks the UI thread for about 0.3 s (one visible hitch). A lays out only the visible lines.
- Headless benchmark (CPU raster, no window; only for comparing variants): p95 per scroll frame A 5.4–10.3 ms, B 6.0–7.3 ms, C 5.2–6.5 ms; opening A 56 ms (warm), B 530–700 ms, C 590–690 ms.

## Selection and copy (automated self-test)
Synthetic AWT mouse events plus key events sent straight to Compose's key listener; the result is read from the system clipboard and compared **byte for byte** with the file. Results: [results/copytest-with-A-shift-click.txt](results/copytest-with-A-shift-click.txt), [results/copytest-with-A-drag.txt](results/copytest-with-A-drag.txt).

| Case (2,005-line file) | A LazyColumn | B one Text | C read-only text field |
|---|---|---|---|
| Cmd+A, Cmd+C | **nothing selected** | **nothing selected** | **PASS** (82,764 bytes, incl. final newline) |
| Click line 1, shift-click line 10 (on screen), Cmd+C | PASS | PASS | PASS |
| Click line 1, scroll to the end, shift-click the last line, Cmd+C | **app error: `NoSuchElementException` in `SelectionManager`** ([trace](results/crash-variant-A.txt)) | PASS (82,763 bytes) | PASS (82,763 bytes) |
| Drag from line 1 below the bottom edge for 4 s | nothing copied | no auto-scroll: 47 visible lines | no auto-scroll: 32 lines |

Same results on the 519-character-line file (C: Cmd+A byte-identical, 733 bytes).

- **Cmd+A:** Compose 1.13.0's `SelectionContainer` handles only the copy shortcut on desktop; "Select All" exists only in its right-click menu (checked in the `foundation-desktop` bytecode). A text field has Cmd+A built in.
- **A is disqualified for native selection:** extending a selection after the anchor line has scrolled out of the `LazyColumn` throws inside Compose (the anchor's selectable is gone). It repeats every run. This is a user-reachable crash, not only lost lines.
- **Dragging across the whole file does not work in any variant** (no auto-scroll while selecting). Click + shift-click (or Cmd+A in C) is the way to select a whole file.
- **Visual check:** the gutter stays aligned to the last line (line 2,005); see [results/java-B-hand.png](results/java-B-hand.png). **Tabs render as a narrow gap** (about one space), so tab-indented files look misaligned; replacing tabs for display would break byte-identical copy (see Problems).

### Manual checklist for the owner (about 5 minutes)
1. `./gradlew :desktop:run`, open `orders-service/…/legacy/LegacyOrderProcessor.java` (opened by default).
2. Choose **C**. Click in the code, press Cmd+A, Cmd+C. Paste into TextEdit (Format → Make Plain Text first), save as `/tmp/c.java`. Run `diff /tmp/c.java spike/desktop/src/main/resources/sample/orders-service/src/main/java/com/example/orders/legacy/LegacyOrderProcessor.java` (expect no output; TextEdit may add or drop a final newline).
3. In **C**, click before `package` on line 1, scroll to the end, shift-click after the last `}`, Cmd+C, paste, diff again (expect only the final newline missing).
4. In **B**, repeat step 3. Then right-click → "Select All", Cmd+C, paste, diff.
5. In **A**, right-click → "Select All", Cmd+C, paste: count the lines (expected: only the lines that were composed). Then click line 1, scroll down 200 lines, shift-click: expect an error in the terminal (the crash above).
6. Scroll each variant fast with the trackpad; note any stutter. Open `PricingRules.java` and scroll horizontally (shift + wheel or the bottom scrollbar).
7. Click "Task text (Markdown)" and check headings, lists, code and the table.

## Libraries
| Library | Version | Licence | Result |
|---|---|---|---|
| Compose Multiplatform (desktop) | 1.13.0; `org.jetbrains.compose.desktop:desktop-jvm` | Apache-2.0 | Works with Kotlin 2.4.20 and JVM target 25 (class files are version 69). `compose.desktop.currentOs` is deprecated in 1.13; the explicit artifact is used. |
| Compose Material 3 | 1.13.0 (`org.jetbrains.compose.material3:material3`, own version line) | Apache-2.0 | Works. |
| kotlinx-coroutines-swing | 1.11.0 | Apache-2.0 | Works. |
| **SnipMeDev Highlights** | **1.2.0** (Nov 2026) | Apache-2.0 | Java and Python correct (keywords, strings, comments, annotations, text blocks, numbers, punctuation). 17 languages, 6 themes. **About 300 ms for the 2,005-line file** (warm; 9,774 spans), so it must run off the UI thread and be cached. Brings kotlinx-serialization-json 1.7.3. |
| KodeView | 0.9.0 | Apache-2.0 | **Not tried:** last release Nov 2024, and it is a Compose wrapper around Highlights (same author). |
| **mikepenz multiplatform-markdown-renderer-m3** | **0.46.0** | Apache-2.0 | Headings, lists, inline code, code blocks, quotes render well (see [results/markdown.png](results/markdown.png)). Parses in the background (first frame is empty). **0.47.0 needs kotlin-stdlib 2.5.0**, so 0.46.0 (stdlib 2.4.21) is used. Brings `org.jetbrains:markdown` 0.7.17 (Apache-2.0). It also has a `StreamingMarkdownState`, useful for M2.5/M7. |
| kotlin-test (JUnit 5) | 2.4.20 | Apache-2.0 | Brings JUnit 5.10.1 (engine + platform launcher) at test runtime. |

Gradle also resolves kotlin-stdlib 2.4.21 (from the Markdown renderer) instead of 2.4.20.

### Hand-written tokenizer vs the library
- **Effort:** 74 lines plus 2 tests, about an hour, for Java and Python (keywords, strings, triple quotes, comments, numbers, annotations). TypeScript would need more (template literals, regex literals, JSX), and every new stack means keyword lists.
- **Speed:** 1.7 ms warm vs about 300 ms for Highlights on the same file (about 175 times faster).
- **Quality:** good enough for reading code; it colours fewer token kinds (2,213 spans vs 9,774: no punctuation or operators). Compare [results/java-B-hand.png](results/java-B-hand.png) with [results/java-A-lib.png](results/java-A-lib.png).
- **Verdict:** both are viable behind the `SyntaxHighlighter` interface. The library covers more languages for free; the tokenizer is the fallback if the library's speed or maintenance becomes a problem.

## Recommended design for §5.8 (for the owner to decide)
**Variant C:** a read-only `BasicTextField` with the whole file as one `AnnotatedString`, the line numbers as a separate `Text` column, both in one vertical scroll; horizontal scroll on the text only; text at least as wide as the viewport.
- It is the only variant that passed every selection case, including Cmd+A, byte-identical with the file.
- It scrolls as smoothly as the others (vsync-off p95 about 6 ms).
- Its cost is a one-off ~0.35 s layout when a 2,000-line file opens. Show the file name and a placeholder at once; keep sample files at or below ~2,000 lines; cache the highlighted `AnnotatedString` per content hash.
- Highlighting runs on `Dispatchers.Default` (Highlights takes ~300 ms) and is cached by content hash.
- "Mark as affected" and line references can use the text field's selection (line numbers from offsets).

The alternative is A (cheap open, smooth) **with its own selection model** (line ranges, copy built from the source text, own Cmd+A), because Compose's `SelectionContainer` over a `LazyColumn` crashes. More work, and it needs its own tests.

## Problems found
1. `SelectionContainer` over `LazyColumn`: `NoSuchElementException` when a selection is extended after its anchor row was disposed (Compose 1.13.0). Not reported upstream yet.
2. `SelectionContainer` has no Cmd+A on desktop (menu only).
3. No auto-scroll while drag-selecting, in all variants.
4. Tabs render as about one space wide; replacing them for display breaks byte-identical copy. Options for later: a tab-stop-aware rendering, or no tabs in sample codebases (a content-schema rule).
5. B/C block the UI thread ~0.3 s on open (whole-paragraph layout).
6. Measuring frames on macOS is fragile: an inactive or covered window is throttled to ~3 fps (the app cannot bring itself to the front on current macOS); `--measure` detects and flags this. Synthetic key events reach Compose only when sent to its key listener directly, because AWT drops key events for an inactive window.
7. JDK 25 prints a "restricted method" warning for Skiko's native library; packaging should add `--enable-native-access=ALL-UNNAMED`.
8. Material 3's default light surface is a pink-tinted colour; the app theme needs its own colours (cosmetic).

## Doc changes to make later (not done here)
- **§5.8 (docs/architecture/05-client.md):** replace "`CodeView`: `LazyColumn` of lines" with the chosen design; record the selection approach, the open cost, off-thread highlighting with a cache, and the tab rule.
- **ADR 0014 / §5.8 libraries:** Highlights 1.2.0 (KodeView dropped); Markdown renderer 0.46.0 while Kotlin is 2.4.x (0.47.0 needs Kotlin 2.5).
- **ADR 0020:** "Kotlin 2.4 and JVM target 25" is verified; Compose's `currentOs` is deprecated, use `org.jetbrains.compose.desktop:desktop-jvm` plus `material3` 1.13.0 (its own version line); stdlib resolves to 2.4.21; add `--enable-native-access=ALL-UNNAMED` to the packaged app's JVM options.
- **Plan D2 / ADR 0022:** define the scroll check precisely (for example: real frame cost p95 with vsync off ≤ 16.7 ms, and no frame over 25 ms with vsync on), and note that the window must stay in front while measuring.
- **ADR 0010 (UI tests):** desktop UI automation needs care on macOS (window activation, key routing); consider Compose's UI-test artifact for the few UI tests (a new dependency, to be approved).
- **Content model:** decide whether sample codebases may contain tabs and how long a file may be.
