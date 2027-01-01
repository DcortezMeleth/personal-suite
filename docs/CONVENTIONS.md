# Suite conventions

How the apps in this monorepo are named, numbered and laid out, so that a new
one is the next row of a table rather than a fresh set of choices. Each rule
here was learned from delFIN and belFER disagreeing, or from one of them
breaking when the other was copied (see
[decisions/0001](decisions/0001-one-skeleton-shared-not-copied.md)).

Where an existing app does not follow a rule yet, the table says so; moving it
is part of 0001's plan.

---

## Names

**An app's name is a Polish word with its purpose hidden in it, written
lowercase-then-UPPERCASE so the hint shows.** Ideally an animal.

| App | Word | What it hides |
|---|---|---|
| delFIN | *delfin*, dolphin | **FIN**ance |
| belFER | *bełfer*, colloquial for a teacher | it plans a school's week |
| cHART | *chart*, greyhound, the fastest running dog | **HART**, grit (*hart ducha*); in English, a chart: it follows training and health |

A good one reads as an ordinary word, is pronounceable in both languages, and
makes its purpose obvious only once you have seen the capitals.

Derived names, from the app name `appNAME`:

| What | Rule | delFIN | belFER | cHART |
|---|---|---|---|---|
| Directory | `services/<appNAME>/` | `services/delFIN/` | `services/belFER/` | `services/cHART/` |
| Lowercase key | `<appname>` | `delfin` | `belfer` | `chart` |
| Config root (HOCON) | `<appname> { … }` | `delfin` | `belfer` | `chart` |
| Env var prefix | `<APPNAME>_` | `DELFIN_` | `BELFER_` | `CHART_` |
| Postgres schema | `<appname>` | `delfin` | `belfer` | `chart` |
| Migrations | `db/<appNAME>/migrations/` | `db/delFIN/migrations/` | `db/belFER/migrations/` | `db/cHART/migrations/` |
| Scala package | a short lowercase syllable | `fin` | `bel` | `hart` |
| Compose services | `<appname>-backend`, `<appname>-frontend` | `delfin-backend`, `delfin-frontend` | `belfer-backend`, `belfer-frontend` | `chart-backend`, `chart-frontend` |
| Images | `<appname>-backend:local`, `<appname>-frontend:local[-arm64]` | `delfin-…` | `belfer-…` | `chart-…` |
| npm package | `@<appname>/app` | `@delfin/app` | `@belfer/app` | `@chart/app` |
| Home-lab hostname | a Polish word for what it is for, or the app's own key; `.lab.piernik.dev` | `finanse.` | `plan.` | `chart.` |
| Run skill | a row and notes in `run-app` | ✓ | ✓ | ✓ |

The prefix on env vars is not cosmetic: before belFER had one, both apps read
`DATABASE_URL`, and pointing one at another database would have moved both.

The backend gets all of this from its name: `AppName("belFER")` in
`libs/server` derives the config root, schema and migration location.

---

## Ports and addresses

**Every app has a slot number, and every port and address follows from it.**
Slots 0–9 are free of everything else on the laptop and the home lab.

| Slot | App | Dev frontend | Dev backend | Home-lab published | Backend address (compose) |
|---|---|---|---|---|---|
| 0 | delFIN | 3000 | 8080 | 9300 | 172.30.10.10 |
| 1 | belFER | 3001 | 8081 | 9301 | 172.30.10.11 |
| 2 | cHART | 3002 | 8082 | 9302 | 172.30.10.12 |
| *n* | next | 3000+*n* | 8080+*n* | 9300+*n* | 172.30.10.(10+*n*) |

**The issue worker's checkout runs every app 100 higher** (delFIN 3100/8180,
belFER 3101/8181, cHART 3102/8182;
[decisions/0002](decisions/0002-agents-take-work-from-github-issues.md)), so it can
smoke-test beside the owner's apps. The backend reads
`<APPNAME>_SERVER_PORT`; Vite reads `<APPNAME>_DEV_PORT` for itself and the
same `<APPNAME>_SERVER_PORT` for its proxy.

Taken outside the slots, so not to be used: 5432 (Postgres), 3010 (`ytzero`,
colima on the laptop), 18000 and 18080 (`git-proxy`, colima on the laptop).

The backend addresses are fixed because each nginx resolves its backend once,
at start-up; on 2026-12-15 a restart swapped them and delFIN's nginx called
belFER.

---

## Data

- **One Postgres instance, one schema per app** (`<appname>`), each with its
  own Flyway history. Flyway creates the schema on first start. A dedicated
  database is a configuration change, not a code change.
- **Migrations live in `db/<appNAME>/migrations/`**, versioned `V<n>__<what>.sql`.
- The nightly home-lab backup dumps the whole database, so a new schema is in
  it from its first night with nothing to add.

---

## Checks

The same checks run on the laptop and in CI (`.github/workflows/ci.yml`, on
every pull request and on `main`):

- **`bazel test //...`**: every backend and frontend test, the TypeScript type-checks,
  the Vite builds and the images. A new app is covered as soon as it has its
  Bazel targets.
- **`python3 tools/agent/guard_test.py`**: the issue worker's guard.

Tests never read real data: belFER's `testdata/private/` is outside the
build, and no test needs Postgres or the home lab.

CI rebuilds and retests only what a change touches: Bazel's disk cache,
saved by runs on `main`, carries every unchanged result over. A pull
request that changes only documentation (Markdown, `docs/` folders,
`.claude/`) runs no checks.

One check is run on demand, and is not part of `bazel test //...`:

- **`services/belFER/fet/check-sample.sh`**: belFER's anonymised sample sheet
  through the real FET engine, for a minute. belFER's tests use a stand-in for
  FET, so run this after changing its exporter or its FET version
  (`services/belFER/docs/RUNLOG.md`, "Checking the export against FET").
  Needs docker.

---

## Docs

Each app keeps its own in `services/<appNAME>/docs/`. **Requirements, use
cases and a roadmap are written before code** (the owner asks for them).

Suggested split, the one belFER grew into, for a new app to start from:

| File | Holds |
|---|---|
| `REQUIREMENTS.md` | what it must do, constraints, non-goals |
| `USE_CASES.md` | who does what, step by step |
| `ROADMAP.md` | phases, what is built, what is next |
| `OPEN_ITEMS.md` | everything open, in one list |
| `decisions/` | the app's own ADRs |

A small app may keep these in one document, as delFIN's `services/delFIN/docs/PRD.md` does; split
when one file stops being readable top to bottom.

### Decisions (ADRs) — two levels

- **Suite-level, `docs/decisions/`**: anything that spans apps, meaning the build,
  the infrastructure, the shared libraries and these conventions.
- **App-level, `services/<appNAME>/docs/decisions/`**: the app's own domain
  and design (belFER's 0001–0007 on the solver are the model).

Rule of thumb: if changing the decision would touch more than one app, it is
suite-level. Each log numbers on its own from 0001.

---

## Interface

- **Navigation down the side** (`SideNav` from `libs/ui`) in every app.
  belFER's grew to eleven pages and outgrew a top bar; one layout everywhere
  means one component to improve. Its foot links to the suite's other
  apps, from `SUITE_APPS` in `libs/ui/src/suite.ts`: a new app adds its
  line there (name, slot, hostname).
- **One API client**: `api` / `request` from `libs/ui`. A failure throws an
  `ApiError` carrying the backend's own `{"error": …}` message.
- **Language per app**, set in `index.html`'s `lang` and used throughout:
  belFER is Polish because the planner is, cHART because the owner chose it;
  delFIN is English.
- **No native dialogs**: confirmations use `ConfirmDialog`, never
  `window.confirm`/`alert`/`prompt`.
