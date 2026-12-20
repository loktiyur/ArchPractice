# 0003: Backend in Java (Spring Boot) only

- **Status**: Accepted
- **Date**: 2026-12-20

## Context
The template allowed Java, or Java plus Python (for AI and content parts). The owner knows both.

AI calls don't need Python:
- The Claude Code engine starts a local program.
- The Claude API engine can use Anthropic's official Java SDK.

## Options
1. **Java only.** One language, one build and one runtime. Simplest CI and deployment.
2. **Java plus Python.** Python's AI and data tooling, at the cost of two runtimes, two builds, a communication layer between the services, and more CI.

## Decision
Option 1: **Java with Spring Boot** for the backend. Python is not part of the application. It may be used for standalone dev scripts (e.g. content tooling) if it's clearly the better tool, and only after the owner agrees.

## Consequences
- The whole stack runs on the JVM (Java backend, Kotlin client), with one build tool (Gradle).
- Where the backend runs in the first year (hosted or local) is a separate decision.
