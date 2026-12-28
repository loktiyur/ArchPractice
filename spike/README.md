# M2 spike (throwaway)

This folder exists only on the `spike/m2` branch, which is **never merged** ([ADR 0022](../docs/adr/0022-spike-build-runtime-rules.md)). It proves the risky parts of the stack (ADR 0002). Code that is worth keeping is copied by hand into the real modules in M3/M4.

- `backend/`: M2.2, the minimal Spring Boot backend.
- `desktop/`: M2.1, the code viewer, then M2.3–M2.5 (launcher, packaging, SSE).

Build with JDK 25 (Temurin) installed:
```
cd spike
./gradlew :backend:bootRun      # M2.2
./gradlew :desktop:run          # M2.1
```
