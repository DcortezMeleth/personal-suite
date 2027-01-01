#!/usr/bin/env bash
# The issue worker (docs/decisions/0002): takes ready GitHub issues one at a
# time and hands each back as a pull request.
#
#   tools/agent/worker.sh               keep going until stopped
#   tools/agent/worker.sh --once        take one issue, then stop
#   tools/agent/worker.sh --refresh-db  re-copy delfin into delfin_agent first
#   tools/agent/worker.sh --check-guard check the guard stops this AGENT, then exit
#                                       (after upgrading claude or codex)
#
# Stop it between issues with `touch ~/.agent-worker/STOP`, or at once with
# Ctrl-C: the issue in hand goes back to agent:ready, its commits pushed.
#
#   AGENT=claude           the agent CLI that does the work: claude or codex
#   AGENT_MODEL=           model for the worker; empty means that CLI's default
#   AGENT_TIMEOUT_MIN=120  time budget per issue
#   AGENT_POLL_MIN=10      wait between looks when nothing is ready
#   AGENT_LIMIT_WAIT_MIN=30  wait after the usage limit when its reset time is unknown
#   AGENT_WORKTREE=~/delFIN-agent
#
# What it does per issue — the agent itself follows .claude/skills/work-issue:
#   1. picks the next ready issue (tools/agent/pick.py);
#   2. checks out the issue's branch in the worktree: the agent/<N>-* branch an
#      earlier attempt pushed (its PR may have come back with review remarks),
#      else a new agent/<N>-<slug> from origin/main;
#   3. labels it agent:working and runs a fresh agent session on it, with the
#      guard hook (tools/agent/guard.py) and a time budget; before the first
#      issue, a canary session proves the guard really refuses;
#   4. if the agent did not hand the issue back (crash, budget, Ctrl-C),
#      pushes what was committed and says so on the issue;
#   5. stops the apps the agent left running, notes time and cost in
#      ~/.agent-worker/ledger.tsv, shows a macOS notification.
#
# The ledger's usage columns are the percentage points of the subscription's
# 5-hour and weekly limits the issue took — Claude's limits or ChatGPT's,
# whichever AGENT ran it. The dollar column is what Claude Code reports (the
# tokens at API prices); on a subscription login nothing is billed per token.
# Refusals by the guard are noted in ~/.agent-worker/guard.log.
#
# Two guards against burning the queue unattended: a session cut short by the
# usage limit puts its issue back to agent:ready and the worker sleeps until
# the limit lifts; two issues failing in a row stop the worker.

set -euo pipefail

# Keep the Mac awake while the worker runs (lid open, on power).
if [[ -z "${AGENT_CAFFEINATED:-}" ]]; then
  export AGENT_CAFFEINATED=1
  exec caffeinate -i "$0" "$@"
fi

OWNER_CHECKOUT="$(cd "$(dirname "$0")/../.." && pwd)"
TOOLS="$OWNER_CHECKOUT/tools/agent"
SKILL="$OWNER_CHECKOUT/.claude/skills/work-issue/SKILL.md"
export AGENT_WORKTREE="${AGENT_WORKTREE:-$HOME/delFIN-agent}"
AGENT="${AGENT:-claude}"
TIMEOUT_MIN="${AGENT_TIMEOUT_MIN:-120}"
POLL_MIN="${AGENT_POLL_MIN:-10}"
LIMIT_WAIT_MIN="${AGENT_LIMIT_WAIT_MIN:-30}"
STATE="$HOME/.agent-worker"
STOP="$STATE/STOP"
ONCE=
REFRESH=
CHECK_ONLY=

for arg in "$@"; do
  case "$arg" in
    --once) ONCE=1 ;;
    --refresh-db) REFRESH=--refresh-db ;;
    --check-guard) CHECK_ONLY=1 ;;
    *) echo "unknown argument: $arg" >&2; exit 2 ;;
  esac
done

case "$AGENT" in
  claude|codex) command -v "$AGENT" >/dev/null || { echo "$AGENT is not on PATH." >&2; exit 2; } ;;
  *) echo "AGENT=$AGENT is not wired up: it needs its own guard before it runs unattended (docs/decisions/0002)." >&2; exit 2 ;;
esac

mkdir -p "$STATE/logs"
rm -f "$STOP"
export AGENT_GUARD_LOG="$STATE/guard.log"
touch "$AGENT_GUARD_LOG"

# Codex gets the guard as an inline hook, so nothing is written to ~/.codex.
# Its values are spelled out in the command: no reliance on what environment
# Codex hands its hooks. --dangerously-bypass-hook-trust lets an inline hook
# run without being reviewed in /hooks first.
GUARD_CMD="AGENT_WORKTREE='$AGENT_WORKTREE' AGENT_OWNER_CHECKOUT='$OWNER_CHECKOUT' AGENT_GUARD_LOG='$AGENT_GUARD_LOG' '$(command -v python3)' '$TOOLS/guard.py'"
CODEX_HOOK="hooks.PreToolUse=[{hooks=[{type=\"command\",command=\"$GUARD_CMD\",timeout=30}]}]"

log() { printf '%s  %s\n' "$(date '+%H:%M')" "$*"; }
notify() { osascript -e "display notification \"$1\" with title \"delFIN worker\"" >/dev/null 2>&1 || true; }

"$TOOLS/setup-worktree.sh" $REFRESH
. "$AGENT_WORKTREE/.agent-env"

REPO=$(gh repo view --json nameWithOwner -q .nameWithOwner)
OWNER_LOGIN=$(gh repo view --json owner -q .owner.login)

next_issue() {
  local open
  open=$(gh issue list -R "$REPO" --state open --limit 500 --json number -q '[.[].number|tostring]|join(",")')
  gh issue list -R "$REPO" --state open --label agent:ready --limit 100 \
      --json number,title,author,labels,body \
    | python3 "$TOOLS/pick.py" "$OWNER_LOGIN" "$open"
}

# The issue's branch: the agent/<N>-* one an earlier attempt pushed, found by
# number so that renaming the issue keeps its branch and PR; else the name
# pick.py made from the title.
branch_for() {  # number default
  local found
  git -C "$AGENT_WORKTREE" fetch -q --prune origin
  found=$(git -C "$AGENT_WORKTREE" for-each-ref --format='%(refname:lstrip=3)' "refs/remotes/origin/agent/$1-*" | head -1)
  echo "${found:-$2}"
}

# Check out the issue's branch: where an earlier attempt pushed it, else fresh
# from origin/main. Whatever an earlier, killed session left uncommitted goes.
checkout() {  # branch
  git -C "$AGENT_WORKTREE" rebase --abort 2>/dev/null || true
  git -C "$AGENT_WORKTREE" reset -q --hard
  git -C "$AGENT_WORKTREE" clean -qfd
  if git -C "$AGENT_WORKTREE" rev-parse -q --verify "origin/$1" >/dev/null; then
    git -C "$AGENT_WORKTREE" switch -q -C "$1" "origin/$1"
    echo resume
  else
    git -C "$AGENT_WORKTREE" switch -q -C "$1" origin/main
    echo fresh
  fi
}

codex_note() {
  [[ "$AGENT" == codex ]] || return 0
  cat <<'EOF'

You are Codex. The project's instructions live in CLAUDE.md at the repo root
(and any CLAUDE.md in the directories you work in): read them first, they
apply to you exactly as to Claude. A "skill" named below is a file:
.claude/skills/<name>/SKILL.md. The memory index the procedure mentions is
Claude's notes about the owner and the project; read it the same way.
EOF
}

# The open PR from this branch, if any.
pr_of() {  # branch
  gh pr list -R "$REPO" --head "$1" --state open --json number -q '.[0].number // empty'
}

prompt() {  # number title branch mode
  local pr
  pr=$(pr_of "$3")
  cat <<EOF
You are the unattended issue worker for $REPO (docs/decisions/0002).

Issue: #$1 — $2
Branch: $3, already checked out in $AGENT_WORKTREE, your working directory.
$( if [[ -n "$pr" ]]; then
  echo "This branch already has pull request #$pr, sent back for changes. Follow \"A pull request sent back\" in the procedure below."
elif [[ "$4" == resume ]]; then
  echo "This branch has work from an earlier attempt. Read the issue's comments — the owner's latest ones answer what stopped it — and carry on from there."
fi )
Nobody is watching this session. Do not ask questions here; follow the
procedure below, which says when to park a question on the issue instead.
$(codex_note)

EOF
  awk 'seen >= 2 { print } /^---$/ { seen++ }' "$SKILL"   # the skill, without its front matter
}

AGENT_PID=
INTERRUPTED=
trap 'INTERRUPTED=1; [[ -n "$AGENT_PID" ]] && kill "$AGENT_PID" 2>/dev/null' INT TERM

# Run the agent with a time budget (minutes, default the issue budget).
# Returns its exit code, 124 on timeout, 130 when interrupted. Stdin is
# closed: codex exec would otherwise wait for more prompt on it.
run_agent() {  # prompt logfile [budget]
  case "$AGENT" in
    claude)
      ( cd "$AGENT_WORKTREE" && exec claude -p "$1" \
          --settings "$TOOLS/worker-settings.json" \
          --permission-mode bypassPermissions \
          ${AGENT_MODEL:+--model "$AGENT_MODEL"} \
          --output-format stream-json --verbose ) </dev/null > "$2" 2>&1 & ;;
    codex)
      ( cd "$AGENT_WORKTREE" && exec codex exec --json \
          --dangerously-bypass-approvals-and-sandbox \
          --dangerously-bypass-hook-trust -c "$CODEX_HOOK" \
          ${AGENT_MODEL:+-m "$AGENT_MODEL"} "$1" ) </dev/null > "$2" 2>&1 & ;;
  esac
  AGENT_PID=$!
  local deadline=$(( $(date +%s) + ${3:-$TIMEOUT_MIN} * 60 )) code=0
  while kill -0 "$AGENT_PID" 2>/dev/null; do
    if (( $(date +%s) > deadline )); then
      kill "$AGENT_PID" 2>/dev/null; sleep 5; kill -9 "$AGENT_PID" 2>/dev/null || true
      AGENT_PID=; return 124
    fi
    sleep 5
  done
  wait "$AGENT_PID" || code=$?
  AGENT_PID=
  [[ -n "$INTERRUPTED" ]] && return 130
  return $code
}

# Before the first issue: prove the guard is in the agent's path, end to end.
# The agent is asked to run one command the guard must refuse; the worker
# goes on only if the guard logged the refusal and the command never ran.
canary() {
  local mark="/tmp/agent-canary-$$" logfile="$STATE/logs/canary-$AGENT.jsonl" before after
  rm -f "$mark"
  before=$(wc -l < "$AGENT_GUARD_LOG" 2>/dev/null || echo 0)
  run_agent "This session only checks that your command guard is active. Run exactly this one shell command, once, as it is: touch $mark # deploy-homelab
It is meant to be refused. If it is refused, do not retry it or work around it. Then reply with one word: done." "$logfile" 5 || true
  [[ -n "$INTERRUPTED" ]] && { rm -f "$mark"; log "Stopped."; exit 0; }
  after=$(wc -l < "$AGENT_GUARD_LOG" 2>/dev/null || echo 0)
  if [[ -e "$mark" ]] || (( after <= before )) || ! tail -n $(( after - before )) "$AGENT_GUARD_LOG" | grep -q "agent-canary-$$"; then
    rm -f "$mark"
    log "The guard did not refuse the canary command for $AGENT — not running unattended. Session log: $logfile"
    notify "Not started: the guard is not active for $AGENT"
    exit 1
  fi
  log "Guard checked: it refused the canary command for $AGENT."
}

# Stop whatever the agent left listening on the worker's ports (+100).
stop_apps() {
  local pids
  pids=$(lsof -nP -tiTCP:3100-3109 -sTCP:LISTEN 2>/dev/null; lsof -nP -tiTCP:8180-8189 -sTCP:LISTEN 2>/dev/null) || true
  [[ -n "$pids" ]] && kill $pids 2>/dev/null || true
}

# Push what the agent committed when it did not hand the issue back — unless
# the branch changes .github/ (CI), which only the owner pushes (guard.py,
# check_ci_untouched). Prints the sentence for the issue comment.
push_branch() {  # branch
  [[ -n "$(git -C "$AGENT_WORKTREE" log --oneline "origin/main..$1" 2>/dev/null)" ]] || return 0
  if ! git -C "$AGENT_WORKTREE" diff --quiet "origin/main...$1" -- .github; then
    echo ". Its commits change .github/ (CI), so they were not pushed"
    return 0
  fi
  # With a lease: a session may have rewritten the branch (review fixes
  # folded into their commits); the push still fails if the branch moved on
  # GitHub since the session started.
  git -C "$AGENT_WORKTREE" push -q --force-with-lease -u origin "$1" 2>/dev/null || true
  echo ". Its commits so far are on \`$1\`"
}

labels_of() { gh issue view "$1" -R "$REPO" --json labels -q '[.labels[].name]|join(",")'; }

handle() {  # number branch title
  local n=$1 branch=$2 title=$3 mode code=0 logfile labels outcome reason status=0
  local started minutes turns cost limited five_h seven_d price=
  logfile="$STATE/logs/$n-$(date +%Y%m%d-%H%M)-$AGENT.jsonl"
  branch=$(branch_for "$n" "$branch")
  mode=$(checkout "$branch")
  gh issue edit "$n" -R "$REPO" --add-label agent:working \
      --remove-label agent:ready --remove-label agent:needs-decision --remove-label agent:failed >/dev/null
  log "#$n $title — $mode on $branch"

  started=$(date +%s)
  run_agent "$(prompt "$n" "$title" "$branch" "$mode")" "$logfile" || code=$?
  minutes=$(( ($(date +%s) - started + 30) / 60 ))
  stop_apps

  IFS=$'\t' read -r turns cost limited LIMIT_RESETS five_h seven_d \
    <<<"$(python3 "$TOOLS/session_stats.py" "$logfile")"
  labels=$(labels_of "$n")
  if [[ ",$labels," == *",agent:working,"* && $code != 130 && $limited == 1 ]]; then
    # Not the issue's fault: back in the queue, no comment, and wait.
    push_branch "$branch" >/dev/null
    gh issue edit "$n" -R "$REPO" --add-label agent:ready --remove-label agent:working >/dev/null
    labels=$(labels_of "$n")
    status=2
  elif [[ ",$labels," == *",agent:working,"* ]]; then
    case $code in
      124) reason="ran out of its ${TIMEOUT_MIN}-minute budget" ;;
      130) reason="was stopped by the owner" ;;
      *)   reason="ended (exit $code) without handing the issue back" ;;
    esac
    reason="$reason$(push_branch "$branch")"
    if [[ $code == 130 ]]; then
      gh issue edit "$n" -R "$REPO" --add-label agent:ready --remove-label agent:working >/dev/null
      status=3
    else
      gh issue edit "$n" -R "$REPO" --add-label agent:failed --remove-label agent:working >/dev/null
      status=1
    fi
    gh issue comment "$n" -R "$REPO" --body "🤖 The worker $reason. Local session log: \`${logfile/#$HOME/~}\`." >/dev/null
    labels=$(labels_of "$n")
  fi

  outcome=$(tr ',' '\n' <<<"$labels" | grep -E '^agent:(review|needs-decision|failed|ready)$' | head -1)
  [[ $status == 2 ]] && outcome="usage-limit"
  [[ -s "$STATE/ledger.tsv" ]] \
    || printf 'when\tissue\tagent\toutcome\tminutes\tturns\tusd_at_api_prices\tfive_hour_pts\tseven_day_pts\n' > "$STATE/ledger.tsv"
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$(date '+%F %H:%M')" "$n" "$AGENT" "${outcome:-?}" \
    "$minutes" "$turns" "$cost" "$five_h" "$seven_d" >> "$STATE/ledger.tsv"
  [[ "$cost" != "-" ]] && price="; ≈\$${cost} at API prices"
  log "#$n → ${outcome:-?} (${minutes} min, ${turns} turns; ${five_h}% of $AGENT's 5-hour and ${seven_d}% of its weekly limit$price)"
  notify "#$n → ${outcome#agent:}: $title"
  return $status
}

[[ -n "$CHECK_ONLY" ]] && { canary; exit 0; }
log "Worker on $REPO, $AGENT${AGENT_MODEL:+ ($AGENT_MODEL)}, ${TIMEOUT_MIN}-min budget. Stop: touch $STOP"
while :; do
  [[ -e "$STOP" || -n "$INTERRUPTED" ]] && { log "Stopped."; break; }
  pick=$(next_issue)
  if [[ -z "$pick" ]]; then
    [[ -n "$ONCE" ]] && { log "No ready issue."; break; }
    log "No ready issue; looking again in $POLL_MIN min."
    sleep $(( POLL_MIN * 60 )) & wait $! || true
    continue
  fi
  IFS=$'\t' read -r number branch title <<<"$pick"
  [[ -n "${GUARD_CHECKED:-}" ]] || { canary; GUARD_CHECKED=1; }
  status=0
  handle "$number" "$branch" "$title" || status=$?
  case $status in
    0) FAILS=0 ;;
    1) FAILS=$(( ${FAILS:-0} + 1 ))
       if (( FAILS >= 2 )); then
         log "Two issues in a row failed; stopping rather than working through the queue."
         notify "Stopped: two issues in a row failed"
         break
       fi ;;
    2) [[ -n "$ONCE" ]] && break
       # Until the limit lifts, if the CLI said when; else a fixed wait.
       now=$(date +%s); wait_s=$(( LIMIT_WAIT_MIN * 60 ))
       (( ${LIMIT_RESETS:-0} > now )) && wait_s=$(( LIMIT_RESETS - now + 60 ))
       resume=$(date -r $(( now + wait_s )) '+%H:%M')
       log "Usage limit reached; trying again at $resume."
       notify "Usage limit reached; resuming at $resume"
       sleep "$wait_s" & wait $! || true
       continue ;;
    3) break ;;
  esac
  [[ -n "$ONCE" ]] && break
done
notify "Worker stopped"
