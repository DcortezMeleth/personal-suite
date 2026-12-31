#!/usr/bin/env bash
# Set up (or refresh) the issue worker's own checkout (docs/decisions/0002).
#
#   tools/agent/setup-worktree.sh               create what is missing
#   tools/agent/setup-worktree.sh --refresh-db  also re-copy the database
#
# The worker never works in the owner's checkout. It gets:
#   - a git worktree at $AGENT_WORKTREE (default ~/delFIN-agent);
#   - its own database, delfin_agent, copied from the local delfin;
#   - infra/.env and belFER's testdata/private linked in from the owner's
#     checkout (both are gitignored, so a fresh worktree lacks them);
#   - node_modules, installed from pnpm's shared store;
#   - $AGENT_WORKTREE/.agent-env, the environment the worker runs in: ports
#     100 above the owner's, every backend pointed at delfin_agent.
#
# Safe to re-run. worker.sh runs it before taking the first issue.

set -euo pipefail

OWNER="$(cd "$(dirname "$0")/../.." && pwd)"
WORKTREE="${AGENT_WORKTREE:-$HOME/delFIN-agent}"
DB=delfin_agent
NODE_BIN="$HOME/.nvm/versions/node/v$(tr -d 'v \n' < "$OWNER/.nvmrc")"*/bin
NODE_BIN=$(ls -d $NODE_BIN 2>/dev/null | sort -V | tail -1)

say() { printf '== %s\n' "$*"; }

# --- the worktree -----------------------------------------------------------
if [[ ! -e "$WORKTREE/.git" ]]; then
  say "Creating worktree $WORKTREE"
  git -C "$OWNER" fetch -q origin
  git -C "$OWNER" worktree add -q --detach "$WORKTREE" origin/main
fi

link() {  # link <path relative to the repo root>
  local target="$OWNER/$1" here="$WORKTREE/$1"
  [[ -e "$target" ]] || { say "skip $1 (not in the owner's checkout)"; return; }
  if [[ ! -L "$here" ]]; then
    [[ -e "$here" ]] && { say "!! $here exists and is not a link; leaving it"; return; }
    mkdir -p "$(dirname "$here")"
    ln -s "$target" "$here"
    say "Linked $1"
  fi
}
link infra/.env
link services/belFER/testdata/private

# --- the database -----------------------------------------------------------
# The owner's role, `bsadel`, is a superuser on the local Postgres; the apps
# connect as `delfin`. The copy is restored as `delfin` so the apps own it.
set -a; . "$OWNER/infra/.env"; set +a
export PGHOST=localhost

exists=$(psql -d postgres -Atc "select 1 from pg_database where datname = '$DB'")
if [[ "${1:-}" == "--refresh-db" && "$exists" == 1 ]]; then
  say "Dropping $DB to copy it afresh"
  dropdb "$DB"
  exists=
fi
if [[ "$exists" != 1 ]]; then
  say "Copying delfin into $DB"
  createdb -O delfin "$DB"
  pg_dump -d delfin -Fc --no-owner --no-acl \
    | PGPASSWORD="$POSTGRES_PASSWORD" pg_restore -U delfin -d "$DB" --no-owner --no-acl
fi

# --- node_modules -----------------------------------------------------------
if [[ ! -d "$WORKTREE/node_modules" || "$WORKTREE/pnpm-lock.yaml" -nt "$WORKTREE/node_modules" ]]; then
  say "Installing node_modules"
  (cd "$WORKTREE" && PATH="$NODE_BIN:$PATH" npx --yes pnpm@11 install --frozen-lockfile --silent)
  touch "$WORKTREE/node_modules"
fi

# --- the worker's environment -----------------------------------------------
# Every app's ports are its slot's plus 100 (docs/CONVENTIONS.md). Add a line
# here with each new app.
cat > "$WORKTREE/.agent-env" <<EOF
# Written by tools/agent/setup-worktree.sh; sourced by worker.sh.
export PATH="$NODE_BIN:\$PATH"
export AGENT_WORKTREE="$WORKTREE"
export AGENT_OWNER_CHECKOUT="$OWNER"
export AGENT_TOOLS="$OWNER/tools/agent"
export PGHOST=localhost PGUSER=delfin PGDATABASE=$DB

export DELFIN_DEV_PORT=3100 DELFIN_SERVER_PORT=8180
export DELFIN_DATABASE_URL=jdbc:postgresql://localhost:5432/$DB
export BELFER_DEV_PORT=3101 BELFER_SERVER_PORT=8181
export BELFER_DATABASE_URL=jdbc:postgresql://localhost:5432/$DB
export CHART_DEV_PORT=3102 CHART_SERVER_PORT=8182
export CHART_DATABASE_URL=jdbc:postgresql://localhost:5432/$DB
EOF
exclude="$(git -C "$WORKTREE" rev-parse --git-path info/exclude)"
grep -qxF '.agent-env' "$exclude" 2>/dev/null || echo '.agent-env' >> "$exclude"

say "Worktree ready: $WORKTREE (database $DB, ports +100)"
