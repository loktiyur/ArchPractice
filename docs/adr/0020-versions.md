# 0020: Pinned versions and the version policy

- **Status**: Proposed
- **Date**: 2026-12-26

## Context
The Gradle skeleton (M2) needs exact versions. Versions were checked on 2026-12-26 against official sources (see "Sources"). Spring Boot and Spring Modulith are new major lines for this project's training data, so nothing here comes from memory.

Constraints from earlier ADRs:
- One backend (Java, Spring Boot, [ADR 0003](0003-backend-language.md)) and one client (Kotlin + Compose Multiplatform, [ADR 0002](0002-client-technology.md)).
- The `.dmg` carries the backend boot JAR and a Java runtime ([ADR 0004](0004-backend-runs-locally-first.md)).
- Dependabot, Spotless, Testcontainers, JaCoCo and Kover are already chosen ([ADR 0005](0005-ci-cd-github-actions.md), [0006](0006-testing-commits-versioning.md), [0010](0010-testing-strategy.md)).

## Decision

### 1. Pinned versions
"Verified" means the version number was read from the source on the date shown. "Verify" means a compatibility claim or a number is still open and must be checked in the skeleton PR (M2).

| Component | Version | Source checked (2026-12-26) | Note |
|---|---|---|---|
| JDK (Temurin) | **25 (LTS)**, latest build 25.0.5.1 | endoflife.date (Eclipse Temurin); Adoptium announcement | Next LTS is not out (26, 27 are not LTS). Support to 2033. |
| Spring Boot | **4.2.1** | endoflife.date; docs.spring.io 4.2.0 system requirements | Needs Java 17 to 27. OSS support to 2027-12-31. |
| Spring Modulith | **2.2.0** | GitHub releases | Boot 4.2 compatibility is **verify**: the compatibility appendix has no 4.1 or 4.2 row. Boot's BOM is said to manage Modulith; confirm the managed version. |
| Kotlin | **2.4.20** | Compose Multiplatform 1.13.0 release notes | Client only (the backend is Java). Boot 4.2 manages 2.4.21, which is unused here. 2.4.21 with Compose 1.13.0 is **verify**. |
| Compose Multiplatform | **1.13.0** | GitHub releases (stable, 2026-12-01) | Desktop needs JDK 11+ to run, JDK 17+ to package. |
| Ktor (client) | **3.6.3** | GitHub releases | Required Kotlin version is **verify**. |
| kotlinx.coroutines | **1.11.0** | GitHub releases; Boot 4.2 BOM | 1.12.0 is only an RC. |
| Gradle (wrapper) | **9.9.4** | endoflife.date; docs.gradle.org compatibility page | Runs on JVM 17 to 27. Embeds Kotlin 2.4.21 for build scripts. Boot supports Gradle 8.14+ and 9.x. |
| Flyway | **12.11.0** (Boot-managed) | Boot 4.2.0 dependency versions | Latest upstream is 13.15.0. We follow Boot's BOM (see policy). The separate `flyway-database-postgresql` module is **verify**. |
| PostgreSQL (server image) | **18** (`postgres:18.7-alpine`) | Docker Hub tags; endoflife.date | 19.0 came out 2026-11-16; too new. Support of 18 to 2030-11. |
| PostgreSQL JDBC driver | 42.7.14 (Boot-managed) | Boot 4.2.0 dependency versions | |
| Testcontainers | **2.0.5** (Boot-managed) | GitHub releases; Boot 4.2 BOM | Artifact names changed in 2.x (**verify** in the skeleton). |
| Spotless (Gradle plugin) | **8.12.0** | GitHub releases | |
| ktlint | **2.0.0** | GitHub releases | Latest stable. Spotless 8.12.0 support for ktlint 2.0.0 is **verify**; otherwise use the version Spotless supports. |
| google-java-format | **2.0.0** | GitHub releases; Spotless 8.11.0 changelog | This is Spotless' default. It adds some automatic cleanups (redundant semicolons and the like). |
| JaCoCo | **0.8.16** | GitHub releases | Support for class files of Java 25 is **verify** (expected from 0.8.14 on). |
| Kover | **0.9.11** | GitHub releases | Works with Kotlin 2.4 is **verify**. |

### 2. Compatibility checks
| Pair | Result |
|---|---|
| Spring Boot 4.2 and JDK 25 | Supported (Java 17 to 27). Verified. |
| Gradle 9.9.4 and JDK 25 | Supported (Gradle runs on 17 to 27). Verified. |
| Gradle 9.9.4 and Kotlin 2.4.20 (client build) | Gradle embeds Kotlin 2.4.21 for its scripts; the Kotlin Gradle plugin version must be one that supports Gradle 9.9 (**verify** in the skeleton). |
| Compose Multiplatform 1.13.0 and Kotlin | 1.13.0 is built with Kotlin 2.4.20; minimum is 2.1.0. The Compose compiler plugin must have the **same** version as the Kotlin plugin. Verified. |
| Kotlin 2.4 and JVM target 25 | **Verify** (expected to work). |
| `jpackage` for the `.dmg` | `jpackage` ships with the JDK (not a separate tool), and Compose needs JDK 17+ to package. With JDK 25 it is available. Verified in the docs; the real `.dmg` build is the M2 spike's pass/fail criterion. The installer version must be `X.Y.Z` with MAJOR above 0 ([ADR 0006](0006-testing-commits-versioning.md)). |
| Runtime modules | `jlink` runtime must include the modules Spring needs ([ADR 0004](0004-backend-runs-locally-first.md)). Open item for M2. |

### 3. Policy
- **Version catalog:** every version is declared once, in `gradle/libs.versions.toml`. Build files only refer to the catalog. No version appears in a `build.gradle.kts`.
- **Gradle wrapper:** `gradle/wrapper/gradle-wrapper.properties` pins Gradle, with the distribution checksum. Nobody installs Gradle by hand.
- **One JDK:** a Gradle toolchain (`languageVersion = 25`, vendor Temurin) is used by every module. The backend build, the tests, CI and the Java runtime bundled in the `.dmg` all use the same major version, so what we test is what ships. Only the major version is pinned; patch updates of the JDK come with the runner image or the toolchain download.
- **Spring Boot's BOM leads for the backend:** Flyway, Testcontainers, the PostgreSQL driver, JaCoCo, Kotlin libraries and (if confirmed) Modulith take the version Boot manages, unless there is a stated reason to override. This avoids version clashes inside the backend. Overrides are listed in the catalog with a comment.
- **Client versions** (Kotlin, Compose, Ktor, coroutines) are chosen by Compose's compatibility, not by Boot.
- **Updates:** Dependabot (ADR 0005, 0006) watches Gradle (the catalog and the wrapper), GitHub Actions and Docker. Updates are grouped (Spring, Kotlin/Compose, test tools, plugins). Kotlin and Compose move together in one PR. Every update PR runs the full CI.
- **Cadence:** security fixes at once; minor and patch updates are merged weekly; major versions (Boot, Kotlin, Compose, JDK LTS) get their own issue and a short ADR amendment.
- **Floating tags are not used:** the Docker image is pinned to a full tag (`postgres:18.7-alpine`); Dependabot updates it.

## Options considered
1. **JDK 25 (recommended)** vs JDK 21. Both are supported by everything above. 21 is older with support to 2031; 25 is the current LTS with support to 2033 and a longer life for a project that starts now. Nothing in the stack needs 21.
2. **Spring Boot 4.2.1 (recommended)** vs 4.1.4 or 4.0.11. 4.2 is a month old but already at patch 4.2.1, and has the longest support (to 2027-12). 4.1 would need a major-minor upgrade within a year. 3.5 is out of OSS support and is not considered.
3. **PostgreSQL 18 (recommended)** vs 19. 19.0 is five weeks old; 18 is mature and supported to 2030.
4. **Flyway:** follow Boot's 12.11.0 (recommended) vs override to 13.15.0. An override gains little and risks an untested combination.

## Consequences
- The M2 skeleton starts from these numbers. The "verify" items above are checked in that PR; any change is made in this ADR.
- One JDK, one place for versions, and automated updates keep the upgrade work small.
- Spring Boot 4.x and Testcontainers 2.x are recent, so some blog posts and training data will describe the older APIs. Check the docs (context7) before writing code.
- **Pending owner decision:** the JDK (25), Spring Boot (4.2.1) and PostgreSQL (18) choices above are recommendations. Status changes to Accepted when the owner approves.

## Sources
- endoflife.date API: Spring Boot, Gradle, Kotlin, PostgreSQL, Eclipse Temurin.
- GitHub releases: JetBrains/compose-multiplatform (v1.13.0 notes), spring-projects/spring-modulith, ktorio/ktor, Kotlin/kotlinx.coroutines, flyway/flyway, testcontainers/testcontainers-java, diffplug/spotless, pinterest/ktlint, google/google-java-format, Kotlin/kotlinx-kover, jacoco/jacoco.
- docs.spring.io: Spring Boot 4.2.0 system requirements and dependency versions; logging reference.
- docs.gradle.org: compatibility page (Gradle 9.9.4).
- kotlinlang.org: Compose Multiplatform compatibility and versioning.
- Docker Hub: `postgres` tags.
- Context7 was not used: the answers needed release data, which the official pages above give directly.
