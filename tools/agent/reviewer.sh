#!/usr/bin/env bash
# The PR reviewer (docs/decisions/0002): reviews every open pull request from
# an agent/* branch with Codex, once per change, and posts the review as a
# comment for the owner. Bringing main into the branch is not a change. A PR
# whose issue is agent:working or agent:ready is left alone until the worker
# hands it back.
#
# A review that asks for changes sends the PR back to the worker: its issue
# goes from agent:review to agent:ready, and the worker folds the fixes into
# the branch. After REVIEW_ROUNDS such rounds the PR stays with the owner.
#
#   tools/agent/reviewer.sh                 keep going until stopped (Ctrl-C)
#   tools/agent/reviewer.sh --once          review what is waiting, then stop
#   tools/agent/reviewer.sh --dry-run <ref> review <ref> against its parent,
#                                           print the review, post nothing
#
#   REVIEW_POLL_MIN=10      wait between looks
#   REVIEW_ROUNDS=2         times a PR goes back to the worker for Codex's remarks
#   REVIEW_WORKTREE=~/delFIN-review
#
# Codex runs with its read-only sandbox in a checkout of its own, so it can
# read the code and run read-only commands but change nothing and reach no
# network; this script posts the comment. Reviews use the ChatGPT
# subscription's limits, so the worker (Claude) and the reviewer do not
# share a limit. The comment says plainly that it is not the owner's words:
# the worker takes instructions only from the owner.

set -euo pipefail

if [[ -z "${AGENT_CAFFEINATED:-}" ]]; then
  export AGENT_CAFFEINATED=1
  exec caffeinate -i "$0" "$@"
fi

OWNER_CHECKOUT="$(cd "$(dirname "$0")/../.." && pwd)"
WORKTREE="${REVIEW_WORKTREE:-$HOME/delFIN-review}"
POLL_MIN="${REVIEW_POLL_MIN:-10}"
ROUNDS="${REVIEW_ROUNDS:-2}"
STATE="$HOME/.agent-worker"
MARK="codex-review"
ONCE=
DRY=

case "${1:-}" in
  --once) ONCE=1 ;;
  --dry-run) DRY="${2:?--dry-run needs a commit}" ;;
  "") ;;
  *) echo "unknown argument: $1" >&2; exit 2 ;;
esac

mkdir -p "$STATE/reviews"
log() { printf '%s  %s\n' "$(date '+%H:%M')" "$*"; }
notify() { osascript -e "display notification \"$1\" with title \"delFIN reviewer\"" >/dev/null 2>&1 || true; }

if [[ ! -e "$WORKTREE/.git" ]]; then
  git -C "$OWNER_CHECKOUT" fetch -q origin
  git -C "$OWNER_CHECKOUT" worktree add -q --detach "$WORKTREE" origin/main
fi

instructions() {  # base pr-number-or-empty
  cat <<EOF
You are reviewing a pull request written by an unattended coding agent for
the owner of this repository, who will read your review before merging.
The change under review is \`git diff $1...HEAD\` (HEAD is checked out).
Project rules are in CLAUDE.md and docs/CONVENTIONS.md; read them.
$( [[ -n "$2" ]] && printf 'The issue it closes says what was asked:\n\n%s\n' "$(issue_text "$2")" )

Look for, in this order:
1. Bugs: wrong behaviour, broken edge cases, data loss, security holes.
2. Whether it does what the issue asked ("Done when"), and what it skipped.
3. Breaches of the public-repository rules: people's names, real money
   amounts or counterparties, real health values, screenshots, secrets.
4. Missing or weak tests for the risky parts.
5. Anything that will hurt later (design, naming) — briefly.

Report only what you are fairly sure of, most important first, each with
file:line and a one-line fix. No praise, no summary of the diff. End with
one line: "Verdict: ready to merge", "Verdict: merge after small fixes",
or "Verdict: needs rework".
EOF
}

# The issue a PR closes ("Closes #N" in its body), or nothing.
closes() {  # pr
  gh pr view "$1" --json body -q .body | grep -oE '(Closes|Fixes) #[0-9]+' | head -1 | grep -oE '[0-9]+' || true
}

# That issue's text, for the reviewer to judge "done when" against.
issue_text() {  # pr
  local n
  n=$(closes "$1")
  [[ -n "$n" ]] && gh issue view "$n" --json title,body -q '"#'"$n"' " + .title + "\n\n" + .body' 2>/dev/null || true
}

review() {  # ref base pr-or-empty out
  git -C "$WORKTREE" fetch -q origin
  git -C "$WORKTREE" checkout -q --detach "$1"
  # Stdout is the review; the transcript goes to stderr. Paths lose the
  # checkout's prefix: the comment is public.
  ( cd "$WORKTREE" && exec codex review -c 'sandbox_mode="read-only"' "$(instructions "$2" "$3")" ) \
    </dev/null 2> "$4.log" | sed "s|$WORKTREE/||g" > "$4" || true
}

if [[ -n "$DRY" ]]; then
  out="$STATE/reviews/dry-run-$(date +%Y%m%d-%H%M).md"
  review "$DRY" "$DRY^" "" "$out"
  cat "$out"
  exit 0
fi

# What a commit changes, whichever main it sits on: merging main into the
# branch, or rebasing it without conflicts, keeps the same id.
change_id() {  # sha
  local base
  base=$(git -C "$WORKTREE" merge-base origin/main "$1") || return 1
  git -C "$WORKTREE" diff "$base" "$1" | git patch-id --stable | cut -d' ' -f1
}

# Whether an earlier review covers this commit: the same commit, or one that
# changes the same thing.
reviewed() {  # pr sha
  local seen now old
  seen=$(gh pr view "$1" --json comments -q '.comments[].body' \
           | grep -oE "<!-- $MARK:[0-9a-f]{40} -->" | grep -oE '[0-9a-f]{40}' || true)
  [[ -n "$seen" ]] || return 1
  grep -qx "$2" <<<"$seen" && return 0
  now=$(change_id "$2") && [[ -n "$now" ]] || return 1
  for old in $seen; do
    [[ "$(change_id "$old" 2>/dev/null)" == "$now" ]] && return 0
  done
  return 1
}

# A review that asks for changes puts the PR's issue back in the worker's
# queue, REVIEW_ROUNDS times at most; after that the owner has it.
send_back() {  # pr issue verdict
  local reviews
  [[ "$3" == "Verdict: merge after small fixes" || "$3" == "Verdict: needs rework" ]] || return 0
  gh issue view "$2" --json labels -q '.labels[].name' | grep -qx agent:review || return 0
  reviews=$(gh pr view "$1" --json comments -q '.comments[].body' | grep -cE "<!-- $MARK:[0-9a-f]{40} -->" || true)
  if (( reviews <= ROUNDS )); then
    gh issue edit "$2" --add-label agent:ready --remove-label agent:review >/dev/null
    gh issue comment "$2" --body "🤖 Codex asked for changes on #$1 (round $reviews of $ROUNDS); back in the worker's queue to fold them in." >/dev/null
    log "PR #$1 — sent back to the worker (round $reviews of $ROUNDS)"
  else
    gh issue comment "$2" --body "🤖 Codex still has remarks on #$1 after $ROUNDS rounds of fixes; it stays with the owner." >/dev/null
    log "PR #$1 — $ROUNDS rounds done; left for the owner"
  fi
}

log "Reviewer on $(gh repo view --json nameWithOwner -q .nameWithOwner), Codex, every $POLL_MIN min. Stop: Ctrl-C"
while :; do
  git -C "$WORKTREE" fetch -q origin
  while IFS=$'\t' read -r pr branch sha; do
    [[ -z "$pr" ]] && continue
    reviewed "$pr" "$sha" && continue
    issue=$(closes "$pr")
    if [[ -n "$issue" ]] && gh issue view "$issue" --json labels -q '.labels[].name' | grep -qxE 'agent:(working|ready)'; then
      continue  # the worker has it or will (CI, earlier remarks); review what it hands back
    fi
    log "PR #$pr ($branch @ ${sha:0:7}) — reviewing"
    out="$STATE/reviews/$pr-${sha:0:7}.md"
    review "origin/$branch" origin/main "$pr" "$out"
    if [[ ! -s "$out" ]]; then
      log "PR #$pr — Codex gave no review; transcript: ${out/#$HOME/~}.log"
      continue
    fi
    {
      printf '<!-- %s:%s -->\n' "$MARK" "$sha"
      printf '🤖 **Codex review of `%s`** — an automated second opinion for the owner, not the owner'"'"'s words.\n\n' "${sha:0:7}"
      cat "$out"
    } > "$out.comment"
    gh pr comment "$pr" --body-file "$out.comment" >/dev/null
    verdict=$(grep -oE 'Verdict: [a-z ]+' "$out" | tail -1 | sed 's/ *$//')
    log "PR #$pr — ${verdict:-reviewed}"
    notify "PR #$pr: ${verdict:-reviewed}"
    [[ -n "$issue" ]] && send_back "$pr" "$issue" "$verdict"
  done < <(gh pr list --state open --limit 50 --json number,headRefName,headRefOid \
             -q '.[] | select(.headRefName | startswith("agent/")) | [.number, .headRefName, .headRefOid] | @tsv')
  [[ -n "$ONCE" ]] && break
  sleep $(( POLL_MIN * 60 )) & wait $! || true
done
