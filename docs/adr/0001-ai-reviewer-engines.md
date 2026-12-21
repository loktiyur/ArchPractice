# 0001: AI reviewer: the backend owns the review session, and pluggable turn executors run each turn

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Context
The AI reviewer must cost as little as possible. The owner has a Claude subscription.

Anthropic's terms ([Claude Code legal and compliance](https://code.claude.com/docs/en/legal-and-compliance)) say:
- A subscription login is meant for ordinary, individual use of Claude Code.
- A developer may not route requests through Free, Pro, Max or Ultra plan credentials on behalf of their users.
- An end user may sign in to the unmodified Claude Code binary with their own Claude subscription.

So the owner's subscription can run the owner's own reviews, but never reviews for other users.

The first design put the Claude Code engine in the client and the API engine in the backend. That would have split one interface across two languages and duplicated the prompt logic. The plan review replaced it with the design below.

## Options
1. **Claude API only.** Every review costs money.
2. **Claude Code only.** No extra cost, but no path for mobile or for users without a Claude plan.
3. **Pluggable engines, each running the whole review itself.** Prompt logic would end up in both the client and the backend.
4. **The backend owns the review session; pluggable "turn executors" run one turn each.**

## Decision
Option 4.

**The backend's `review` module owns the whole session.** It:
- builds each turn from the versioned prompt templates: the task (with its visible constraints), the hidden rubric, reference solutions, relevant codebase files, the user's answers and the conversation so far (a "prompt bundle");
- stores the conversation;
- at the end, asks for a structured summary (JSON with a schema), validates and parses it, and computes the scores per rubric area. Malformed output gets a retry.

**Turn executors answer one turn each.** Every turn carries the full history, so executors are stateless.

| Executor | Runs in | When |
|---|---|---|
| **Claude Code** | desktop client | Default on desktop. No cost beyond the user's own plan. |
| **Claude API** | backend | Later and optional, e.g. for mobile. Choose the model by measuring review quality against cost. |
| **Claude API, user's own key** | mobile client | Optional on mobile. The key stays on the phone ([ADR 0015](0015-ai-reviewer-on-mobile.md)). |
| **Fake** | backend (and a client-side fake for UI tests) | Tests and CI. |

The executor is a user setting.

**The flow with the Claude Code executor:**
1. The client asks the backend for the next turn and receives the prompt bundle.
2. The desktop client runs the user's own local, unmodified `claude`, signed in to the user's own account.
3. It streams the text into the chat as it arrives.
4. It posts the finished turn back to the backend.

The local backend never starts other programs. The flow is the same when the backend is hosted, and the Claude API executor streams to the client over SSE.

## Requirements for the Claude Code executor (desktop client)
- **Finding the binary:** apps started from Finder don't get the shell's PATH. Check the common install locations, and offer a path setting. Check the version and the login, and give separate messages for "not installed", "not logged in" and "plan limit reached".
- **Input:** the prompt goes in on stdin, never as command-line arguments (length limits, and arguments are visible in `ps`). Don't use `--resume`: each bundle is complete.
- **Isolation:** run it in an empty temporary folder with tools restricted (read-only access to the Type B codebase at most). Delete the folder after each turn.
- **Cancel and quit:** kill the whole process tree (`claude` starts child processes) on cancel and when the app quits. Allow one running turn per session.
- **Timeouts:** one for the first output and one for the whole turn, both configurable. Show a "timed out" state with a retry button.
- **Output:** read the stream-json output line by line, tolerating partial lines. Write stderr to the log. Keep a contract test against a recorded sample output, because the CLI format may change. The exact CLI flags must be verified.
- **Posting the turn:** must be safe to resend. Use a turn UUID generated on the device, and keep the transcript locally until the backend confirms it.
- **Windows (later):** the CLI may be installed as `claude.cmd` (verify).

## Consequences
- **Logins:** a user must never run reviews on another person's Claude login. The Claude Code executor only uses the login of the person at the machine. **Verify** that a desktop app starting the user's unmodified `claude` binary counts as permitted use under the terms above.
- **Plan limits:** reviews through Claude Code use up that user's plan limits.
- **"Hidden" inputs pass through the client** on their way to `claude`, and the repository is public anyway. So "hidden" means hidden in the UI only, not secret.
- **Mobile** has no Claude Code. By default the review continues on desktop; optionally the user's own API key is used on the phone ([ADR 0015](0015-ai-reviewer-on-mobile.md)).
- **Level 1** exercises are graded without AI and need no executor.
