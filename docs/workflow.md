# Workflow: how work is planned, done, reviewed and reported

## Roles
- **Owner:** approves plans and decisions, merges every PR, tests the app on the Mac.
- **Lead** (the main Claude Code session):
  - keeps the context and the roadmap;
  - breaks milestones into issues;
  - implements, or delegates to a specialist agent;
  - integrates the work, opens PRs, and explains the design and Kotlin idioms in each PR.
- **Specialist agents:** called by the lead only when they add value: reviews, or independent parallel parts. Which specialist fits each area is listed in [roadmap.md](roadmap.md#areas-and-specialists).

## Where the work is tracked
- **[docs/roadmap.md](roadmap.md):** milestones, parts, areas, dependencies, status. Every agent reads it first.
- **GitHub Milestones** (M1, M2, …): group the issues of one roadmap milestone.
- **GitHub Issues:** one per roadmap part, written with the "Task" issue template.
- **[Project board "ArchPractice roadmap"](https://github.com/users/loktiyur/projects/2)** on GitHub: columns **To do → In progress → Review → Done**.
  - Issue opened: **To do**.
  - Branch started: **In progress**.
  - PR opened: **Review**.
  - PR merged: **Done**.
  - Blocked items get the `blocked` label.

## Labels
- **Area:** `area:backend`, `area:client`, `area:ui`, `area:tests`, `area:security`, `area:ci`, `area:infra`, `area:content`, `area:docs`.
- **Review depth:** `review:light`, `review:full`.
- **Other:** `parallel-ok`, `blocked`.

## Life of a task
1. **Issue:** the lead opens the issue from the roadmap part, with goal, acceptance criteria, area, review depth and dependencies, and puts it on the board.
2. **Branch:** `<type>/<issue>-<short-name>`, e.g. `feat/42-task-list`.
   - Work happens in this folder.
   - **Git worktrees are used only for parallel work:** each parallel agent gets its own worktree and branch, removed after the merge.
3. **Implementation:** tests first, then code (TDD). Conventional Commits.
4. **Checks:** the hooks and the relevant checks pass locally ([ADR 0006](adr/0006-testing-commits-versioning.md)).
5. **Review:**
   - **Light (every PR):** the lead reviews its own diff and runs an automated review of the diff.
   - **Full (`review:full`):** the specialist for the area also reviews the diff, and its findings are fixed or answered before the PR is opened.
6. **PR:** written with the PR template. Body contains `Closes #N`. CI must pass.
7. **Merge:** the owner reviews and merges (squash, PR title as the commit message).
8. **Roadmap:** the PR updates the part's status in `roadmap.md`.

## When to use the full review
Use `review:full` when a PR does any of these:
- adds a new module;
- changes the API or the data model;
- touches security (the local API token, the Claude Code executor, secrets, auth);
- changes CI or release workflows;
- is larger than about 400 changed lines.

## Briefing an agent
Every agent brief starts with:

> Read `CLAUDE.md`, `docs/roadmap.md` and issue #N. Work only on that issue. Don't change files outside its scope. Stop and report if anything is unclear or needs a decision; never decide on behalf of the owner.

A parallel agent also gets the path of its worktree and its branch name.

## Agent report (required at the end of every task)
The lead posts this report as a comment on the issue:

```
### Agent report: <agent / specialist>, issue #N
**Done:** <what was done>
**Files changed:** <list>
**Tests:** <what ran, results>
**Review findings:** <for reviews: findings with severity; fixed / answered>
**Open questions / decisions needed:** <none, or the list>
**Risks / follow-ups:** <none, or the list>
```

## End of a milestone
- **GitHub Milestone:** GitHub milestones can't take comments, so a summary (what was built, what changed in the plan, the next milestone) goes into the milestone's description. The milestone is then closed.
- **Docs:** the roadmap, `CLAUDE.md` and the ADRs are updated.
- **Owner sign-off** before the next milestone starts.
