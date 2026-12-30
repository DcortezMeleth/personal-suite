#!/usr/bin/env bash
# The issue worker (docs/decisions/0002): takes ready GitHub issues one at a
# time and hands each back as a pull request.
#
#   tools/agent/worker.sh               keep going until stopped
#   tools/agent/worker.sh --once        take one issue, then stop
#   tools/agent/worker.sh --refresh-db  re-copy delfin into delfin_agent first
#
# Stop it between issues with `touch ~/.agent-worker/STOP`, or at once with
# Ctrl-C: the issue in hand goes back to agent:ready, its commits pushed.
#
#   AGENT=claude           the agent CLI that does the work (only claude so far)
#   AGENT_MODEL=           model for the worker; empty means your default
#   AGENT_TIMEOUT_MIN=120  time budget per issue
#   AGENT_POLL_MIN=10      wait between looks when nothing is ready
#   AGENT_WORKTREE=~/delFIN-agent
#
# What it does per issue — the agent itself follows .claude/skills/work-issue:
#   1. picks the next ready issue (tools/agent/pick.py);
#   2. checks out agent/<N>-<slug> in the worktree, from origin/main or from
#      where an earlier attempt left it;
#   3. labels it agent:working and runs a fresh agent session on it, with the
#      guard hook (tools/agent/guard.py) and a time budget;
#   4. if the agent did not hand the issue back (crash, budget, Ctrl-C),
#      pushes what was committed and says so on the issue;
#   5. stops the apps the agent left running, notes time and cost in
#      ~/.agent-worker/ledger.tsv, shows a macOS notification.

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
STATE="$HOME/.agent-worker"
STOP="$STATE/STOP"
ONCE=
REFRESH=

for arg in "$@"; do
  case "$arg" in
    --once) ONCE=1 ;;
    --refresh-db) REFRESH=--refresh-db ;;
    *) echo "unknown argument: $arg" >&2; exit 2 ;;
  esac
done

case "$AGENT" in
  claude) ;;
  *) echo "AGENT=$AGENT is not wired up yet: it needs its own guard before it runs unattended (docs/decisions/0002)." >&2; exit 2 ;;
esac

mkdir -p "$STATE/logs"
rm -f "$STOP"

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

# Check out the issue's branch: where an earlier attempt pushed it, else fresh
# from origin/main. Whatever an earlier, killed session left uncommitted goes.
checkout() {  # branch
  git -C "$AGENT_WORKTREE" fetch -q origin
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

prompt() {  # number title branch mode
  cat <<EOF
You are the unattended issue worker for $REPO (docs/decisions/0002).

Issue: #$1 — $2
Branch: $3, already checked out in $AGENT_WORKTREE, your working directory.
$( [[ "$4" == resume ]] && echo "This branch has work from an earlier attempt. Read the issue's comments — the owner's latest ones answer what stopped it — and carry on from there." )
Nobody is watching this session. Do not ask questions here; follow the
procedure below, which says when to park a question on the issue instead.

EOF
  awk 'seen >= 2 { print } /^---$/ { seen++ }' "$SKILL"   # the skill, without its front matter
}

AGENT_PID=
INTERRUPTED=
trap 'INTERRUPTED=1; [[ -n "$AGENT_PID" ]] && kill "$AGENT_PID" 2>/dev/null' INT TERM

# Run the agent with a time budget. Returns its exit code, 124 on timeout,
# 130 when interrupted.
run_agent() {  # prompt logfile
  ( cd "$AGENT_WORKTREE" && exec claude -p "$1" \
      --settings "$TOOLS/worker-settings.json" \
      --permission-mode bypassPermissions \
      ${AGENT_MODEL:+--model "$AGENT_MODEL"} \
      --output-format stream-json --verbose ) > "$2" 2>&1 &
  AGENT_PID=$!
  local deadline=$(( $(date +%s) + TIMEOUT_MIN * 60 )) code=0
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

# Stop whatever the agent left listening on the worker's ports (+100).
stop_apps() {
  local pids
  pids=$(lsof -nP -tiTCP:3100-3109 -sTCP:LISTEN 2>/dev/null; lsof -nP -tiTCP:8180-8189 -sTCP:LISTEN 2>/dev/null) || true
  [[ -n "$pids" ]] && kill $pids 2>/dev/null || true
}

labels_of() { gh issue view "$1" -R "$REPO" --json labels -q '[.labels[].name]|join(",")'; }

# Time, turns and cost of a session, from the stream's final `result` event.
result_of() {  # logfile
  python3 - "$1" <<'EOF'
import json, sys
r = {}
for line in open(sys.argv[1], errors="replace"):
    if '"type":"result"' in line:
        try:
            event = json.loads(line)
        except ValueError:
            continue
        if event.get("type") == "result":
            r = event
print(f'{r.get("duration_ms", 0) // 60000}\t{r.get("num_turns", 0)}\t{r.get("total_cost_usd", 0):.2f}')
EOF
}

handle() {  # number branch title
  local n=$1 branch=$2 title=$3 mode code=0 logfile labels outcome reason
  logfile="$STATE/logs/$n-$(date +%Y%m%d-%H%M).jsonl"
  mode=$(checkout "$branch")
  gh issue edit "$n" -R "$REPO" --add-label agent:working \
      --remove-label agent:ready --remove-label agent:needs-decision --remove-label agent:failed >/dev/null
  log "#$n $title — $mode on $branch"

  run_agent "$(prompt "$n" "$title" "$branch" "$mode")" "$logfile" || code=$?
  stop_apps

  labels=$(labels_of "$n")
  if [[ ",$labels," == *",agent:working,"* ]]; then
    case $code in
      124) reason="ran out of its ${TIMEOUT_MIN}-minute budget" ;;
      130) reason="was stopped by the owner" ;;
      *)   reason="ended (exit $code) without handing the issue back" ;;
    esac
    if [[ -n "$(git -C "$AGENT_WORKTREE" log --oneline "origin/main..$branch" 2>/dev/null)" ]]; then
      git -C "$AGENT_WORKTREE" push -q -u origin "$branch" 2>/dev/null || true
      reason="$reason. Its commits so far are on \`$branch\`"
    fi
    if [[ $code == 130 ]]; then
      gh issue edit "$n" -R "$REPO" --add-label agent:ready --remove-label agent:working >/dev/null
    else
      gh issue edit "$n" -R "$REPO" --add-label agent:failed --remove-label agent:working >/dev/null
    fi
    gh issue comment "$n" -R "$REPO" --body "🤖 The worker $reason. Local session log: \`${logfile/#$HOME/~}\`." >/dev/null
    labels=$(labels_of "$n")
  fi

  outcome=$(tr ',' '\n' <<<"$labels" | grep -E '^agent:(review|needs-decision|failed|ready)$' | head -1)
  IFS=$'\t' read -r minutes turns cost <<<"$(result_of "$logfile")"
  printf '%s\t%s\t%s\t%s\t%s\t%s\n' "$(date '+%F %H:%M')" "$n" "${outcome:-?}" "$minutes" "$turns" "$cost" >> "$STATE/ledger.tsv"
  log "#$n → ${outcome:-?} (${minutes} min, ${turns} turns, \$${cost})"
  notify "#$n → ${outcome#agent:}: $title"
}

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
  handle "$number" "$branch" "$title"
  [[ -n "$ONCE" ]] && break
done
notify "Worker stopped"
