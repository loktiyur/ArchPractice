# 0021: AI review flow: turn protocol, prompt bundle, summary scoring, template versions

- **Status**: Proposed (pending owner decision)
- **Date**: 2026-12-27

## Context
[ADR 0001](0001-ai-reviewer-engines.md) decided that the backend owns the review session and that executors run one turn each. This ADR fixes how a session actually runs. The design is in [docs/architecture/03-review-flow.md](../architecture/03-review-flow.md).

The forces:
- Review quality: probing questions before the verdict, fair to alternatives, against overengineering.
- Cost: Claude Code runs on the user's plan, and every turn re-sends the context.
- Comparable reviews, whichever executor runs them.
- A summary that can be trusted to be well-formed.

## Decision (recommended)
1. **Strict turn order,** reviewer first. Turn kinds: `opening`, `follow_up`, `summary`, `summary_repair`. The backend picks the kind from the session state.
2. **The user ends the discussion** with "Get the verdict". After **6** reviewer question turns, the summary comes automatically.
3. **The prompt bundle has three parts:** `system` and `context` (both stable during a session) and `turn` (the transcript plus the instruction), plus `outputSchema` for summary turns. Every executor runs the same bundle.
4. **The summary is JSON.**
   - The reviewer gives an integer **0–4** for each rubric area, plus strengths, weaknesses, study topics and a verdict.
   - **The backend computes the overall score** from the content's weights, and validates everything before storing it.
   - Invalid output gets up to **2 repair turns**; after that, the session is `failed`.
5. **Study links come only from curated content.** The reviewer picks resource IDs and never writes URLs.
6. **Templates** live in `backend/src/main/resources/prompts/review/`:
   - plain `{{placeholder}}` rendering, with no new library;
   - one SemVer version for the whole set, guarded by a hash test;
   - only the current version is shipped, and the version is recorded per message.
7. **Claude Code runs:**
   - question turns: `stream-json` with live text;
   - summary turns: `--output-format json --json-schema`;
   - always no tools, plus `--safe-mode` (verify).

## Options considered
- **The reviewer decides when to end** (a marker in its text): fragile, and it takes control from the user.
- **Pass the history as real chat turns:** the Claude Code CLI documents no way to do this in a stateless run, so the transcript goes inside the prompt.
- **The reviewer writes links:** made-up URLs. **The reviewer computes the overall score:** inconsistent arithmetic, and weights that could be manipulated.
- **Keep every old template version runnable:** safer for long-running sessions, but old templates would have to keep working with new rendering code. Not worth it for one user.
- **Templates with the content** (`content/prompts/`): they change with the code, not with the tasks.

## Consequences
- Small changes in other docs, made in the same PR:
  - the API: turn kinds and `?kind=summary`;
  - the client: the summary flow and the repair limit;
  - the data model: `attempt_summary.verdict`, and `meta.templateVersion` on messages.
- If decision 5 is accepted, the content format gains optional `resources` on rubric areas.
- The user can forge their own score with the Claude Code executor. That is accepted for self-practice.
- Still open from ADR 0001: confirm with Anthropic that an app starting the user's own unmodified `claude` is allowed, before sharing the app beyond the owner.
