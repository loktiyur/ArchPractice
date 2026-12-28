# M2.2 findings: minimal backend (issue #22)

Measured on 2026-12-28: Apple M1, 16 GB RAM, macOS 26.5.1 (25F80), Temurin 25.0.5.1+2 (arm64), Gradle 9.9.4.
Resolved stack: Spring Boot 4.2.1, Spring Framework 7.1.1, Tomcat 11.0.30, Jackson 3.1.9 (`tools.jackson`, annotations still `com.fasterxml` 2.21), Micrometer 1.18.1, Logback 1.6.8.

## Result: every criterion passes

| Criterion | Result |
|---|---|
| Virtual threads | `spring.threads.virtual.enabled=true`. Log: `request on VirtualThread[#68,tomcat-handler-19] (virtual=true)`, `producer on VirtualThread[#69,task-1] (virtual=true)`. Both Tomcat's handler and Boot's `applicationTaskExecutor` are virtual |
| 127.0.0.1, random port, atomic handshake | `server.address=127.0.0.1`, `server.port=0`. On `ApplicationReadyEvent` the port goes to a temp file in the same folder, then `Files.move(ATOMIC_MOVE)`. **The format is ASCII digits only, with no newline** |
| Filter | A plain `OncePerRequestFilter` bean at `HIGHEST_PRECEDENCE`. 401 `application/problem+json` (`urn:archpractice:problem:unauthorized`) for: no token, wrong token, any `Origin`, a wrong `Host`, a wrong port in `Host`, and an unknown path without a token. `localhost:<port>` is accepted. The token is compared with `MessageDigest.isEqual`, whose time depends only on the expected token's length. Startup fails if the token is missing or under 32 bytes. The token never shows up in the log (checked by hand and in a test) |
| `GET /actuator/health` | 200 `{"groups":["liveness","readiness"],"status":"UP"}` with the token. Only `health` is exposed |
| SSE | `POST /spike/stream` sends 50 `delta` events and then `done`. A `:ping` comment every 15 s. A 5 min emitter timeout (`timeoutSeconds` overrides it). A 60 s gap ran fine: 4 pings, then events 26–50, 65.1 s in total |
| Disconnect | Logged as `client disconnect detected on write … Broken pipe`. **It is the second write after the client closes, not the first** (see below) |
| Parent watch | Exit times after `kill -9` of the parent: **0.28–0.54 s** (5 runs, idle or with a stream open); **1.2 s** if the parent dies during startup. SIGTERM with a stream open: 0.06 s |

Tests: `./gradlew :backend:test` gives **9 tests, 0 failures**: the filter (4), launch properties (2), the handshake (1), and `@SpringBootTest` (2: health with and without the token, a stream on a virtual thread, the token absent from the log).

## Numbers
| | Default JVM | `-Xmx256m -XX:+UseSerialGC` |
|---|---|---|
| Boot JAR | 22.5 MB (21 MB of it is 41 library JARs) | same |
| Start to handshake, full JDK (warm median of 3; first run in brackets) | **1.63 s** (1.67) | **1.72 s** (1.56) |
| Same, jlink runtime without CDS | 1.70 s | – |
| Same, jlink runtime with `--generate-cds-archive` | 1.51 s | 1.54 s |
| RSS 1 s after the handshake | 200–207 MB | 240–246 MB |
| RSS after 2 min idle (`ps -o rss`) | 37–39 MB (misleading, see below) | 39–41 MB |
| `footprint` after the handshake, then after 2 min idle | 174 MB, then **140 MB** | 219 MB, then **173 MB** |

- **The idle RSS is not trustworthy on this Mac.** It had 9.3 GB of 10 GB swap in use (another agent was building in parallel), and macOS compresses or swaps out an idle process. `ps -o rss` doesn't count compressed pages. macOS's `footprint` does, so for the D2 red line (1 GB, app + backend) use `footprint` or measure on a quiet machine. Both are far below the line either way.
- `-Xmx256m -XX:+UseSerialGC` uses *more* memory here: without `-Xms`, the initial heap is 1/64 of RAM (256 MB), which here equals the max, and the young generation fills up before the first GC. G1 with its defaults is leaner at this size. An `-Xms` value was not tried.
- With 3 JVMs started in parallel, the handshake took 3.1–3.7 s (CPU contention); the times in the table were measured one at a time.

## JDK modules
`jdeps --print-module-deps --ignore-missing-deps --multi-release 25 --class-path 'lib/*' backend.jar` on the extracted JAR (`java -Djarmode=tools -jar backend.jar extract`):
```
java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.net.http,
java.prefs,java.scripting,java.security.jgss,java.sql,jdk.jfr,jdk.unsupported
```
**Missing from that list: `jdk.management`.** On a jlink runtime with exactly that list, the app works (health, 401, a 50-event stream, the parent exit), but Micrometer warns `GC notifications will not be available because com.sun.management.GarbageCollectionNotificationInfo is not present`. A recursive run with the library JARs as targets (`… backend.jar lib/*.jar`) finds `jdk.management`. With it, there are no warnings. **The list to use is the 13 modules above + `jdk.management`.**
- `jdk.crypto.ec` is not needed: no TLS locally. `jdk.charsets`, `jdk.localedata` and `jdk.zipfs` are not needed either.
- `java.desktop` comes in through `java.beans`, which Spring and Tomcat use. It is the biggest module, but it can't be dropped.
- Runtime size (`--strip-debug --no-man-pages --no-header-files --compress=zip-6`): **54 MB**, or 82 MB with `--generate-cds-archive` (−0.2 s startup). The full JDK is 294 MB.
- **Temurin 25 has no `jmods/` folder.** jlink links from the run-time image (JEP 493, "Linking from run-time image enabled"). It works for the host platform. For M2.4's x64 `.dmg`, this most likely means jlink has to run on an x64 JDK, because cross-linking needs `jmods` (**verify** in M2.4).

## Problems found and fixed
1. **`ProcessHandle.onExit()` is too slow for the 5 s rule.** For a process that is not our child, the JDK polls with a growing sleep (300 ms + 30 ms per round, capped at 5 s). The first run noticed the death after about 1.7 s, at 2.5 min of uptime. After about 8 min, the noticing alone can take 5 s. **Fix:** our own poll every 500 ms of `ProcessHandle.of(pid).isAlive()`, plus a `startInstant` comparison, so that a reused PID counts as gone.
2. **An open stream made the exit take 5.7 s.** Boot's graceful shutdown (on by default) waited for the open SSE request (`timeout-per-shutdown-phase`, set to 2 s here). After that, Tomcat's `StandardContext.stopInternal` slept for its `unloadDelay` (2 s) because the request was still active, which a thread dump showed. **Fix:** a `ContextClosedEvent` listener sends a final `event:error` `{"reason":"shutdown"}` and completes every open emitter. Exit then takes 0.3 s. A `Runtime.halt` after 3 s is a safety net.
3. **A disconnect is noticed on the second write after the close.** The first write after the client's FIN goes into the kernel buffer and succeeds; the peer's RST then makes the next write fail with `AsyncRequestNotUsableException … Broken pipe`. With events every 200 ms, the disconnect was noticed 260 ms after the close. During an idle gap, it took two pings, **about 30 s** (close at 15:51:26, the ping at :36 succeeded, the ping at :51 failed). `onError` and `onCompletion` both fire on the container thread.

## Boot 4 surprises
- **Starter names:** `spring-boot-starter-webmvc`. `spring-boot-starter-web` still exists but is deprecated. Each technology has its own `-test` starter (`spring-boot-starter-webmvc-test`); plain `spring-boot-starter-test` was enough here. Tests ran on Gradle 9.9.4 without declaring `junit-platform-launcher`.
- **The BOM:** `implementation(platform(libs.spring.boot.dependencies))`, with Gradle's native platform support and no `io.spring.dependency-management` plugin. That means one plugin fewer and faster builds, as Boot's docs say. Versions are recommendations (`platform`, not `enforcedPlatform`), and the starters in the catalog have no version. The cost: no property-based overrides (`ext["…version"]`). An override would be an explicit catalog version, which ADR 0020 asks for anyway.
- **Moved packages** (Boot is split into modules): `org.springframework.boot.web.server.context.WebServerInitializedEvent` / `WebServerApplicationContext`, `org.springframework.boot.tomcat.TomcatWebServer`, `org.springframework.boot.test.web.server.LocalServerPort`.
- **Jackson 3:** the record `@RequestBody` bound with no setup. The databind group is `tools.jackson`; the annotations stay `com.fasterxml.jackson.annotation` (2.21).
- **The SSE wire format** is `id:1`, `event:delta`, then `data: …` with a space, and comments come out as **`:ping`** with no space, which the docs write as `: ping` (the two are the same to any SSE parser). `Content-Type: text/event-stream`, with no charset.
- **Timeouts:** an explicit `new SseEmitter(ms)` wins over the container default (Tomcat's async default is 30 s, per the docs; that default was not tested). On timeout, `onTimeout` fires on the container thread up to about 0.7 s late, because Tomcat checks once a second. The client sees a clean end of stream with no reason, so real code should send an error event in `onTimeout`.
- **Two writers on one emitter** (the producer and the pinger, both virtual threads) is safe: `ResponseBodyEmitter.send` holds an internal write lock.
- **Malformed JSON** gets Boot's default error JSON, not problem JSON. That is M4.3's RFC 9457 work (`spring.mvc.problemdetails` or our own handler).

## Doc changes to make later (not done here)
- **§5.6 / §6.3, parent watch:** "polls every 500 ms with a start-time check; not `onExit()`", and why.
- **§5.6 step 1:** replace "`java.sql`, `java.naming`, `java.management`, `jdk.unsupported`, …" with the list above + `jdk.management`. Note that `jdeps` alone misses `jdk.management`, that Temurin 25 has no `jmods`, and the CDS option (+28 MB, −0.2 s).
- **§5.6 step 4, handshake format:** ASCII digits, no newline, atomic rename; the launcher should trim anyway.
- **§6.2:** a short `spring.lifecycle.timeout-per-shutdown-phase`, plus ending open SSE streams on `ContextClosedEvent`, so the launcher's SIGTERM and the parent exit stay fast.
- **03 review flow / §5.4 cancel:** a client disconnect can take up to 2 ping intervals (about 30 s) to notice while the executor is silent. If a running turn must stop promptly on Cancel, that needs a decision (see the report).
- **§2.2 vs M4.3:** §2.2 says `Host` must be `127.0.0.1:<port>`; the M4.3 plan also allows `localhost:<port>`. The spike accepts both. One of the two docs needs fixing.
- **§6.5 / D2:** the macOS memory measurement should use `footprint` (or note the swap state), not only `ps -o rss`.
- **ADR 0020:** Boot 4.2.1 on JDK 25 confirmed; managed versions observed: Framework 7.1.1, Tomcat 11.0.30, Jackson 3.1.9.

## Spike shortcuts (not for M4)
- One `application.yml` with no profiles. The base package `archpractice.spike` is not a decision.
- The producer keeps sleeping (on a virtual thread) after the pinger finds the disconnect; real turns must be cancelled.
- The 401 body has no `instance` or `traceId`; there are no request ids.

## Try it
```
cd spike/backend && ./run-local.sh            # or: ./run-local.sh -Xmx256m -XX:+UseSerialGC
```
It builds the JAR, starts it with a new token, a temp handshake file and the shell's PID as the parent, and prints the `export TOKEN=… PORT=…` line. In another terminal:
```
H="Authorization: Bearer $TOKEN"; U=http://127.0.0.1:$PORT
curl -i -H "$H" $U/actuator/health                                   # 200 UP
curl -i $U/actuator/health                                           # 401 problem+json
curl -i -H "$H" -H "Origin: http://x" $U/actuator/health             # 401
curl -i -H "$H" -H "Host: 127.0.0.1:1" $U/actuator/health            # 401 (wrong port)
curl -N -H "$H" -H 'Content-Type: application/json' \
  -d '{"count":50,"delayMs":100,"idleGapSeconds":0}' $U/spike/stream  # 50 deltas + done
curl -N -H "$H" -H 'Content-Type: application/json' \
  -d '{"count":50,"delayMs":100,"idleGapSeconds":60}' $U/spike/stream # :ping every 15 s in the gap
curl -N -m 3 -H "$H" -H 'Content-Type: application/json' \
  -d '{"count":200,"delayMs":200}' $U/spike/stream                    # disconnect after 3 s; see the backend log
curl -N -H "$H" -H 'Content-Type: application/json' \
  -d '{"count":10,"idleGapSeconds":30,"timeoutSeconds":3}' $U/spike/stream  # emitter timeout
```
Ctrl-C in the first terminal ends the shell; the backend exits by itself within about 1 s.
