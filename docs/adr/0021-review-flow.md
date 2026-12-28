# 0021: AI review flow: turn protocol, prompt bundle, summary scoring, template versions

- **Status**: Proposed. The owner decided most points on 2026-12-28; decisions 2, 13, 16 and 17 are still open
- **Date**: 2026-12-27

## Context
[ADR 0001](0001-ai-reviewer-engines.md) decided that the backend owns the review session and that executors run one turn each. This ADR fixes how a session actually runs. The design is in [docs/architecture/03-review-flow.md](../architecture/03-review-flow.md). Four specialists reviewed it: backend, security, LLM and prompt design, and client.

The forces:
- **Review quality:** probing questions before the verdict, without hinting at the answer; fair to alternatives; against overengineering; consistent scores between runs.
- **Learning:** the user must see exactly what was missing.
- **Cost:** Claude Code runs on the user's plan, and every turn re-sends the context.
- **Comparable reviews,** whichever executor runs them.
- **A summary that can be trusted to be well-formed,** even when the candidate tries to inject instructions.

## Decision (recommended)
The numbers refer to the decisions in [§3.13](../architecture/03-review-flow.md#313-decisions).
1. **The turn order:**
   - Question turns alternate strictly, reviewer first, with the kinds `opening`, `follow_up` and `summary`.
   - The backend picks the kind and counts the turns.
   - The user ends the discussion with "Get the verdict". The limit is 6 reviewer turns at Level 3 and 3 at Level 2; user messages are at most 2,000 characters (1, 8).
   - **English only** in the first versions: non-English input gets a notice and isn't sent; the client and the backend both check (9, 17).
2. **The prompt bundle has three parts:**
   - `system` and `context`, both stable during a session;
   - `turn`: the transcript in role tags, then the instruction with the turn budget;
   - plus `outputSchema` for the summary.
   - Every executor runs the same bundle. Candidate text is fenced, and tag-like text in it is escaped.
3. **The reviewer's rules:**
   - ask about risks, not solutions, and never name techniques from the reference solutions;
   - accept alternatives only on arguments that address the risk;
   - answer task questions only from the task text;
   - the scores judge the written solution, and the discussion never lowers them (2);
   - a "Perfectly made" badge for a solution that was correct without help, derived from the stored scores (16);
   - the scale is absolute (3).
4. **The summary is JSON, evidence first:**
   - Level 3: the criteria met and missed, the evidence, a comment, then an integer score of 0–4 per area (4).
   - Level 2: a 0–2 justification score per question, combined 50/50 with the automatic option grading (5).
   - The schema enforces one entry per area or question and the allowed values.
   - **The backend computes every total.**
   - A failed summary run is run again, up to 2 times; after that, the session is `failed`.
5. **Study links come only from curated content:** briefing links and `resources` in the rubric catalog, enforced by the schema (6).
6. **Server-run turns** finish and are stored even if the client disconnects (7).
7. **Templates live in `backend/src/main/resources/prompts/review/`** (10, 11, 12):
   - a one-pass `{{placeholder}}` renderer, with no new library;
   - **the version is a hash** of the templates and the committed golden renderings;
   - only the current version is shipped, and it is recorded per message.
8. **How Claude Code runs** (14, 15):
   - question turns use `stream-json`;
   - summary turns use `--output-format json --json-schema`;
   - always `--safe-mode`, no tools, `--max-turns 1`, with `ANTHROPIC_*` variables removed;
   - the user's default model, recorded per message;
   - the isolation is proved by a pass/fail test in M7.4 before shipping.
9. **Score forging is accepted for the MVP** (13). In M9, the server sets `executor`, and only backend-run reviews may count for anything shared.

## Options considered
- **The reviewer decides when to end** (a marker in its text): fragile, and it takes control from the user.
- **Pass the history as real chat turns:** the Claude Code CLI documents no way to do this in a stateless run, so the transcript goes inside the prompt.
- **Separate "repair" turns that show the model its invalid output:** the backend would have to store rejected output, and Claude Code already retries against the schema inside a run. A plain re-run is simpler.
- **A score without evidence fields:** scores drift between runs.
- **Only the reviewer's area scores at Level 2:** they ignore the automatic grading that Level 2 already has.
- **The reviewer writes links:** made-up URLs. **The reviewer computes the overall score:** inconsistent arithmetic, and weights that could be manipulated.
- **SemVer with a manual bump:** easy to forget, and it misses changes in the Java rendering code. **Keeping old template versions runnable:** not worth it for one user.
- **Templates with the content** (`content/prompts/`): they change with the code, not with the tasks.
- **Summary signing, or a prompt-injection classifier:** too much for this threat model.

## Consequences
Small changes in other docs, made in the same PR:
- **API:** the turn kinds and `?kind=summary`; re-runs with a new `turnId`; `executor` set by the server; the SSE resend rule.
- **Client:** two command modes; the button rules; pending-turn fields; the temp-folder handling; a 10-minute summary timeout.
- **Data model:** `attempt_summary.verdict`; `criteriaMet` and `criteriaMissed` in `scores`; `justificationScore` in `question_results`; `meta.templateVersion`.
- **Content:** optional `resources` on rubric areas; a 60 KB limit on `expectedImpact` files.

**To check in M7.4:**
- `--safe-mode` coverage;
- integer enums in the schema;
- whether generation follows the property order;
- `CLAUDE_CODE_MAX_OUTPUT_TOKENS`;
- the JSON-mode error signals.

**Still open from ADR 0001:** confirm with Anthropic that an app starting the user's own unmodified `claude` is allowed. That gate comes before sharing the app beyond the owner.
