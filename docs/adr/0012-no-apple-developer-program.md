# 0012: No Apple Developer Program; Apple builds for the owner's own devices

- **Status**: Accepted
- **Date**: 2026-12-20

## Context
- Without Apple Developer ID signing and notarization, macOS blocks apps that were downloaded. The Apple Developer Program costs about US$99/year (verify).
- The owner won't buy it. The macOS version is for the owner's own Mac.
- Platform order stays: macOS → Android → iOS → Windows ([ADR 0011](0011-platform-order.md)). Buying the program may be reconsidered after Windows, with no commitment.

## Decision
- **macOS builds are unsigned** and meant for the owner's own Mac only.
- **No signing or notarization** steps in CI for now. The pipeline must leave a place where they can be added later.

## Consequences
- **macOS:**
  - An app built locally (`./gradlew` packaging task) opens normally on the owner's Mac.
  - A `.dmg` downloaded from a GitHub release is quarantined by macOS. Open it once via right-click → Open, or System Settings → Privacy & Security, or remove the quarantine attribute (verify the current macOS behaviour).
  - Staging and production releases on GitHub are effectively for the owner.
- **iOS:** without the program, the app can still go on the owner's own iPhone from Xcode with a free Apple ID. It can't be shared with others, and installs made with a free Apple ID expire after a few days (about 7; verify) and must be reinstalled.
- **Android and Windows are not affected.** Android APKs can be installed directly (Google Play is optional). Windows installers can be shared, though Windows SmartScreen may warn about unsigned installers (verify).
- **Sharing with the small group:** on macOS and iOS, not possible without the program. Use the Android and Windows versions, and later the hosted backend.
