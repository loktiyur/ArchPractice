# 5. Client architecture

Roadmap part M1.5 ([#8](https://github.com/loktiyur/ArchPractice/issues/8)). Section 5 of [architecture.md](../architecture.md).

**Built on:** [ADR 0001](../adr/0001-ai-reviewer-engines.md) (turn executors), [ADR 0002](../adr/0002-client-technology.md) (Kotlin + Compose Multiplatform), [ADR 0004](../adr/0004-backend-runs-locally-first.md) (backend as a child process), [ADR 0014](../adr/0014-client-structure.md) (client structure), [ADR 0015](../adr/0015-ai-reviewer-on-mobile.md) (mobile reviewer), and the data model in [architecture.md §1](../architecture.md#1-data-model). New: [ADR 0019](../adr/0019-client-local-state.md) (Proposed).

**Markers used below:**
- **verify:** a library or tool fact not yet confirmed against official docs.
- **to confirm in spike:** decided by the M2 spike ([ADR 0002](../adr/0002-client-technology.md)).
- **M1.2 / M1.3:** the exact endpoint, DTO or event comes from the API contract (M1.2) or the review flow (M1.3). This document only describes the client-side abstraction.
- **(pending owner decision):** a recommendation the owner has to confirm.

**Principle:** the smallest set of standard pieces. No DI framework, no navigation framework, no local database, no MVI library ([ADR 0014](../adr/0014-client-structure.md)). Every piece below says why it exists.

---

## 5.1 Modules and packages

| Module | Contains | Depends on |
|---|---|---|
| `client/shared` | Kotlin Multiplatform. Every screen and ViewModel, navigation, the API client and DTOs, the review session, the interfaces that platforms implement | Compose Multiplatform, lifecycle-viewmodel, Ktor client, kotlinx.serialization, kotlinx.coroutines |
| `client/desktopApp` | `main()`, the window, the backend launcher, the Claude Code executor, file-based local storage, packaging (`.dmg`) | `client/shared`; the backend's boot JAR **as a resource only** (Gradle forbids using backend classes, ADR 0014) |
| later `client/androidApp`, `iosApp/` | Entry points, secure key storage, the own-API-key executor wiring (ADR 0015) | `client/shared` |

> **Kotlin note, source sets:** a multiplatform module has one folder per target: `commonMain` (code for every platform), `jvmMain` (desktop), later `androidMain` and `iosMain`. Tests mirror them (`commonTest`, …). `commonMain` cannot use `java.*` classes. This is why process handling lives in `desktopApp`, not in `shared`.

**Packages in `client/shared`** (root `archpractice.client`, final name in M3.1). By feature, so one feature's screen, ViewModel and state sit together:

| Package | What's in it | Why it exists |
|---|---|---|
| `app` | `App` composable (root), `Screen`, `Navigator`, `AppContainer`, theme | One place for the shell and the wiring |
| `api` | `HttpClient` factory, one API class per backend area (`ContentApi`, `AttemptApi`, `ReviewApi`, `CodebaseApi`), `dto/`, `ApiResult`, `ApiError`, `ProblemDetails` | The only code that knows HTTP |
| `platform` | Interfaces that each platform implements: `BackendHost`, `TurnExecutor`, `SettingsStore`, `PendingTurnStore`, `AppLog` | Lets common code use processes, files and secure storage without knowing the platform |
| `tasks` | Task list with filters, task detail (start an attempt, list my attempts at this task) | MVP scope item 2 |
| `exercise` | Exercise screen and its steps, the `WorkDocument` model (§1.4), autosave, `decomposition/` (tree editor and its pure tree operations) | The exercise flow |
| `review` | `ReviewSession`, `ReviewEvent`, review chat screen, summary screen | AI review and results |
| `codeviewer` | File tree, code view, the `SyntaxHighlighter` adapter | Type B tasks |
| `settings` | Settings screen (executor, `claude` path, timeouts) | Executor is a client setting (§1.1) |
| `ui` | Shared widgets: Markdown text, error panel, loading, save indicator, confirm dialog | Avoids copies in every feature |

Inside a feature: `XxxScreen.kt` (composable, no logic), `XxxViewModel.kt`, `XxxUiState.kt`.

**Packages in `client/desktopApp`:** `main.kt`, `DesktopPlatform` (implements the `platform` interfaces), `launcher/` (backend process), `claudecode/` (executor and stream-json parser), `storage/` (JSON files, [ADR 0019](../adr/0019-client-local-state.md)).

## 5.2 Screens and navigation

### Screens
| Screen | Shows | Notes |
|---|---|---|
| **Startup** (desktop) | Splash while the backend starts | Outside the stack, see below |
| **Backend failure** (desktop) | Reason, last log lines, Retry, Open log folder, checklist (Docker / PostgreSQL running?) | Outside the stack |
| `TaskList` | Tasks with filters (type, level, topic) | Root of the stack |
| `TaskDetail(taskId)` | Short description, level picker, Start; my attempts at this task (continue, delete with confirmation) | Starting is safe to retry: the attempt UUID is made on the device before the call |
| `Exercise(attemptId)` | Steps briefing → task → decomposition → solution → twist | One ViewModel owns the `work` document and its autosave |
| `Review(attemptId)` | Review chat (Level 2/3) | Own ViewModel: session, streaming, executor |
| `Summary(attemptId)` | Scores per rubric area, strengths, weaknesses, study next; Level 1 results per question | Read-only |
| `Settings` | Executor, `claude` path, timeouts | |

**Why review and summary are separate screens:** they never edit `work`, and they have their own data (session, summary). Keeping them apart keeps `ExerciseViewModel` focused on answers and autosave. A step bar at the top shows all seven steps on all three screens, so the user still sees one flow.

### Navigation: a screen stack ([ADR 0014](../adr/0014-client-structure.md))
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
> **Kotlin note:** a `sealed interface` is like a Java 17 sealed interface: the compiler knows every subtype, so a `when (screen)` must cover all of them. A `data class` is like a Java record (`equals`, `hashCode`, `toString`, plus `copy(...)`). A `data object` is a singleton with a readable `toString`.

- **`Navigator`** holds `StateFlow<List<BackStackEntry>>` with `push`, `pop`, `replaceTop`, `resetTo(TaskList)`. ViewModels get the `Navigator` in their constructor and call it directly; no navigation events or channels.
- **Each `BackStackEntry`** has its `Screen` and its own `ViewModelStore`. `App` provides the top entry as the `LocalViewModelStoreOwner` and creates the screen's ViewModel with `viewModel { container.xxxViewModel(...) }`. On `pop`, the navigator calls `viewModelStore.clear()`, which cancels that ViewModel's coroutines. Compose Multiplatform provides a common `ViewModelStoreOwner` and requires an initializer for `viewModel { }` (checked in the KMP docs); using our own store per entry: **verify** in M4.6.
- **Back:** a back button in the top bar and `Esc`. Popping the root does nothing.
- **Not persisted:** after a restart the app opens on `TaskList`. The user continues an attempt from `TaskDetail`.
- **Startup and failure** are not stack entries. `App` shows `when (backendHost.state)`: `Starting` → splash, `Failed` → failure screen, `Ready` → the stack. No screen can work without the backend, so this keeps "backend down" out of every ViewModel.

### Opening an attempt: `current_step` restores the position
`current_step` is the furthest step reached and only moves forward (§1.3). Opening an attempt reads it and routes:

| `status` | `current_step` | Opens |
|---|---|---|
| `in_progress` | `briefing` … `twist` | `Exercise`, at `current_step` |
| `review_pending`, `in_review` | `review` | `Review` |
| `completed` | `summary` | `Summary` |
| `abandoned` | any | `Exercise`, read-only |

- **Viewed step vs reached step:** the user may go back to view earlier steps. The viewed step is client-only state. What can be edited follows the lock rule (§1.5): `decomposition` and `solution` while `current_step` is one of them; only `twist` after that; nothing once submitted. Read-only steps show the same components with editing turned off.
- **Moving forward** is an explicit action ("Next", "Skip briefing"), never a side effect of autosave. It first flushes the pending save, then calls the advance endpoint with the current `version` (M1.2), and stores the new `version` from the response.
- **Moving to the twist** needs a confirmation dialog: it locks the original answers.
- **Submit:** Level 1 → `completed` → `replaceTop(Summary)`. Level 2/3 → `review_pending` → `replaceTop(Review)`. Tasks without a twist submit from the solution step.

## 5.3 ViewModels and state

### Pattern
```kotlin
class TaskListViewModel(
    private val contentApi: ContentApi,
    private val navigator: Navigator,
) : ViewModel() {
    private val _state = MutableStateFlow(TaskListUiState())
    val state: StateFlow<TaskListUiState> = _state     // read-only view for the screen

    init { load() }

    fun onFilterChanged(filter: TaskFilter) {
        _state.update { it.copy(filter = filter) }      // copy = new immutable state
        load()
    }

    fun onTaskClicked(id: String) = navigator.push(Screen.TaskDetail(id))

    private fun load() = viewModelScope.launch {         // cancelled when the screen is popped
        _state.update { it.copy(tasks = Loadable.Loading) }
        val result = contentApi.listTasks(_state.value.filter)
        _state.update { it.copy(tasks = result.toLoadable()) }
    }
}
```
> **Kotlin note:** `launch` starts a coroutine, a light-weight task (like a virtual thread). `suspend` functions such as `listTasks` pause without blocking a thread. `StateFlow` always holds a current value; the screen reads it with `collectAsState()` (like `useState` plus a subscription in React). `it` is the implicit lambda parameter.

- **State:** one immutable `data class XxxUiState` per screen. The screen's main data is a `Loadable<T>`:
  ```kotlin
  sealed interface Loadable<out T> {
      data object Loading : Loadable<Nothing>
      data class Ready<T>(val value: T) : Loadable<T>
      data class Failed(val error: UiError) : Loadable<Nothing>
  }
  ```
  Short-lived things are plain fields: `saveStatus`, `dialog: DialogUi?`, `message: UserMessage?` (shown once, cleared by `onMessageShown()`).
- **Events:** plain public functions named `onXxx(...)`. The screen calls them; they update state or call the navigator. No event classes, no reducers.
- **DTOs in state:** the UI uses the DTOs directly unless a screen needs a different shape (e.g. the flattened tree rows). A mapping layer for every DTO would be code with no benefit yet.

### Coroutine scopes
| Scope | Lifetime | Used for |
|---|---|---|
| `viewModelScope` | Until the screen is popped | Loading, autosave, a running review turn |
| `AppContainer.appScope` (`SupervisorJob`) | Whole app | Backend launcher, sending unconfirmed turns, final flush at quit |
| One `Job` per review turn | One turn | Cancel and timeout kill only that turn |

- `viewModelScope` uses `Dispatchers.Main.immediate`. On desktop this needs `kotlinx-coroutines-swing` (checked in the KMP docs).
- Ktor calls suspend without blocking, so no dispatcher switch is needed for HTTP. File and process I/O in `desktopApp` runs on `Dispatchers.IO`.
- `CancellationException` is always rethrown, never turned into an error state.

### Errors and loading
The API layer returns `ApiResult<T>` (§5.4). ViewModels turn `ApiError` into `UiError`:

| `ApiError` | UI |
|---|---|
| `Network` (backend not reachable) | Error panel with Retry. If the desktop backend process died, `BackendHost` reports `Failed` and the failure screen replaces the stack |
| `Problem` 404 | "Not found" (e.g. an attempt deleted on another device), back to the list |
| `Problem` 409 | Handled by the caller: autosave conflict (below) or review transcript moved on (§5.5) |
| `Problem` 400 / 422 | Field messages from the problem's details (M1.2) |
| `Problem` 413 | "Your answers are too large to save" (512 KB limit, §1.4) |
| `Problem` 5xx, `Unexpected` | Generic message with Retry; details go to the log |

### Autosave of the `work` document
`ExerciseViewModel` owns `work: WorkDocument` (kotlinx.serialization classes for §1.4), `serverVersion: Long` and `saveStatus`.

1. **Every edit** updates `work` in the state immediately and marks it dirty.
2. **Debounce:** each edit restarts a timer (`saveJob?.cancel(); saveJob = launch { delay(1.5.seconds); save() }`). The delay is tuned in M5. A restartable `Job` is simpler to read than `Flow.debounce` for a first Kotlin project.
3. **One save at a time** (a `Mutex`). If the user typed during a save, another save follows with the new `version`.
4. **The request** sends the whole document plus the last `version` (header or body field: M1.2). The client checks the serialized size first (512 KB).
5. **On success:** store the returned `version`. Don't replace the local `work` with the response, because the user may have typed since.
6. **On `409`:** stop autosaving and show a dialog: "This attempt was changed somewhere else. Reload the saved version? Changes made here since the last save will be lost." The client never overwrites (ADR 0014). Whether to also offer "copy my unsaved text" is open question 3. A `409` for a change to a locked part (§1.5) means a client bug: same dialog, logged as an error.
7. **On a network error:** stay dirty, show "Not saved", retry with backoff (2 s, 5 s, 10 s, then every 30 s). A save may have been applied even though its response was lost; the retry then gets a `409`. So after a network error, a `409` first re-reads the attempt: if the stored `work` equals what was sent, the client takes the new `version` silently; otherwise it shows the conflict dialog.
8. **Flush points:** before advancing a step, when the screen is popped, and when the app quits (bounded wait, §5.6).
9. **Status changes made by the server** (advance, submit) return the new `version` (§1.5), which replaces `serverVersion`.

The save indicator shows: Saved · Saving… · Not saved (retrying) · Conflict.

## 5.4 API client layer

**One `HttpClient`** per backend connection, built by `AppContainer` from a `BackendConnection(baseUrl, token)`:

| Ktor piece | Setting | Why |
|---|---|---|
| Engine | Desktop: OkHttp or CIO (**to confirm in spike** M2.5, open question 2). Android: OkHttp. iOS: Darwin | Passed in by the platform |
| `ContentNegotiation` + kotlinx.serialization | `ignoreUnknownKeys = true` | New backend fields don't break older clients |
| `defaultRequest` | `url(baseUrl)` (ends with `/`) and the token header | Every request carries the per-launch token. Header name and scheme: **M1.2** (assumed `Authorization: Bearer …`) |
| `SSE` | No automatic reconnect (`maxReconnectionAttempts = 0`) | After a drop the client reloads the stored transcript instead of resuming (§5.5) |
| `HttpTimeout` | Normal requests ~15 s; no request timeout on SSE calls | A review stream may run for minutes |
| `Logging` | Method, path, status, duration. Never headers or bodies | The token and answers stay out of logs |

`defaultRequest`, `expectSuccess` / `HttpResponseValidator`, and the `SSE` plugin with `incoming: Flow<ServerSentEvent>` were checked in the Ktor docs. Which desktop engines support SSE, and setting the HTTP method and body on an `sse { }` call: **verify** in M2.5.

- **Host and Origin:** Ktor sets `Host` to `127.0.0.1:<port>` and sends no `Origin`, which passes the backend's checks (ADR 0004). **Verify** with the backend filter in M2.3.
- **Later (M9):** the same client with a remote `baseUrl` and the user's auth token instead of the launch token. `BackendConnection` covers both.

**API classes.** One interface per backend area, one function per endpoint from M1.2, each returning `ApiResult<T>`:
```kotlin
interface AttemptApi {
    suspend fun get(id: Uuid): ApiResult<AttemptDto>
    suspend fun saveWork(id: Uuid, work: WorkDocument, version: Long): ApiResult<VersionDto>
    // … the rest as defined in M1.2
}
```
- **Interfaces** so ViewModel tests use small hand-written fakes. The Ktor implementations are tested with Ktor's `MockEngine`.
- **DTOs** are hand-written `@Serializable` data classes in `api/dto`. The drift check against the backend's OpenAPI is decided in M1.2 (the plan review leans to hand-written DTOs plus a CI check).

**Errors (RFC 9457).** All mapping is in one helper, so no caller parses HTTP:
```kotlin
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val error: ApiError) : ApiResult<Nothing>
}
sealed interface ApiError {
    data class Problem(val status: Int, val details: ProblemDetails) : ApiError
    data class Network(val cause: Throwable) : ApiError
    data class Unexpected(val status: Int?, val cause: Throwable?) : ApiError
}
@Serializable
data class ProblemDetails(val type: String = "about:blank", val title: String? = null,
    val status: Int? = null, val detail: String? = null, val instance: String? = null)
    // + optional extension members (top-level in RFC 9457), e.g. field errors: defined in M1.2
```
- Results instead of exceptions: Kotlin has no checked exceptions, so a sealed result makes the compiler remind callers to handle errors.
- A non-2xx response with `application/problem+json` becomes `Problem`; anything else becomes `Unexpected`. The problem `type` URI tells conflicts apart (stale `version`, locked part changed, transcript moved on): exact URIs from **M1.2**.
- `401` on desktop means the token doesn't match (a bug or a restarted backend): logged, and the app restarts the backend connection.

**SSE for review streaming.** Used when a backend-side executor (Fake now, Claude API later) produces the turn (ADR 0001). `ReviewApi` exposes it as `Flow<ServerReviewEvent>`; event names and payloads are defined in **M1.3**. Cancelling the collecting coroutine closes the connection.

## 5.5 Review on the client

`ReviewSession` (ADR 0014) hides where a turn runs. The review screen only sees `Flow<ReviewEvent>`:
```kotlin
sealed interface ReviewEvent {
    data object TurnStarted : ReviewEvent
    data class TextDelta(val text: String) : ReviewEvent
    data class TurnCompleted(val message: MessageDto) : ReviewEvent   // confirmed by the backend
    data class TurnFailed(val error: TurnError) : ReviewEvent          // timed out, not logged in, …
    data object TranscriptReloaded : ReviewEvent                       // after a 409
}
```

**One reviewer turn:**
1. `ReviewViewModel` calls `session.nextReviewerTurn()`. Only one turn runs per session: Send is disabled while one runs, and the session guards with a flag.
2. Depending on the executor setting (M1.2/M1.3):
   - **Client executor** (Claude Code on desktop; own API key on mobile later): the session fetches the next turn's prompt bundle and `expectedSeq`.
   - **Server executor** (Fake, later Claude API): the session asks the backend to run the turn, and reads the answer as an SSE stream (a `POST` with an SSE response, in the current M1.2 draft).
3. **Client executor:** the session creates the turn UUID (`kotlin.uuid`; UUIDv7 if available, §1.6, **verify**), runs `TurnExecutor.run(bundle)`, and forwards text deltas.
4. **On completion:** the session first writes a `PendingTurn` (session ID, turn ID, `expectedSeq`, content, executor, model, meta) to `PendingTurnStore` ([ADR 0019](../adr/0019-client-local-state.md)), then posts it.
   - `2xx`, or the stored message for a re-post with the same ID and content: delete the pending turn, emit `TurnCompleted`.
   - Network error: keep it. Unconfirmed turns are re-posted when the session is opened again and at app start.
   - `409` (transcript moved on, e.g. another device posted first): discard the local turn, reload the transcript, emit `TranscriptReloaded`.
5. **User turns** are posted the same way (device UUID + `expectedSeq`), straight from the input box.

**Executor choice** comes from `SettingsStore`. On entering the review screen, `TurnExecutor.check()` runs. "Not installed", "not logged in" and "plan limit reached" each get their own message with a link to Settings (ADR 0001).

**Review screen state:** transcript, streaming text, input text, `turnState` (`Idle`, `WaitingForReviewer`, `Streaming`, `Posting`, `Failed(error, canRetry)`, `TimedOut`), executor status. Starting a session uses a device UUID, so it is safe to retry (§1.3). When the session completes (M1.3), the screen does `replaceTop(Summary)`.

**Streaming Markdown:** re-rendering Markdown on every token is wasteful. The screen updates the streaming bubble at most every ~80 ms.

## 5.6 Desktop backend launcher ([ADR 0004](../adr/0004-backend-runs-locally-first.md))

**Interface in `shared/platform`, implementation in `desktopApp/launcher`:**
```kotlin
interface BackendHost {
    val state: StateFlow<BackendState>
    suspend fun start()
    suspend fun stop()
}
sealed interface BackendState {
    data object Starting : BackendState
    data class Ready(val connection: BackendConnection) : BackendState
    data class Failed(val reason: LaunchFailure, val logTail: List<String>) : BackendState
    data object Stopped : BackendState
}
```
Mobile, and desktop after M9, use a `RemoteBackendHost` that is `Ready` at once with the configured URL.

**`LocalBackendLauncher` start sequence:**

| Step | What happens | Notes |
|---|---|---|
| 1. Find runtime and JAR | The bundled Java runtime and `backend.jar` from the app's resources folder | The jlink runtime that jpackage builds may have no `bin/java` (native commands stripped by default): **verify in spike M2.4**. This is the main launcher risk |
| 2. Token | 32 bytes from `SecureRandom`, Base64url | New at every launch, kept in memory only |
| 3. Start | `ProcessBuilder(java, -jar, backend.jar)`. Environment: token, `server.address=127.0.0.1`, port `0` (random), profile `local`, database settings, log folder | Token in the **environment**, not in arguments (visible in `ps`). Variable names: **M1.6** |
| 4. Port handshake | The backend prints one marker line on stdout when its web server is up, e.g. `ARCHPRACTICE_PORT=54321` | Needs a ~10-line listener in the backend (M2.2). Alternative: Spring Boot's port-file writer (**verify**) |
| 5. Drain output | stdout and stderr (merged) are read line by line on `Dispatchers.IO` and copied to `backend.log` | Must always be drained, otherwise the pipe buffer fills and the backend blocks |
| 6. Health wait | Poll the health endpoint (with the token; path from M1.2: ADR 0004 names `/actuator/health`, the M1.2 draft `/health`) every 250 ms until `UP`, timeout 60 s (configurable) | Fails fast if the process exits (`process.onExit()`) |
| 7. Ready | `BackendState.Ready(BackendConnection("http://127.0.0.1:$port/", token))` | `AppContainer` builds the `HttpClient` |

**If the app dies:** recommendation, the backend exits when its **stdin reaches end-of-file**. The OS closes the pipe when the parent process dies, even after `kill -9`. Alternative: pass the app's PID and use `ProcessHandle.of(pid).onExit()` in the backend. Backend-side, `local` profile only: follow-up for M1.6/M2.2.

**Shutdown** (window closed or Cmd+Q):
1. Flush pending autosaves and post pending turns (bounded, ~2 s).
2. Cancel running Claude Code turns (§5.7).
3. `process.destroy()` (SIGTERM, so Spring shuts down gracefully); wait up to 10 s on `onExit()`.
4. Still running: `destroyForcibly()` on `process.descendants()` and the process.
5. A JVM shutdown hook repeats steps 3–4 as a safety net.

`ProcessHandle`, `descendants()`, `destroy()`, `destroyForcibly()` and `onExit()` are standard JDK APIs (Java 9+). Not checked with context7 (not a library there).

**Failure screen:** reasons are `RuntimeMissing`, `JarMissing`, `ExitedEarly(code)`, `NoPortHandshake`, `HealthTimeout`. It shows the last ~50 log lines, Retry (a new launch, new token; the stack resets to `TaskList`), Open log folder, and a short checklist ("Is Docker running? `docker compose up -d`"). A clear "PostgreSQL unreachable" message would need the backend to print a marker for it: follow-up for M1.6.

**Logs:** `backend.log` and `client.log` in the macOS logs folder (`~/Library/Logs/ArchPractice/`). Location, rotation and format: **M1.6**.

**Two app windows or instances** share one database. That's safe: `409` handles concurrent edits. No single-instance lock.

## 5.7 Claude Code turn executor ([ADR 0001](../adr/0001-ai-reviewer-engines.md))

**Interface in `shared/platform`, implementation `desktopApp/claudecode/ClaudeCodeExecutor`:**
```kotlin
interface TurnExecutor {
    val id: ExecutorId                                // claude_code, claude_api_own_key, fake
    suspend fun check(): ExecutorStatus               // Ready, NotInstalled, NotLoggedIn, …
    fun run(bundle: PromptBundle): Flow<ExecutorEvent> // TextDelta, Completed(text, model, meta), Failed
}
```
Cancelling the coroutine that collects the flow cancels the turn. The `PromptBundle` shape comes from **M1.3**.

| Concern | Design |
|---|---|
| **Finding `claude`** | 1. The path from Settings. 2. Known install locations (e.g. `~/.local/bin/claude`, `~/.claude/local/claude`, `/opt/homebrew/bin/claude`, `/usr/local/bin/claude`; final list in M7.4, **verify**). Apps started from Finder don't get the shell's `PATH` |
| **Checks** | `claude --version` (recorded in `meta`). Telling "not logged in" and "plan limit reached" apart: from the `result` event (`is_error`) and the exit code, with recorded samples in M7.4 (**verify**) |
| **Command** | `claude -p --output-format stream-json --verbose --include-partial-messages --tools "" --strict-mcp-config --no-session-persistence`, plus `--model` if set. No `--resume` |
| **Input** | The prompt is written to **stdin**, then stdin is closed. `claude -p` reads plain text from stdin (checked) |
| **Isolation** | Working folder: a new empty temp folder (`Files.createTempDirectory`), deleted recursively in `finally`. `--tools ""` turns off all built-in tools and `--strict-mcp-config` skips the user's MCP servers (both checked). Keeping the user's own `CLAUDE.md`, hooks and settings out of the review: **verify** in M7.4 (e.g. `--setting-sources`) |
| **Output** | stdout read line by line (`readLine` only returns complete lines, so partial lines wait). Each line is parsed with `ignoreUnknownKeys`, by `type`: `stream_event` text deltas → `TextDelta`; `assistant` → full text (fallback); `result` → `Completed` (text, usage, duration) or `Failed` if `is_error`. Unknown types are skipped; malformed lines are logged and skipped. stderr goes to `client.log`. The posted content is the final text, not the joined deltas |
| **Timeouts** | First output (default 60 s) and whole turn (default 5 min), both in Settings. On timeout: kill, `Failed(TimedOut)`, Retry button |
| **Cancel / quit** | Stop button or app quit: take a snapshot of `process.descendants()`, `destroy()` them and the process, after 2 s `destroyForcibly()` what remains. Descendants are listed **first**, because after the parent dies they move to `launchd` and can't be found |
| **Retry** | A new run of the same bundle with a **new** turn UUID. The UUID is fixed only when a run completes, so re-posting that stored turn is safe (§1.3) |
| **Contract test** | The stream-json parser is tested against a recorded sample in `desktopApp` test resources, because the CLI format may change |

`--include-partial-messages` (needs `-p` and `stream-json`), `--verbose` with `stream-json`, `--tools`, `--strict-mcp-config`, `--no-session-persistence`, plain-text stdin, and `is_error` on a `success` result were checked in the Claude Code CLI docs. The `stream_event` and `result` field names: **verify** with a recorded sample in M7.4. Terms of use: M7.0.

**Mobile, at interface level only ([ADR 0015](../adr/0015-ai-reviewer-on-mobile.md)):**
- No `ClaudeCodeExecutor`. With no API key set, the review screen shows "Review pending, continue on desktop" for `review_pending` attempts.
- With the user's own key: an `ApiKeyTurnExecutor` in `shared` implements the same `TurnExecutor`. It calls the Claude API through Ktor and reads the key from a `SecretStore` (Android Keystore, iOS Keychain: platform code). `ReviewSession` and the review screen don't change.

## 5.8 Code viewer and decomposition editor

**Libraries, all to confirm in spike (M2.1):** SnipMeDev Highlights or KodeView for highlighting (fallback: a small hand-written tokenizer producing `AnnotatedString`); mikepenz multiplatform-markdown-renderer for task, briefing and chat text. Trees are built by hand on `LazyColumn` (ADR 0014).

**Code viewer (`codeviewer`):**
| Component | Role |
|---|---|
| `CodebaseBrowser` | Split pane: file tree left, code right. Used inside `Exercise` (task and solution steps of Type B tasks), not its own screen, so the user reads code while writing the plan |
| `FileTree` | `LazyColumn` of the visible rows (flattened by a pure function), indentation, expand/collapse |
| `CodeView` | `LazyColumn` of lines with a line-number gutter; each line an `AnnotatedString` from `SyntaxHighlighter` |
| `SyntaxHighlighter` | Our interface over the chosen library, so it can be swapped for the fallback |
| `CodeViewerState` | A plain state holder (not a ViewModel) created by `ExerciseViewModel` in its scope: open file, expanded folders, an in-memory cache of fetched files. Content is immutable per content hash, so caching is safe |

- **Selection and copy** across a `LazyColumn` (`SelectionContainer` with recycled rows) is a spike pass/fail criterion.
- **"Mark as affected"** on a file or folder adds it to `work.solution.changePlan.affectedFiles` / `affectedModules`, through the normal autosave.

**Decomposition editor (`exercise/decomposition`):**
- **Data:** the flat node list from §1.4 (`id`, `parentId`, `position`). The UI is a `LazyColumn` of rows from a pure `flatten(nodes, collapsedIds)`.
- **Operations** are pure functions `(List<Node>, …) -> List<Node>` in `TreeOps.kt`: add sibling, add child, delete subtree (with confirmation), indent (becomes the last child of the previous sibling), outdent (becomes the next sibling of its parent), move up/down among siblings, edit title/notes. Positions are renumbered after each operation. Pure functions are easy to unit-test.
- **Input:** buttons on the selected row, plus shortcuts (Tab / Shift+Tab, Alt+↑/↓, Enter for a new sibling). No drag and drop (ADR 0014). Shortcut clashes with text fields (Tab): settled in the M5.4 screen design.
- **Per level:** Levels 1/2 show the option picker on a node (and the justification at Level 2); Level 3 is free text.
- **Twist step:** the original tree is locked (§1.5). The editor works on the original with `twist.nodeChanges` applied; on save, a pure diff against the locked original produces `nodeChanges` (`add`/`update`/`remove`).

## 5.9 Wiring by hand: `AppContainer`

```kotlin
interface PlatformServices {               // implemented by DesktopPlatform (later Android, iOS)
    val backendHost: BackendHost
    val executors: List<TurnExecutor>
    val settings: SettingsStore
    val pendingTurns: PendingTurnStore
    val log: AppLog
    fun httpEngine(): HttpClientEngine
}

class AppContainer(private val platform: PlatformServices) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val navigator = Navigator()
    private var apis: Apis? = null          // rebuilt for each BackendConnection

    fun taskListViewModel() = TaskListViewModel(apis!!.content, navigator)
    fun exerciseViewModel(id: Uuid) = ExerciseViewModel(id, apis!!.attempts, apis!!.codebases, navigator)
    // … one factory function per screen
    suspend fun shutdown() { /* flush, cancel turns, stop the backend (§5.6) */ }
}
```
- **No DI framework:** about ten objects, built in one readable file. A framework would add concepts without saving code (ADR 0014).
- **`main.kt`** builds `DesktopPlatform` and `AppContainer`, starts the backend in `appScope`, and opens the window. Closing the window runs `shutdown()`, then `exitApplication()`.

**Common vs platform code:**

| Common (`commonMain`) | Platform |
|---|---|
| Every screen, ViewModel, `Navigator`, `AppContainer` | Desktop (`desktopApp`): `LocalBackendLauncher`, `ClaudeCodeExecutor`, JSON-file `SettingsStore` and `PendingTurnStore`, log files, Ktor engine, `kotlinx-coroutines-swing` |
| API client, DTOs, `ApiResult` mapping, SSE handling | Android / iOS (later): Ktor engine, `SecretStore`, `RemoteBackendHost` configuration |
| `ReviewSession`, `TreeOps`, code viewer, Markdown, `ApiKeyTurnExecutor` (later) | |

> **Kotlin note, `expect`/`actual`:** common code can declare `expect fun x()` and each platform supplies `actual fun x()`. We use **interfaces passed through constructors instead**, because fakes can then replace them in tests. `expect`/`actual` stays for tiny cases only, if any.

## 5.10 Testing ([ADR 0010](../adr/0010-testing-strategy.md))

| Level | What | Tools |
|---|---|---|
| **ViewModel unit tests** (most tests) | State changes, navigation calls, autosave (debounce, one save at a time, `409` dialog, retry), review turn states | `commonTest`, `kotlinx-coroutines-test` (`runTest`, virtual time with `advanceTimeBy`, `Dispatchers.setMain`), hand-written fake APIs and a fake `TurnExecutor`. No Turbine (ask before adding) |
| **Pure functions** | `TreeOps`, `flatten`, twist diff, `ProblemDetails` → `ApiError` mapping | `commonTest` |
| **API client** | Token header on every request, problem mapping, SSE event parsing | Ktor `MockEngine` |
| **Executor contract** | stream-json parser against a recorded `claude` output | `desktopApp` test, recorded sample file |
| **Launcher** | Handshake, health wait, kill on stop, failure reasons | `desktopApp` test with a tiny fake "backend" process (prints the marker, serves health) |
| **UI tests** (a few) | Task-list filters, decomposition shortcuts, the conflict dialog | Compose UI test on desktop; may need xvfb on Linux CI (**verify**, plan review 1.3) |

All client tests run on `ubuntu-latest` in CI. Real review quality is checked by hand.

## 5.11 Open questions and follow-ups

**Open questions (pending owner decision):**
1. **Client-local state** ([ADR 0019](../adr/0019-client-local-state.md), Proposed): settings and unconfirmed turns as small JSON files, no local database. Recommended.
2. **Desktop Ktor engine:** OkHttp (the same engine as Android, mature streaming) or CIO (pure Kotlin, no extra library). Recommendation: OkHttp, confirmed in spike M2.5.
3. **`409` conflict dialog:** "Reload" only, or also "Copy my unsaved changes" before reloading. Recommendation: Reload only for the MVP (one Mac, so conflicts are rare); revisit in M9 when several devices exist.
4. **Claude Code tools for Type B:** none (`--tools ""`, the bundle carries the relevant files) or read-only `Read`/`Grep`/`Glob` on a copy of the codebase in the temp folder. Recommendation: none for the MVP; depends on the bundle content in M1.3.

**Assumptions about M1.2 / M1.3 for the lead to check:**
- The token header name and scheme (`Authorization: Bearer`); the health endpoint's path and whether it needs the token.
- `version` is sent on autosave and advance (header or body), and every write returns the new `version`.
- Advancing `current_step` and submitting are explicit endpoints, separate from saving `work`.
- `GET attempt` returns `status`, `current_step`, `level`, `task_id`, `work` and `version`; an endpoint lists my attempts at a task.
- Distinct problem `type` URIs for: stale `version`, locked part changed, review transcript moved on; `413` (or a problem) for the 512 KB limit.
- The client picks the path by its executor setting: fetch a bundle (+ `expectedSeq`) and run it locally, or ask the backend to run the turn and stream it. Posting a turn takes the device UUID and `expectedSeq`; a re-post returns the stored message.
- The SSE endpoint is a `POST` (Ktor's `sse { }` with a method and body: **verify** in M2.5); event names come from M1.3.
- A repeated save whose first response was lost gets `409`; the client re-reads and compares (§5.3, autosave step 7).

**Follow-ups:**
- **M1.6:** env variable names for the local backend; log folder and rotation; backend exit on stdin EOF (`local` profile); a startup failure marker for "PostgreSQL unreachable".
- **M2.2 / M2.3:** the port marker line; **verify** that the jlink runtime has `bin/java`, or adjust the jlink options (M2.4).
- **M4.6:** **verify** our own `ViewModelStore` per stack entry with Compose Multiplatform.
- **M7.4:** the `claude` install locations, error detection, keeping user settings and hooks out, recorded samples.
