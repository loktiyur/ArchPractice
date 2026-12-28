# 5. Client architecture

Roadmap part M1.5 ([#8](https://github.com/loktiyur/ArchPractice/issues/8)). Section 5 of [architecture.md](../architecture.md). Built on ADRs [0001](../adr/0001-ai-reviewer-engines.md), [0002](../adr/0002-client-technology.md), [0004](../adr/0004-backend-runs-locally-first.md), [0014](../adr/0014-client-structure.md), [0015](../adr/0015-ai-reviewer-on-mobile.md), the data model ([§1](../architecture.md#1-data-model)), the API contract ([§2](02-api-contract.md)) and configuration ([§6](06-versions-config.md)). New: [ADR 0019](../adr/0019-client-local-state.md) (Proposed).

**Markers:** **verify** = not yet confirmed in official docs; **to confirm in spike** = settled by M2; **M1.3** = defined by the review-flow design.

**Principle:** the smallest set of standard pieces. No DI framework, navigation framework, local database or MVI library (ADR 0014).

## 5.1 Modules and packages

| Module | Contains |
|---|---|
| `client/shared` | Kotlin Multiplatform: every screen and ViewModel, navigation, API client and DTOs, `ReviewSession`, and the interfaces platforms implement |
| `client/desktopApp` | `main()`, window, backend launcher, Claude Code executor, JSON-file storage, packaging. Bundles the backend boot JAR **as a resource only** (ADR 0014) |
| later `androidApp`, `iosApp/` | Entry points, secure key storage (ADR 0015) |

> **Kotlin note, source sets:** a multiplatform module has a folder per target: `commonMain` (all platforms), `jvmMain` (desktop), later `androidMain`/`iosMain`. `commonMain` can't use `java.*`, so process handling lives in `desktopApp`.

**Packages in `shared`** (root `archpractice.client`, final name in M3.1), by feature:

| Package | Contents |
|---|---|
| `app` | `App` root composable, `Screen`, `Navigator`, `AppContainer`, `ConnectedContainer`, theme |
| `api` | `HttpClient` factory, `ContentApi`, `AttemptApi`, `ReviewApi`, `CodebaseApi`, `dto/`, `ApiResult`, `ApiError`, `ProblemDetails` |
| `platform` | Interfaces: `BackendHost`, `TurnExecutor`, `SettingsStore`, `PendingTurnStore`, `AppLog` |
| `tasks` | Task list with filters; task detail (start, my attempts) |
| `exercise` | Exercise screen and steps, `WorkDocument` (§1.4), autosave, `decomposition/` |
| `review` | `ReviewSession`, review chat and summary screens |
| `codeviewer` | File tree, code view, `SyntaxHighlighter` adapter |
| `settings` | Settings screen |
| `ui` | Shared widgets: Markdown, error panel, save indicator, confirm dialog |

A feature holds `XxxScreen.kt` (composable, no logic), `XxxViewModel.kt`, `XxxUiState.kt`. **`desktopApp`:** `main.kt`, `DesktopPlatform`, `launcher/`, `claudecode/`, `storage/`.

Everything platform-specific is behind a `platform` interface passed through constructors, not `expect`/`actual`, so tests can use fakes.

## 5.2 Screens and navigation

| Screen | Shows |
|---|---|
| **Startup** / **Backend failure** (desktop, outside the stack) | Splash; or reason, console tail, Retry, Open log folder, "Is Docker running?" |
| `TaskList` (root) | Tasks with filters (type, level, topic) |
| `TaskDetail(taskId)` | Description, level picker, Start; my attempts (continue, delete with confirmation). `hasTwist` decides whether the step bar shows a twist |
| `Exercise(attemptId)` | Briefing → task → decomposition → solution → twist. One ViewModel owns `work` and autosave |
| `Review(attemptId)` | Review chat (Levels 2/3) |
| `Summary(attemptId)` | `attempt.summary`: scores, strengths, weaknesses, study next, Level 1 results |
| `Settings` | The `claude` path |

Review and summary are separate screens because they never edit `work`. A step bar shows all steps on all three screens.

```kotlin
sealed interface Screen {
    data object TaskList : Screen
    data class TaskDetail(val taskId: String) : Screen
    data class Exercise(val attemptId: Uuid) : Screen
    data class Review(val attemptId: Uuid) : Screen
    data class Summary(val attemptId: Uuid) : Screen
    data object Settings : Screen
}
```
> **Kotlin note:** a `sealed interface` is like Java 17's: the compiler knows every subtype, so `when (screen)` must cover all. A `data class` is like a record, plus `copy(...)`. A `data object` is a singleton.

- **`Navigator`** holds `StateFlow<List<BackStackEntry>>` with `push`, `pop`, `replaceTop`, `resetTo(TaskList)`. ViewModels get it in their constructor and call it directly.
- **Each entry** has its `Screen` and its own `ViewModelStore`. `App` provides the top entry as `LocalViewModelStoreOwner` and creates the ViewModel with `viewModel { connected.exerciseViewModel(id) }`. **Every operation that removes entries** (`pop`, `replaceTop`, `resetTo`) calls `clear()` on their stores, which cancels their `viewModelScope`. Own store per entry: **verify** in M4.10.
- **Final flush on removal:** `viewModelScope` is already cancelled in `onCleared()`, so `ExerciseViewModel` launches its last save in `appScope` (passed in its constructor).
- **Back:** top-bar button and `Esc`. The stack isn't persisted; a restart opens `TaskList`.
- **Startup and failure** are outside the stack: `App` shows `when (backendHost.state)`, so no ViewModel deals with "backend down".

### Opening an attempt: `currentStep` restores the position
`currentStep` is the furthest step reached and only moves forward (§1.3).

| `status` | Opens |
|---|---|
| `in_progress` | `Exercise` at `currentStep` |
| `review_pending`, `in_review` | `Review` |
| `completed` | `Summary` |
| `abandoned` | `Exercise`, read-only |

- **Viewed vs reached step:** the user may view earlier steps (client-only state). Editing follows the lock rule (§1.5); locked steps use the same components, read-only.
- **Next / Skip briefing** first flushes the pending save, then calls `POST /attempts/{id}/step` with `version`, and stores the new `version`. Moving to the twist asks for confirmation (it locks the answers). The twist step shows `attempt.twistContent`.
- **Submit:** Level 1 → `completed` → `replaceTop(Summary)`; Level 2/3 → `review_pending` → `replaceTop(Review)`.
- **`contentChanged = true`** on the attempt: a short notice ("This task was updated since you started"), on Exercise and Review.

## 5.3 ViewModels and state

```kotlin
class TaskListViewModel(private val contentApi: ContentApi, private val navigator: Navigator) : ViewModel() {
    private val _state = MutableStateFlow(TaskListUiState())
    val state: StateFlow<TaskListUiState> = _state            // read-only view for the screen

    init { viewModelScope.launch {                            // cancelled when the screen is removed
        val result = contentApi.listTasks()                   // all tasks once; the list is small
        _state.update { it.copy(all = result.toLoadable()) }
    } }

    fun onFilterChanged(filter: TaskFilter) = _state.update { it.copy(filter = filter) } // filtered locally
    fun onTaskClicked(id: String) = navigator.push(Screen.TaskDetail(id))
}
```
> **Kotlin note:** `launch` starts a coroutine (a light-weight task, like a virtual thread); `suspend` functions pause without blocking a thread. A `StateFlow` always holds a value; the screen reads it with `collectAsState()` (like React's `useState` plus a subscription). `it` is the implicit lambda parameter.

- **State:** one immutable `data class` per screen. Main data is `Loadable<T>` (`Loading` / `Ready(value)` / `Failed(error)`); short-lived things are plain fields (`saveStatus`, `dialog`, `message`).
- **Events:** public `onXxx()` functions. No event classes or reducers.
- **DTOs** are used directly in state unless a screen needs another shape.
- **Scopes:** `viewModelScope` (screen; `Dispatchers.Main.immediate`, needs `kotlinx-coroutines-swing` on desktop), `appScope` (whole app: launcher, final flushes, unconfirmed turns), one `Job` per review turn. `CancellationException` is always rethrown.
- **Errors:** `ApiError` → UI: `Network` → Retry panel (if the backend process died, the failure screen takes over); `404` → back to the list; `409` → handled by the caller; `400`/`422` → field messages; `413` → "answers too large"; `5xx` → generic message with Retry, details logged.

### Autosave of `work`
`ExerciseViewModel` holds `work`, `serverVersion`, `lastSentWork`, a `saving` flag and `saveStatus`. Everything runs on Main, so a plain flag is enough (no `Mutex`).
1. **Each edit** updates `work` and restarts a timer: `saveJob?.cancel(); saveJob = launch { delay(1.5.seconds); save() }` (delay tuned in M5).
2. **One save at a time:** if `saving` is set, mark dirty; when the save ends, save again if dirty.
3. **Request:** `PUT /attempts/{id}/work` with the whole document and `version`; size checked first (512 KB). `lastSentWork` = the document sent.
4. **Success:** store the new `version`; keep the local `work` (the user may have typed since).
5. **`409 version-conflict`:** stop autosaving; dialog "Changed somewhere else. Reload the saved version? Changes since the last save are lost." Never overwrite (ADR 0014). Also offering "copy my unsaved text" is open question 3.
6. **Network error:** stay dirty, "Not saved", retry with backoff (2, 5, 10, then 30 s). The lost request may have been applied, so the retry can get `409`: the client then re-reads the attempt and compares its `work` with **`lastSentWork`**. Equal → take the new `version` silently and send the current `work`; different → the conflict dialog.
7. **Flush points:** before Next/Submit, when the screen is removed (in `appScope`), and at quit (§5.6).
8. **Server status changes** (step, submit) return the new `version`.

## 5.4 API client layer

One `HttpClient` per backend connection, owned by `ConnectedContainer` (§5.9):

| Piece | Setting |
|---|---|
| Engine | Desktop OkHttp or CIO (open question 2, to confirm in spike M2.5); Android OkHttp; iOS Darwin |
| `ContentNegotiation` | `Json { ignoreUnknownKeys = true; encodeDefaults = true }`: new backend fields don't break the client, and fields with default values (e.g. `schemaVersion`) are always sent |
| `defaultRequest` | `url(baseUrl)` (ends with `/`) and `Authorization: Bearer <token>` |
| `SSE` | No automatic reconnect: after a drop the client reloads the transcript |
| `HttpTimeout` | ~15 s; none on SSE calls |
| `Logging` | Method, path, status, duration. Never headers or bodies |

- **API interfaces**, one function per M1.2 endpoint, each returning `ApiResult<T>`, so ViewModel tests use hand-written fakes; the Ktor implementations are tested with `MockEngine`. DTOs are hand-written `@Serializable` classes.
- **Notable DTO shapes (M1.2):** `GET /attempts/{id}` embeds `summary` (null until completed) and has `twistContent` and `contentChanged`; task detail has `hasTwist` (no `?level=`); `GET /codebases/{id}` returns `{id, title, stack, description, modules, files[]}` and the client builds the tree from the paths; `GET /codebases/{id}/file?path=` returns one file (the line count is computed locally).
- **Errors (RFC 9457)**, mapped in one helper:
```kotlin
sealed interface ApiResult<out T> { data class Ok<T>(val value: T) : ApiResult<T>; data class Err(val error: ApiError) : ApiResult<Nothing> }
sealed interface ApiError {
    data class Problem(val status: Int, val details: ProblemDetails) : ApiError  // type, title, detail + extensions
    data class Network(val cause: Throwable) : ApiError
    data class Unexpected(val status: Int?, val cause: Throwable?) : ApiError
}
```
  A sealed result instead of exceptions: Kotlin has no checked exceptions, so the compiler makes callers handle errors. The problem `type` (`version-conflict`, `invalid-state`, `transcript-moved`, `summary-invalid`, …) picks the handling; extensions such as `currentVersion`, `nextSeq`, `activeSessionId` are optional fields of `ProblemDetails`.
- **SSE** (server-run turns): a `POST` with a `text/event-stream` response. An error **before** the stream starts is `problem+json`; an error **during** it is an `error` event carrying the same problem JSON. Both become `ApiError.Problem`. Reading a problem body from Ktor's `sse({ method = Post; setBody(…) })` needs `bufferPolicy` (**verify** in M2.5); the fallback is a plain `preparePost(…).execute { }` that reads the `data:` lines itself.

## 5.5 Review on the client

`ReviewSession` (ADR 0014) hides where a turn runs; the screen only sees `Flow<ReviewEvent>` (`TurnStarted` (with `seq` and `kind`), `TextDelta`, `TurnCompleted`, `TurnFailed`, `TranscriptReloaded`, `Completed`).

- **Starting:** create the session with a device UUID (safe to retry). `409 invalid-state` with `activeSessionId` means another session is active: join it (`GET /review-sessions/{id}`).
- **Reviewer turn:** one at a time (Send disabled, guarded by a flag). In the MVP the desktop always uses Claude Code; tests use fakes. A user choice of executor comes with the Claude API executor.
  1. `GET …/turn-request` → `{expectedSeq, kind, bundle}`.
  2. Run `TurnExecutor.run(bundle)` with a new turn UUID (`kotlin.uuid`; UUIDv7 **verify**, §1.6), forwarding text deltas.
  3. Write a `PendingTurn` to `PendingTurnStore` (ADR 0019), then post it: `opening` / `follow_up` → `POST …/messages`; `summary` → `POST …/summary`. Summary turns don't stream: the bubble shows "Writing the summary…" ([§3.4](03-review-flow.md#34-the-prompt-bundle)).
  - **"Get the verdict" button:** enabled once the user has replied once and while no turn runs (`turnState == Idle`), hidden once the summary has started; it requests `turn-request?kind=summary`. At the turn limit the backend returns `summary` by itself, so the client just asks for the next turn ([§3.3](03-review-flow.md#33-the-turn-sequence)).
  4. `2xx` (or the stored message on a re-post) → delete the pending turn. Network error → keep it; re-post on session open and at app start. `409 transcript-moved` (with `nextSeq`) → discard it and reload the transcript. `422 summary-invalid` → run the summary again with a new turn UUID (the rejected one is dropped); after 2 failed re-runs, end the session as `failed`, with the reason.
- **Server-run turns** (Fake now, Claude API later) stream over SSE (§5.4). Mapping: `turn_started` → `TurnStarted`; `text_delta` → `TextDelta`; `message` and `summary` → `TurnCompleted`; `error` → `TurnFailed`. `: ping` comment lines are ignored (whether Ktor's SSE plugin drops them itself is checked in M2.5).
- **User turns** are posted the same way (device UUID + `expectedSeq`).
- **Abandon review:** `POST /review-sessions/{id}/abandon` with `version`; the attempt goes back to `review_pending`. Abandoning the attempt is refused while `in_review`, so the client abandons the session first, then the attempt.
- **`PendingTurn` file:** `turnId`, `kind`, `expectedSeq`, `content`, `model`, `meta`, `templateVersion` and `rerunCount`; the endpoint follows from `kind`. After a crash, a pending summary that returns `422` continues the re-run count from the file.
- **Failed review:** when the review can't finish (e.g. the summary still fails validation after the retries), the client ends the session with a `failureReason`, so it is stored as `failed`.
- **Review history:** the attempt screen lists its sessions (`GET /attempts/{id}/review-sessions`) with their status and failure reason. Each one opens read-only, so past discussions, failed ones included, stay readable.
- **Executor check** on entering the screen: "not installed", "not logged in", "plan limit reached" each get their own message with a link to Settings.
- **State:** transcript, streaming text, input, `turnState` (`Idle`, `WaitingForReviewer`, `Streaming`, `Posting`, `Failed(canRetry)`, `TimedOut`). The streaming bubble re-renders Markdown at most every ~80 ms. When the session completes → `replaceTop(Summary)`.

## 5.6 Desktop backend launcher (ADR 0004, §6.2–6.5)

```kotlin
interface BackendHost { val state: StateFlow<BackendState>; suspend fun start(); suspend fun stop() }
sealed interface BackendState {
    data object Starting : BackendState
    data class Ready(val connection: BackendConnection) : BackendState   // baseUrl + token
    data class Failed(val reason: LaunchFailure, val consoleTail: List<String>) : BackendState
    data object Stopped : BackendState
}
```
Mobile, and desktop after M9, use a `RemoteBackendHost` that is `Ready` at once.

| Step | `LocalBackendLauncher` |
|---|---|
| 1. Runtime and JAR | The bundled runtime and `backend.jar` from the app resources. Spike M2.4 must check that the jlink runtime is **JDK 25**, includes the JDK modules Spring needs (`java.sql`, `java.naming`, `java.management`, `jdk.unsupported`, …), and has `bin/java` (jpackage may strip native commands) |
| 2. Token | 32 bytes from `SecureRandom`, Base64url, new at each launch, in memory only |
| 3. Start | `ProcessBuilder(java, -jar, backend.jar)`. Environment only: `SPRING_PROFILES_ACTIVE=local`, `ARCHPRACTICE_TOKEN`, `ARCHPRACTICE_HANDSHAKE_FILE` (a new temp path), `ARCHPRACTICE_PARENT_PID` (`ProcessHandle.current().pid()`), `ARCHPRACTICE_LOG_DIR`, and `ARCHPRACTICE_DB_*` if set. The token is never in argv (`ps`). Bind address and random port come from `application-local.yml` |
| 4. Handshake | The backend writes its port to the handshake file when ready; the launcher polls the file. There is no stdout fallback (owner decision, M1.6) |
| 5. Console | stdout/stderr are always drained (a full pipe blocks the backend). Only the last ~200 lines are kept in memory for the failure screen; the backend writes `backend.log` itself |
| 6. Health | `GET /actuator/health` with the token, every 250 ms until `UP`, timeout 60 s; fails fast on `process.onExit()` |
| 7. Ready | `Ready(BackendConnection("http://127.0.0.1:$port/", token))` |

- **App dies:** the backend watches `ARCHPRACTICE_PARENT_PID` and exits (§6.3).
- **Shutdown:** flush autosaves and post pending turns (~2 s); cancel running turns; `process.destroy()` (SIGTERM, graceful) and wait up to 10 s; then `destroyForcibly()` on `descendants()` and the process. A JVM shutdown hook repeats the kill as a safety net.
- **Cmd+Q** must go through the same path, not end the JVM directly: set a `java.awt.Desktop` quit handler that closes the window, or `QuitStrategy.CLOSE_ALL_WINDOWS` (**verify** in the spike).
- **Failure screen:** `RuntimeMissing`, `JarMissing`, `ExitedEarly(code)`, `NoHandshake`, `HealthTimeout`; console tail, Retry (new launch, new token, stack reset), Open log folder (`~/Library/Logs/ArchPractice/`).
- Two app instances share one database; `409` covers it, so no single-instance lock.

## 5.7 Claude Code turn executor (ADR 0001)

```kotlin
interface TurnExecutor {
    suspend fun check(): ExecutorStatus                  // Ready, NotInstalled, NotLoggedIn, PlanLimit
    fun run(bundle: PromptBundle): Flow<ExecutorEvent>   // TextDelta, Completed(text, model, meta), Failed
}
```
Cancelling the collecting coroutine cancels the turn. Implementation: `desktopApp/claudecode/ClaudeCodeExecutor`; bundle shape from M1.3.

| Concern | Design |
|---|---|
| **Finding `claude`** | The Settings path, else known install locations (`~/.local/bin`, `~/.claude/local`, `/opt/homebrew/bin`, `/usr/local/bin`; final list in M7.4). Finder apps don't get the shell's `PATH` |
| **Command** | Question turns: `claude -p --output-format stream-json --verbose --include-partial-messages` plus the common flags. Summary turns (`bundle.outputSchema != null`): `claude -p --output-format json --json-schema <schema>` plus the common flags. **Common flags:** `--safe-mode --max-turns 1 --tools "" --disallowedTools "mcp__*" --strict-mcp-config --no-session-persistence --system-prompt-file <tmp>/system.md`. **Never `--bare`**: it skips the subscription login. No `--resume`. `ANTHROPIC_*` variables are removed from the environment; `maxOutputTokens` → `CLAUDE_CODE_MAX_OUTPUT_TOKENS` (**verify**) ([§3.10](03-review-flow.md#310-integrity-and-security)) |
| **Input** | `bundle.system` in `system.md` inside the temp folder; `context` + blank line + `turn` written to **stdin** as UTF-8, then stdin is closed. stdout and stderr are drained in **separate coroutines** while writing, because a 35k-token prompt can block on a full pipe |
| **Isolation** | Working folder: `Files.createTempDirectory("archpractice-turn-")` (owner-only, `0700`), deleted in `finally`; stale `archpractice-turn-*` folders are swept at app start. Only `system.md` (no hidden content) is written there. `--safe-mode` keeps the user's CLAUDE.md, hooks, plugins and MCP servers out: a pass/fail check with a hostile `~/.claude` in M7.4 ([§3.10](03-review-flow.md#310-integrity-and-security)) |
| **Output** | **Question turns:** stdout line by line (only complete lines), parsed by `type`: `stream_event` text deltas → `TextDelta`; `assistant` → full text (fallback); `result` → `Completed`, or `Failed` if `is_error`. **Summary turns:** one JSON object; `structured_output` if present → its JSON is the `content` posted to `POST …/summary`, one `Completed`, no deltas; absent → `Failed` (run again). Unknown types skipped; a malformed line is logged by length only. stderr is logged only when a run fails, at most 20 lines. Both modes are recorded as contract-test samples in M7.4 |
| **Errors** | Question turns: a `system` event with subtype `api_retry` whose `error` is `authentication_failed` → "not logged in", `rate_limit` → "plan limit reached"; plus `is_error` on `result`. Summary turns (JSON mode, no `api_retry` events): `is_error` plus the `result` text and the exit code (**verify** in M7.4) |
| **Timeouts** | Constants: first output 60 s; whole question turn 5 min; whole summary turn 10 min (no streamed output to watch). On timeout: kill, `TimedOut`, Retry |
| **Cancel / quit** | Snapshot `process.descendants()` first (orphans move to `launchd`), `destroy()` them and the process, `destroyForcibly()` after 2 s |
| **Retry** | A new run with a **new** turn UUID; the UUID is fixed once a run completes, so re-posting it is safe |

**Mobile (ADR 0015), interface level:** no Claude Code. Without an API key the review screen shows "Review pending, continue on desktop". With the user's key, an `ApiKeyTurnExecutor` in `shared` implements the same interface, reading the key from a platform `SecretStore`; `ReviewSession` doesn't change.

## 5.8 Code viewer and decomposition editor

**Libraries, to confirm in spike M2.1:** SnipMeDev Highlights or KodeView (fallback: a hand-written tokenizer producing `AnnotatedString`); mikepenz multiplatform-markdown-renderer. Trees are built by hand on `LazyColumn`.

- **`CodebaseBrowser`:** split pane inside `Exercise` (Type B task and solution steps), so the user reads code while writing the plan.
  - `FileTree`: `LazyColumn` of visible rows from the flat `files[]` paths, with expand/collapse.
  - `CodeView`: `LazyColumn` of lines with a line-number gutter, highlighted through our `SyntaxHighlighter` interface.
  - `CodeViewerState`: a plain state holder owned by `ExerciseViewModel` (open file, expanded folders, an in-memory cache; content is immutable per content hash).
  - Selection and copy across a `LazyColumn` is a spike pass/fail criterion. "Mark as affected" writes to `work.solution.changePlan` through autosave.
- **Decomposition editor:** the flat node list (§1.4) shown as `LazyColumn` rows; operations are pure functions (indent, outdent, move, add, delete) with buttons and shortcuts, no drag and drop (ADR 0014). In the twist step, edits are saved as `twist.nodeChanges` against the locked tree. Details: M5.4 screen design.

## 5.9 Wiring by hand

```kotlin
class AppContainer(val platform: PlatformServices) {           // lives for the whole app
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val navigator = Navigator()
    var connected: ConnectedContainer? = null                  // built on BackendState.Ready
        private set
}

class ConnectedContainer(conn: BackendConnection, app: AppContainer) {  // one per backend connection
    private val http = createHttpClient(app.platform.httpEngine(), conn)
    private val attempts = KtorAttemptApi(http)
    // … the other APIs
    fun taskListViewModel() = TaskListViewModel(KtorContentApi(http), app.navigator)
    fun exerciseViewModel(id: Uuid) = ExerciseViewModel(id, attempts, app.navigator, app.appScope)
}
```
- `PlatformServices` (implemented by `DesktopPlatform`) supplies `BackendHost`, `TurnExecutor`, `SettingsStore`, `PendingTurnStore`, `AppLog` and the Ktor engine.
- When the backend becomes `Ready`, `App` builds a `ConnectedContainer`; Retry after a failure builds a new one (new port and token) and resets the stack. No nullable API fields and no `!!`.
- No DI framework: about ten objects in one readable file (ADR 0014).
- `main.kt` builds both containers, starts the backend in `appScope`, opens the window; closing runs the shutdown (§5.6), then `exitApplication()`.

## 5.10 Testing (ADR 0010)

| Level | What | Tools |
|---|---|---|
| ViewModels (most tests) | State, navigation, autosave (debounce, one save at a time, `lastSentWork` compare, conflict dialog), review turn states | `commonTest`, `kotlinx-coroutines-test` (`runTest`, `advanceTimeBy`, `Dispatchers.setMain`), hand-written fakes |
| Pure functions | Tree operations, twist diff, problem mapping | `commonTest` |
| API client | Token header, problem mapping, SSE `error` events | Ktor `MockEngine` |
| Executor | stream-json parser against a recorded sample (contract test); process handling (stdin, timeouts, kill tree, error exit) | A **fake `claude` shell script** in `desktopApp` test resources: prints recorded lines, can sleep, start a child process, or exit with an error |
| Launcher | Handshake file, health wait, kill on stop, failure reasons | A tiny fake backend process |
| UI (a few) | Task filters, decomposition shortcuts, conflict dialog | Compose UI tests on desktop; xvfb on Linux CI (**verify**) |

## 5.11 Owner decisions (2026-12-27)
1. **Client-local state:** small JSON files, no local database ([ADR 0019](../adr/0019-client-local-state.md)).
2. **Desktop Ktor engine:** OkHttp, the same as on Android, unless spike M2.5 shows a problem.
3. **`409` dialog:** Reload only for the MVP; revisit in M9.
4. **Claude Code tools for Type B:** none; the bundle carries the relevant files (M1.3).

**Follow-ups:** M2.4 runtime checks (JDK 25, modules, `bin/java`); M2.5 SSE on `POST`; M4.10 own `ViewModelStore` per entry; M7.4 `claude` locations, settings isolation, error samples; spike: Cmd+Q path.
