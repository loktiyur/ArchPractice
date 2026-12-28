# 6. Versions, configuration and logging

Part of the [architecture](../architecture.md), roadmap part M1.6 ([#9](https://github.com/loktiyur/ArchPractice/issues/9)). Status: agreed. Versions and the policy are in [ADR 0020](../adr/0020-versions.md).

## 6.1 Where versions live
| What | Where |
|---|---|
| Libraries, plugins | `gradle/libs.versions.toml` (one place) |
| Gradle | `gradle/wrapper/gradle-wrapper.properties` |
| JDK | Gradle toolchain in the shared build logic (`build-logic/`): Temurin 25 |
| PostgreSQL image | `compose.yaml` (full tag) and the Testcontainers image constant in the test fixtures (the same tag) |
| GitHub Actions | pinned in `.github/workflows/*.yml`, updated by Dependabot |
| Product version | release-please (ADR 0006), not in the catalog |

## 6.2 Backend profiles
Spring profiles, one active at a time. Everything not listed is the same in all three.

| | `local` | `test` | `hosted` (M9) |
|---|---|---|---|
| Used by | the desktop app's child process; also `./gradlew bootRun` | integration tests | Docker on Hetzner |
| Bind address | `127.0.0.1` only | random port, test client | `0.0.0.0` behind the reverse proxy (TLS there) |
| Port | random (`server.port=0`), announced to the launcher | random | fixed, from env |
| Auth | per-launch token + `Host`/`Origin` check; one default dev user | the same checks, with a fixed test token, so the security filter is tested too; test user | real authentication (M9); dev user **must not exist** |
| Database | Docker Compose PostgreSQL | Testcontainers PostgreSQL | hosted PostgreSQL |
| Executors | Fake and Claude API (if a key is set); Claude Code runs in the client | Fake only | Claude API (optional) |
| Logging | plain text, console + file | plain text, console | JSON to console |
| Actuator | `health` only | `health` | `health` only, not public |
| Prompt/answer logging | off | off | off |

Rules:
- `hosted` refuses to start until real authentication exists (M9.4), whatever else is set; after that, it fails at startup if the dev user or the launch-token mode is enabled. A missing or unknown profile also refuses to start. A wrong profile must not give anonymous access ([ADR 0022](../adr/0022-spike-build-runtime-rules.md)).
- The profile is set by `SPRING_PROFILES_ACTIVE`. The launcher sets `local`; tests set `test`; the container sets `hosted`.
- Defaults live in `application.yml`; each profile has a small `application-<profile>.yml`. No secrets in any of them.

## 6.3 Environment variables
Our own variables are mapped in `application.yml` (`${ARCHPRACTICE_...}`), so the names stay stable if the framework changes. Secrets are only passed by environment, never as command-line arguments (those show up in `ps`).

| Variable | Purpose | Used in |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | profile | all |
| `ARCHPRACTICE_DB_URL`, `ARCHPRACTICE_DB_USER`, `ARCHPRACTICE_DB_PASSWORD` | PostgreSQL connection | `local`, `hosted` |
| `ARCHPRACTICE_TOKEN` | per-launch token, set by the launcher | `local` |
| `ARCHPRACTICE_HANDSHAKE_FILE` | file where the backend writes its port when ready | `local` |
| `ARCHPRACTICE_PARENT_PID` | the backend exits when this process is gone | `local` |
| `ARCHPRACTICE_LOG_DIR` | directory for log files | `local` |
| `ARCHPRACTICE_DB_PORT` | host port of the local PostgreSQL container (default 5432) | `compose.yaml` |
| `ARCHPRACTICE_PORT` | fixed port | `hosted` |
| `ARCHPRACTICE_ALLOWED_ORIGINS` | allowed `Origin` values | `hosted` |
| `ARCHPRACTICE_CLAUDE_API_KEY` | optional Claude API executor key | `hosted`, optional `local` |

Notes:
- **Handshake through a file** (owner decision): the backend writes its port to `ARCHPRACTICE_HANDSHAKE_FILE` when ready. Not stdout, because stdout can be mixed with log lines.
- `.env.example` (committed) lists the names with fake values; `.env` is git-ignored. CI secrets live in the GitHub secret store (ADR 0005).

## 6.4 Client configuration
- **Backend URL and token:** not in a file. The launcher starts the backend, reads the port, and passes `baseUrl` and the token to the app code in memory. After M9, the hosted URL is a build-time default plus a settings value.
- **Executor setting** (Claude Code on/off, path to the `claude` command): stored on the client, in the app's settings file under `~/Library/Application Support/ArchPractice/settings.json`. It is per device, because it describes this machine's login. It is not stored in the backend.
- **Anthropic API key (mobile, ADR 0015):** kept on the phone only; not part of this milestone.

## 6.5 Logging
### Backend
- **SLF4J + Logback**, the Spring Boot default. Application code uses SLF4J only.
- **Local and tests:** plain text.
- **Hosted:** JSON. Spring Boot has structured logging built in (`logging.structured.format.console=ecs` or `logstash`); it is documented for Boot 4.2 and needs no extra library according to the docs. **Verify** the exact format name and that no extra dependency is needed, in the skeleton.
- **Files (local only):** `logging.file.path=${ARCHPRACTICE_LOG_DIR}`, rotated at 10 MB, 7 files kept (Boot defaults).
- **Never logged at INFO or above:** the launch token, any `Authorization` header, answers, justifications, prompts, review messages and Claude output. Log ids and sizes only. Prompt and answer text may be logged at TRACE for local debugging, and TRACE is never enabled in `hosted`. A test checks that the token never appears in the log output.
- **Request logging:** method, path template, status, duration and a request id. No bodies.

### Client
- **Desktop log:** `~/Library/Logs/ArchPractice/client.log`, the macOS place for app logs (visible in Console.app). Plain text, rotated by size.
- **Backend child process:** its stdout and stderr are captured by the launcher. The backend writes its own file, `~/Library/Logs/ArchPractice/backend.log`; the launcher keeps only the last lines of its console output in memory, to show in the "backend failed to start" screen.
- **Claude Code executor:** logs the command, exit code and duration, not the prompt or the response text.
- **Library:** client code logs through a small `AppLog` interface in `shared` ([§5](05-client.md)). On desktop it writes through SLF4J with the `slf4j-simple` or Logback binding (decided in the spike; **verify** the smaller option). Other platforms get their own implementation later, since SLF4J doesn't exist on iOS.
- A "Show logs" menu item opens the folder. Logs stay on the device; nothing is uploaded.

## 6.6 Local PostgreSQL (Docker Compose)
`compose.yaml` at the repository root:
- **Image:** `postgres:18.7-alpine` (ADR 0020). Alpine is smaller; no feature we need depends on Debian.
- **Port:** `127.0.0.1:5432:5432` (bound to localhost only). If 5432 is busy, set `ARCHPRACTICE_DB_PORT` (default 5432).
- **Volume:** a named volume `archpractice-pgdata`, so data survives `docker compose down` and is removed only by `down -v`.
- **Credentials:** local development values from `.env`/defaults (`archpractice` / `archpractice`); they are valid only on the owner's loopback interface and are not secrets.
- **Health check:** `pg_isready`, so the app and scripts can wait for it.
- Tests do **not** use this container; they start their own through Testcontainers (ADR 0008), with the same image tag.
