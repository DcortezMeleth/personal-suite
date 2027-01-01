---
name: run-app
description: Launch and drive an app of the suite (delFIN, belFER, cHART, …) locally — Postgres + Scala/http4s backend (Bazel) + Vite frontend — and smoke-test it in the browser. Use when asked to run, start, or screenshot an app, or to verify a change against the running app rather than only tests.
---

# Running an app locally

Every app is started the same way; what differs is its name and its port
slot (docs/CONVENTIONS.md). Per-app notes are at the end.

| App | Slot | Backend | Frontend (open this) | Env prefix |
|---|---|---|---|---|
| delFIN | 0 | 8080 | http://localhost:3000 | `DELFIN_` |
| belFER | 1 | 8081 | http://localhost:3001 | `BELFER_` |
| cHART | 2 | 8082 | http://localhost:3002 | `CHART_` |

Three processes: **Postgres** (shared, native), **backend** (`bazel run`),
**frontend** (Vite dev server). The frontend proxies `/api` and `/health` to
its backend, so open **only** the frontend's address. Two apps can run at once.

Docker Compose is *not* the local dev path: it is how the home lab runs, its
images are linux/amd64, and colima is often not running.

> **Check the port is really yours before believing a blank page.** Other
> containers on this machine have squatted on frontend ports (`ytzero` sat on
> 3001 for weeks until it moved to 3010). Vite runs with `--strictPort`, so
> if it started, the port is yours; `lsof -nP -iTCP -sTCP:LISTEN | grep 30`
> and `docker ps` settle it otherwise.

## 1. Postgres

A launchd agent (`homebrew.mxcl.postgresql@14`), normally already up. Every
app has its own schema in the `delfin` database; Flyway creates it on first
start, so there is no setup step.

```bash
psql -h localhost -U delfin -d delfin -c '\dn'
```

If it does not connect: `/usr/local/bin/brew services start postgresql@14`.

The laptop runs **PostgreSQL 14**, the home lab **18**. A migration using a
15+ feature fails here and not there.

## 2. Backend

`<PREFIX>_DATABASE_PASSWORD` has no default, on purpose: the JVM stops at
startup rather than try an empty password. The value is in `infra/.env` as
`POSTGRES_PASSWORD`; never print it.

```bash
APP=belFER PREFIX=BELFER    # or delFIN DELFIN, cHART CHART
set -a && . infra/.env && set +a && export ${PREFIX}_DATABASE_PASSWORD="$POSTGRES_PASSWORD" && \
  bazel run //services/$APP/backend:server > /tmp/$APP-backend.log 2>&1 &
```

It never exits on its own. A cold Bazel analysis takes a couple of minutes,
a warm one seconds. Wait for readiness rather than sleeping:

```bash
PORT=8081   # the app's backend port
until curl -sf http://localhost:$PORT/health >/dev/null 2>&1 \
   || grep -qE 'Exception|error:|BUILD FAILED' /tmp/$APP-backend.log; do sleep 2; done
```

Ready looks like:

```
INFO  o.f.core.internal.command.DbValidate - Successfully validated N migrations
INFO  o.h.e.s.EmberServerBuilderCompanionPlatform - Ember-Server service bound to address: [::]:8081
```

`/health` is at the root and answers `{"status":"ok","service":"<APP>"}`;
everything else is under `/api` (libs/server). `GET /api/health` 404s.

A request that fails outside a route comes back as `{"error": "…"}` and is
logged under `<app>.api` — never as an empty 500. If you see one, it is a bug
in libs/server.

## 3. Frontend

`pnpm` is not on PATH. Node 24 is under nvm. Run Vite directly:

```bash
export PATH="$HOME/.nvm/versions/node/v24.24.0/bin:$PATH"
cd services/$APP/frontend && ./node_modules/.bin/vite --strictPort > /tmp/$APP-vite.log 2>&1 &
```

If `node_modules` is missing, or a dependency changed, run
`npx --yes pnpm@11 install --frozen-lockfile` from the repo root first. A Vite
server started before a lockfile change can serve a blank page: restart it.

## 4. Drive it in the browser

Use the `claude-in-chrome` tools against the frontend's address. For a quick
look without them, headless Chrome works:

```bash
"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless=new --disable-gpu \
  --window-size=1400,900 --virtual-time-budget=8000 --screenshot=/tmp/shot.png http://localhost:3000/
```

**A click issued immediately after `navigate` gets dropped**: React has not
hydrated yet. Screenshot first, and re-click if nothing changed; an ignored
click looks exactly like a broken button.

Call `read_console_messages` with `onlyErrors: true` *before* the page load
you want logs for; tracking starts at the first call.

Every app has the same sidebar; its foot links to the other apps' dev servers
in the same checkout (3000 + slot; 3100 + slot in the issue worker's), so the
switch is only live if that app's Vite is running too.

## 5. Teardown

Stop the background backend and Vite. Leave Postgres running: it is a system
service, not part of an app's lifecycle.

---

## delFIN notes

- **The dashboard defaults to the current month, which is usually empty.**
  The laptop's data sits in 2026-05/06, so `0,00 zł` and a "No transactions"
  banner are not a failure. Click **All Time** before judging a screenshot.
- **Recharts animates on mount**: the category pie starts as a thin line and
  grows, usually in ~2 s, sometimes 5 s+. Re-screenshot before calling a chart
  empty; only call it broken if still flat after ~10 s.
- Smoke endpoints: `/api/accounts`, `/api/portfolio/summary`,
  `/api/spending/summary?from=2026-01-01&to=2026-12-31`.
- Worth clicking through: Dashboard (All Time), Transactions (category
  dropdowns, tag filters), Portfolio.

## belFER notes

- **The interface is Polish.** With an empty database the school page offers
  **Utwórz szkołę**; one click gives a school with defaults.
- **Real school data is private**: it stays in
  `services/belFER/testdata/private/` (gitignored). Screenshots and notes may
  name classes and subjects, never people.
- **FET runs in a container** (`belfer.fet.command` defaults to
  `docker run … belfer-fet:local`), so generating needs colima up and the
  image built: `docker build -t belfer-fet:local services/belFER/fet`.
- **Size colima before expecting speed from generation.** It defaults to
  2 CPUs and 2 GiB. `colima stop && colima start --cpu 8 --memory 8`, then
  `BELFER_FET_WORKERS=6`. The resize restarts the VM and every container.
- **Do not poll a full generation.** Check the mechanism with a short run
  and hand the long one back to the user.
- Inspect stored data:
  `psql -h localhost -U delfin -d delfin -c 'SELECT * FROM belfer.school;'`
- The backend image is layered once more for the home lab, to put `fet-cl`
  inside it: `bazel run //services/belFER/backend:server_image_load`, then
  `docker compose build belfer-backend` (infra/).

## cHART notes

- **The interface is Polish.** A skeleton so far: Pulpit says hello and shows
  when the database was set up, which it reads from the backend; Ustawienia
  shows the Garmin connection; Kalendarz, Aktywności and Plan are empty on
  purpose.
- **Opening Ustawienia calls Garmin when there is a key**, and sourcing
  `infra/.env` exports the owner's. The issue worker must never call the real
  Garmin: after sourcing, `export CHART_GARMIN_API_KEY=` (not connected), or an
  invented key with `CHART_GARMIN_BASE_URL` pointing at a fake on localhost.
- Smoke endpoint: `/api/status`. It reads the database, `/health` does not.
- **Never screenshot real health data**, not even to keep on the laptop
  (services/cHART/docs/README.md). Screenshot cHART only while its database
  holds no health data or only invented data. The worker's `delfin_agent` is a
  copy of the owner's database, so check what schema `chart` holds first.
