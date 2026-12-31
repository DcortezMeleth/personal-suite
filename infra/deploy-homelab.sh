#!/usr/bin/env bash
# Deploy the suite's apps to the home lab: VM 101 "platforma" on pve01.
#
#   infra/deploy-homelab.sh            build, ship, (re)start everything
#   infra/deploy-homelab.sh --no-build ship and restart what was built last
#
# Needs the `platforma` SSH alias (ProxyJump through pve01). Nothing here
# needs Docker on the laptop: Bazel writes each image as a tarball and the
# VM's Docker loads it.
#
# The images Bazel builds are linux/amd64 already. The one step Bazel cannot
# do — compiling FET into the belFER backend image — runs on the VM, which is
# an x86-64 machine, so it compiles natively instead of under emulation.
#
# The VM keeps its own infra/.env (the Postgres password). It is created on
# the first deploy from a random value, readable only by its owner, and never
# printed or copied back.

set -euo pipefail

HOST=platforma
REMOTE_DIR=platforma          # under the remote user's home
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

# Every app of the suite and the port its frontend is published on in the
# home lab (docs/CONVENTIONS.md: 9300 + its slot). The images to build and
# ship, and the health checks at the end, all follow from this list; the
# ports themselves are set in docker-compose.homelab.yml.
APPS=(
  delFIN:9300
  belFER:9301
  cHART:9302
)

IMAGES=()
for entry in "${APPS[@]}"; do
  app="${entry%%:*}"
  IMAGES+=(//services/$app/backend:server_image_load //services/$app/frontend:frontend_image_load)
done

COMPOSE="docker compose -f docker-compose.yml -f docker-compose.homelab.yml"

say() { printf '\n== %s\n' "$*"; }

if [[ "${1:-}" != "--no-build" ]]; then
  say "Building images"
  bazel build --output_groups=+tarball "${IMAGES[@]}"
fi

# Images go over in pieces, one at a time, so that a broken transfer costs one
# piece rather than the whole image. pve01 reaches the house over Wi-Fi, and
# on 2026-12-14 every transfer that lasted more than a couple of minutes took
# it off the network, the printer and shares with it. Until 2026-12-16 each
# piece was followed by a pause until pve01 answered again. The cause was the
# Wi-Fi card's power saving; with it off, 250 MB went over in one stream
# without a drop, so the pause now comes only after a piece that broke.
# (rsync's resume did not help: macOS's openrsync starts a new temporary file
# on every attempt.) An image the VM already holds, by checksum, is skipped.
PIECE=25m
PVE01=192.168.0.183

wait_for_pve01() {
  local ok=0
  until (( ok >= 3 )); do
    if ping -c 1 -W 2000 "$PVE01" >/dev/null 2>&1; then ok=$((ok + 1)); else ok=0; sleep 5; fi
  done
}

ship() {  # ship <local tarball> <name on the VM>
  local tarball="$1" dest="$2" sum remote parts p attempt
  sum="$(shasum -a 256 "$tarball" | cut -d' ' -f1)"
  remote="$(ssh "$HOST" "sha256sum $REMOTE_DIR/images/$dest 2>/dev/null | cut -d' ' -f1" || true)"
  if [[ "$sum" == "$remote" ]]; then echo "  $dest unchanged"; return; fi

  parts="$(mktemp -d)"
  split -b "$PIECE" "$tarball" "$parts/part."
  ssh "$HOST" "rm -rf $REMOTE_DIR/images/parts && mkdir -p $REMOTE_DIR/images/parts"
  for p in "$parts"/part.*; do
    for attempt in 1 2 3 4 5 6 7 8; do
      scp -q -o ConnectTimeout=20 "$p" "$HOST:$REMOTE_DIR/images/parts/" && break
      [[ $attempt == 8 ]] && { echo "giving up on $dest" >&2; rm -rf "$parts"; exit 1; }
      echo "  piece $(basename "$p") broke, retrying" >&2
      sleep 10; wait_for_pve01
    done
  done
  rm -rf "$parts"
  ssh "$HOST" "cd $REMOTE_DIR/images && cat parts/part.* > $dest.new \
    && [ \"\$(sha256sum $dest.new | cut -d' ' -f1)\" = $sum ] \
    && mv $dest.new $dest && rm -rf parts" \
    || { echo "$dest arrived damaged" >&2; exit 1; }
  echo "  $dest"
}

say "Copying images to $HOST"
ssh "$HOST" "mkdir -p $REMOTE_DIR/images"
loads=()
for target in "${IMAGES[@]}"; do
  pkg="${target#//}"; pkg="${pkg%%:*}"; name="${target##*:}"
  tarball="bazel-bin/$pkg/$name/tarball.tar"
  [[ -f "$tarball" ]] || { echo "missing $tarball — run without --no-build" >&2; exit 1; }
  dest="$(echo "$pkg" | tr / _).tar"
  ship "$tarball" "$dest"
  loads+=("docker load -q -i images/$dest")
done

say "Loading images on $HOST"
ssh "$HOST" "cd $REMOTE_DIR && $(IFS=';'; echo "${loads[*]}")"

say "Copying compose files"
ssh "$HOST" "mkdir -p $REMOTE_DIR"
scp -q infra/docker-compose.yml infra/docker-compose.homelab.yml \
       infra/belfer-backend-fet.Dockerfile infra/upgrade-postgres.sh "$HOST:$REMOTE_DIR/"

say "Ensuring $REMOTE_DIR/.env exists"
ssh "$HOST" "cd $REMOTE_DIR && if [ ! -f .env ]; then
  umask 077
  printf 'POSTGRES_DB=delfin\nPOSTGRES_USER=delfin\nPOSTGRES_PASSWORD=%s\n' \
    \"\$(head -c 24 /dev/urandom | base64 | tr -d '/+=')\" > .env
  echo created
else
  echo kept
fi"

# The token remote FET workers present (ADR 0007). Added to an existing .env
# the same way the password was made — random, owner-only, never printed.
# The laptop fetches it into ~/.belfer/worker-token (run-worker.sh).
say "Ensuring the worker token exists"
ssh "$HOST" "cd $REMOTE_DIR && if ! grep -q '^BELFER_WORKER_TOKEN=' .env; then
  umask 077
  printf 'BELFER_WORKER_TOKEN=%s\n' \"\$(head -c 24 /dev/urandom | base64 | tr -d '/+=')\" >> .env
  echo created
else
  echo kept
fi"

say "Building the belFER backend's FET layer on $HOST"
ssh "$HOST" "cd $REMOTE_DIR && $COMPOSE build belfer-backend"

# Before anything starts on the new compose files: they name Postgres 18 on a
# volume of its own, and the data is still in 16's. The script moves it once
# (dump, restore, row counts compared) and does nothing on later deploys.
say "Moving the database to Postgres 18 if it is not there yet"
ssh "$HOST" "cd $REMOTE_DIR && bash upgrade-postgres.sh $COMPOSE"

say "Starting"
ssh "$HOST" "cd $REMOTE_DIR && $COMPOSE up -d --remove-orphans"

say "Waiting for every app"
down=0
for entry in "${APPS[@]}"; do
  app="${entry%%:*}" port="${entry##*:}"
  if ssh "$HOST" "curl -sf --retry 40 --retry-delay 3 --retry-all-errors \
       http://localhost:$port/health" >/dev/null; then
    echo "  $app on :$port ok"
  else
    echo "  $app on :$port NOT answering" >&2; down=1
  fi
done

ssh "$HOST" "cd $REMOTE_DIR && $COMPOSE ps --format 'table {{.Service}}\t{{.Status}}'"
exit $down
