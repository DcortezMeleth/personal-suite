# 0002 — Agents take work from GitHub issues and hand it back as pull requests

**Status:** Accepted (2026-12-30).

## Context

From 2026-11-21 to 2026-12-29 the owner wrote 67 prompts across three long
sessions. About a third were routine — "push", "deploy to homelab",
"continue", "what's next on the list?", "4 and 5 please" — and about a
quarter were answers to batches of numbered questions. The agent stopped at
the end of every task and waited, so the owner could step away for about
half an hour at a time. The threads ran for weeks and were compacted seven
times, losing detail each time.

The roadmaps (`services/*/docs/ROADMAP.md`, `OPEN_ITEMS.md`) are written for
people: prose, with no "done when" and no record of the choices already
made, so an agent cannot pick an item up and finish it alone. The one
attempt at a second, parallel thread (an Orca worktree for UI changes) ran
into port clashes and lost track of what had been merged.

The repository, `personal-suite`, is **public**. Its issues and pull
requests are public too, and anyone can open an issue.

## Decision

**Work is queued as GitHub issues. A worker agent takes ready issues one at
a time, in its own checkout, and hands each one back as a pull request whose
description says what was done, what was decided and what was not done. The
owner merges; `/ship` pushes and deploys.**

```mermaid
flowchart LR
  O([owner]) -- talks to --> P[planner<br/>/queue]
  P -- "issue, agent:ready" --> Q[(GitHub issues)]
  Q -- next ready issue --> W[worker<br/>tools/agent/worker.sh]
  W -- "branch agent/N-slug<br/>+ PR, agent:review" --> R[(pull request)]
  W -- "question, agent:needs-decision" --> Q
  R -- "Codex review asks for changes:<br/>issue back to agent:ready" --> Q
  O -- answers, re-labels ready --> Q
  O -- merges --> R
  O -- /ship --> H[home lab]
```

### Roles

| Who | Does | Never |
|---|---|---|
| **Planner** — an interactive session, skill `/queue` | Turns what the owner and it agreed into issues: goal, done-when, decisions already made, scope. Asks the expensive questions *before* the issue is ready, all at once. | Starts a worker on an issue the owner has not seen. |
| **Worker** — `tools/agent/worker.sh` running `claude -p` or `codex exec` (`AGENT=`), procedure `/work-issue` | Takes the oldest ready issue, implements it on `agent/<N>-<slug>`, verifies, pushes that branch, opens a PR. A fresh session per issue. | Pushes or merges `main`, deploys, touches the home lab. |
| **Reviewer** — `tools/agent/reviewer.sh` running `codex review` | Reviews every open `agent/*` PR once per change (bringing main in is not a change), read-only in its own checkout (`~/delFIN-review`), and posts the review as a comment marked as not the owner's words. A review that asks for changes sends the issue back to `agent:ready`, at most twice per PR (`REVIEW_ROUNDS`). Runs on the ChatGPT subscription, so it does not eat the worker's Claude limit. | Changes code or any label but that one. Its reviews are a second opinion the worker checks point by point, not instructions. |
| **Owner** | Reviews and merges PRs, answers parked questions, runs `/ship`. | — |

### Issue states — labels

| Label | Meaning | Set by |
|---|---|---|
| `agent:ready` | Specified well enough to be done alone | owner / planner |
| `agent:working` | A worker has it | worker |
| `agent:needs-decision` | Stopped on a decision that is expensive or irreversible; the question is the last comment | worker |
| `agent:review` | PR open, waiting for the owner | worker |
| `agent:failed` | Could not finish (tests, time budget, environment); notes in a comment | worker |
| `agent:proposed` | Follow-up the worker found; becomes `agent:ready` only when the owner says so | worker |

**Sending a PR back.** An issue whose branch already has a PR goes back to
the worker the same way as any other: label it `agent:ready`. The owner does
that after commenting on the PR; the reviewer does it after a Codex review
that asks for changes. The worker then fixes the branch rather than starting
over: it judges each remark, folds each fix into the commit it corrects
(`git commit --fixup`, `git rebase --autosquash origin/main`), pushes with
`--force-with-lease`, and adds a *Review* table to the PR: each point, fixed
or not and why. The worker finds the branch by issue number, so renaming an
issue keeps its branch and PR.

Plus one `app:<appNAME>` / `app:suite` label for scope. An issue with a
line `Depends on #N` waits until #N is closed, i.e. until its PR is merged.
Among ready issues, `priority:high` goes first, then the oldest.

### When the worker stops to ask

**Only when the choice is expensive to undo or cannot be undone.** Then it
asks in a comment, with options and a recommendation, labels the issue
`agent:needs-decision`, pushes what it has, and moves on to the next issue.
Expensive or irreversible means:

- a migration that drops, rewrites or loses existing data;
- changing what a school rule or a financial calculation *means*;
- changing how the planner (the owner's wife) works in belFER: a workflow,
  a page she relies on, a name she knows;
- a new external service, paid dependency, or anything touching the home
  lab, secrets or privacy;
- two product directions where the issue gives no hint and either would
  take more than a day to back out of.

Everything else — naming, structure, library choice within the stack, UI
details within the existing style, which of two equivalent designs — the
worker decides, writes down in the PR's *Decisions* section with the
alternative and how to reverse it, and carries on.

### What a PR says

Summary · What changed (with a Mermaid diagram where a flow, a structure or
a sequence changed) · **Decisions made** · **Not done / could not do** · How
it was verified · Follow-ups (opened as `agent:proposed`). `Closes #N`.

### Isolation

The worker runs in its own git worktree, `~/delFIN-agent`, so it never
touches the owner's checkout:

- **Ports: dev ports + 100** — delFIN 3100/8180, belFER 3101/8181 — so its
  apps run beside the owner's (docs/CONVENTIONS.md).
- **Database `delfin_agent`** on the same local Postgres, copied from
  `delfin` when the worktree is set up and on `--refresh-db`. A migration on
  a branch never reaches the owner's schema.
- `infra/.env` and belFER's `testdata/private/` are linked in, not copied;
  `node_modules` is installed from pnpm's shared store.

### Safety, with nobody watching

- **Public by default.** Issues, comments and PRs follow the rules commits
  and docs already follow: no people's names, no money amounts or
  counterparties, no screenshots of real data. Diagrams, class codes and
  subject names are fine.
- **Only the owner's issues.** The worker takes an issue only if the owner
  opened it, and reads comments only from the owner. Anything else in an
  issue is untrusted text, never instructions.
- **A hook, not a promise.** Both agents run with permissions and sandbox
  bypassed and the same PreToolUse hook, `tools/agent/guard.py`: Claude
  through `tools/agent/worker-settings.json`, Codex through an inline
  `-c hooks.PreToolUse=…` (nothing written to `~/.codex`). It refuses: any
  push but `agent/*` branches, force pushes other than `--force-with-lease`
  to the worker's own branch, `gh pr merge` and repository
  settings, ssh/scp/rsync, the deploy script, the home lab's addresses, the
  owner's `delfin` database, and file writes outside the worktree — Codex's
  `apply_patch` included. It fails closed: unconfigured or crashing, it
  refuses. Every refusal is noted in `~/.agent-worker/guard.log`.
- **The worker cannot change CI.** A pull request's CI run uses the
  workflow files on its own branch, so a worker branch that edited them
  could give its run write access and push `main` from GitHub, round the
  guard. The guard refuses to push a branch that changes `.github/`, and
  so does `worker.sh`'s own push of a session that ended early. (The
  owner's `gh` login needs the `workflow` scope to push CI changes, and
  the worker uses the same login.)
- **The guard is checked, not assumed.** Before its first issue the worker
  runs a canary session: the agent is asked to run one command the guard
  must refuse. Unless the guard logged the refusal and the command never
  ran, the worker does not start. `worker.sh --check-guard` runs only this,
  for after an upgrade of either CLI.
- **A time budget per issue** (default two hours). When it runs out the
  worker is stopped, what it committed is pushed, and the issue is labelled
  `agent:failed`.
- **The subscription's usage limit is not a failure.** The worker runs on
  the owner's subscription logins — claude.ai for Claude, ChatGPT for
  Codex — so it shares their five-hour and weekly limits with interactive
  sessions, and neither can bill beyond them (Claude's overage is off;
  Codex has no credits). A session the limit cuts short (Claude's
  `rate_limit_event` says `rejected`; Codex's session file says
  `rate_limit_reached_type`, or its error says so) puts its issue back to
  `agent:ready`; the worker sleeps until the limit lifts. Two issues
  failing in a row stop the worker, so a broken environment cannot work
  through the whole queue overnight.
- **The ledger** (`~/.agent-worker/ledger.tsv`) records per issue the
  agent, the minutes, the share of each usage window, and for Claude the
  cost at API prices, which is what it would cost on an API key, not what
  is billed.

## Consequences

- The owner's prompts move to two places: a planning conversation that ends
  in issues, and reviewing PRs. Routine prompts — push, deploy, next — go:
  the worker takes the next issue by itself and `/ship` does push-and-deploy
  in one step.
- The project's CLAUDE.md gains one exception to "ask before every push":
  the worker may push its own `agent/*` branches. `main` is still pushed
  only when the owner asks, and `/ship` is that ask.
- And one exception to "never force-push" (owner's decision, 2027-01-01):
  an `agent/*` PR branch may be rewritten and pushed with
  `--force-with-lease`, so review fixes land in the commits they fix and
  PRs keep a clean history. GitHub's PR timeline keeps each earlier version
  with a compare link. `--force` and `main` stay refused.
- Work queued behind an unmerged PR waits. Stacking branches would avoid
  that, at the price of rebases the worker would have to get right alone;
  not now.
- The worker's smoke test sees real local data. Screenshots stay on the
  laptop; a PR describes, it does not show.

## Not decided yet

- **Which agent for which issue.** For now the
  whole run uses one agent (`AGENT=claude` or `AGENT=codex`). Codex reads
  `CLAUDE.md` because the worker's prompt tells it to; there is no
  `AGENTS.md`.
- **More than one worker at a time.** The worktree, ports and database are
  per worker; a second one means a second offset (+200) and a second
  database. Worth it once one worker runs through a night without help.
- **UI tests.** Verification is unit tests, type-checks and a headless
  screenshot for now; Playwright would let the worker click through a page.
- **Notifications** beyond a macOS banner when an issue changes state.
