# 0001 — One skeleton for every app, shared rather than copied

**Status:** Accepted (2026-12-29). Steps 1–7 done the same day; the home lab
runs them once redeployed.

## Context

belFER was started on 2026-10-01 by copying delFIN: 22 files and about 665
lines of build files, server skeleton, frontend shell and configuration. A new
app today touches about twenty places across the repo: its own backend and
frontend skeletons, `db/`, `infra/nginx/`, both compose files, the deploy
script, a run skill and, outside the repo, the Caddy reverse proxy.

What the copy cost was not the afternoon of copying. It was the bugs that came
with it, each found later and in only one app:

- both apps read the same `DATABASE_*` variables (`c5396a9`);
- delFIN's nginx stripped `/api` and every call 404'd (`0769ba9`);
- the backends swapped addresses on restart and nginx called the wrong one
  (`72b37f5`);
- an exception reached the browser as an empty 500 and left no log, and
  logback defaulted to DEBUG (REVIEW_2026-11-21 A3, A14): **fixed in belFER
  only; delFIN still has both**;
- nginx's 1 MB default refused uploads; `/health` needed proxying separately;
- the JS packages were never linked into Bazel (`npm_link_all_packages`).

The copies have since drifted: two API clients, two nginx configurations of
different shapes, migrations in two layouts, an arm64 image for one app only.
A third app copied from either would inherit that app's gaps, and a template
written beside them would become a third copy, drifting from both.

## Decision

**The parts every app has are written once, in shared code, and both
existing apps run on them before a new app is started.** What remains in an
app is what is actually its own: its routes, its domain, its pages.

| Shared piece | Where | Replaces, per app |
|---|---|---|
| Server library: config by app key, Postgres transactor and Flyway on the app's schema, `/health`, the JSON error handler, logging | `libs/server` (Scala) | `Main`'s set-up, `Database`, `HealthRoutes`, `ApiError`'s generic half, `logback.xml` |
| `scala_service` macro: library, server, linux/amd64 image, load target, tests, with the compile dependency list and the two image workarounds | `tools/bazel` | 137–178 lines of `backend/BUILD.bazel` |
| `web_app` macro: type-check, Vite build, nginx images for amd64 and arm64 | `tools/bazel` | 120–155 lines of `frontend/BUILD.bazel` |
| One nginx template: backend address, upload limit and timeouts as settings | `infra/nginx` | `default.conf` / `belfer.conf.template` |
| API client and the side navigation shell | `libs/ui` | `api/client.ts`, delFIN's top bar |

Conventions that cannot be code (names, port slots, schema and env prefix,
docs layout) are in [CONVENTIONS.md](../CONVENTIONS.md).

The new-app scaffold comes **after** this, and generates only what is left:
an app's name, slot, first route, first migration and first page, plus its
lines in compose and the deploy script. It is a script, run by a `new-app` skill: the
script writes the same files every time, and the skill does what a script
cannot (the Caddy name on the home lab, the first docs written together).

## Plan

Each step is a commit (or a few), builds green, keeps both apps working, and is
verified against the running apps; the home lab is redeployed at the end.

1. **`libs/server`**, with belFER moved onto it. User-facing messages in
   the error handler come from the app, because belFER answers in Polish and
   delFIN in English.
2. **delFIN onto `libs/server`**: it gains the error handler and logging;
   env vars become `DELFIN_*`; migrations move to `db/delFIN/` (safe: Flyway
   identifies a migration by version, file name and checksum, not path).
3. **`scala_service` and `web_app` macros**; both apps' BUILD files shrink to
   a call each plus what is genuinely theirs (belFER's `solve` and `worker`).
4. **One nginx template**; delFIN gains an arm64 image.
5. **Compose and deploy**: delFIN's services renamed to `delfin-backend` /
   `delfin-frontend`; the deploy script's image list and health ports derived
   from one list.
6. **Frontend**: one API client in `libs/ui`; delFIN moves to `SideNav`,
   which gains an app switcher listing every app of the suite from one list
   in `libs/ui`. Microfrontends were considered and rejected: they solve
   separate teams deploying separately into a shared shell, at the price of
   a shell that fails for everyone, React negotiated at runtime and young
   federation tooling. With one developer, one repo and one deploy, the
   shared component gives the same "one product" feel, and the apps stay
   independent on their own hostnames.
7. **Docs and skills**: delFIN's `PRD.md` moves to `services/delFIN/docs/`;
   `run-delfin` and `run-belfer` become one `run-app` skill with per-app
   notes.

## Consequences

- A change to the skeleton (a logging fix, a new dependency, an image
  workaround) is made once and reaches every app, instead of being found again
  in each.
- An app can no longer quietly differ in its plumbing. Where one genuinely
  needs to (belFER's FET layer, its 300 s proxy timeouts), the difference is a
  parameter, visible at the call site.
- Shared code is a coupling: a change to `libs/server` rebuilds and retests
  every app. With one developer and one deploy for the whole suite, that is
  the behaviour wanted, not a cost.
