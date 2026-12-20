# 0015: AI reviewer on mobile: review on desktop by default, own API key optional

- **Status**: Accepted
- **Date**: 2026-12-20

## Context
- Claude Code doesn't run on phones, so the free Claude Code turn executor ([ADR 0001](0001-ai-reviewer-engines.md)) isn't available on mobile.
- Once the backend is hosted, every client is a thin client of it, so an attempt started on the phone is visible on the desktop ([ADR 0004](0004-backend-runs-locally-first.md)).
- The server never uses anyone's Claude login.

## Options
- **A. Review on desktop:** the phone covers everything up to the review; the review runs later in the desktop app with Claude Code. No extra cost.
- **B. Owner's API key on the server:** the backend calls the Claude API for mobile reviews, with a daily limit per user. Anthropic's terms allow this when usage is billed to the key owner and not resold. Cost for the owner: about $0.03 per review on Haiku 5.5 (estimate; quality to be tested).
- **C. The user's own API key on the phone:** the key stays in the phone's secure storage and never reaches our server. The phone runs the turn against the Claude API itself.
- **D. Level 1 only on mobile.**

## Decision
**A as the default, with C as an option.**
- **A:** on mobile, an attempt can be completed up to the solution and then marked **"review pending"**. The review runs when the user opens the desktop app, which uses Claude Code ([ADR 0001](0001-ai-reviewer-engines.md)).
- **C:** a user can enter their own Claude API key on the phone.
  - The key is stored only in the platform's secure storage (Android Keystore, iOS Keychain). It is never sent to the backend and never logged.
  - A client-side **API turn executor** gets the prepared turn from the backend, calls the Claude API directly, streams the answer to the chat, and posts the finished turn back. This is the same flow as the desktop's Claude Code executor.
- Level 1 exercises need no AI and work fully on mobile.

B stays a possible later upgrade (the backend-side API executor in ADR 0001), for example to give the whole group reviews on the phone for a few dollars a month.

## Consequences
- **The desktop app is needed only to run a pending review** with Claude Code. Everything else works with the desktop off, once the backend is hosted.
- **Mobile UI** needs a "review pending, continue on desktop" state, and a settings screen to add or remove the API key.
- **The review API** must let a session be started on one device and continued on another (turns are stateless; [ADR 0001](0001-ai-reviewer-engines.md)).
- **Users of option C** pay for their own usage under their own agreement with Anthropic.
- **Before implementation:** check the current Claude API SDK or HTTP usage for Kotlin Multiplatform. There may be no official Kotlin SDK, in which case we call the HTTP API through Ktor.
