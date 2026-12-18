# belFER — roadmap

Requirements live in `REQUIREMENTS.md`; the use-case and test-case IDs
referenced here live in `USE_CASES.md`.

Phases are ordered by dependency and by risk. Within a phase, subphases are
sized to be individually committable.

---

## Open work

Everything through Phase 4 is built and running, and Phase 3 is complete
except for 3.5: a twenty-five-class week is generated from the app, passes all
fifteen rules, can be read four ways, and the planner can now say what a *good*
week is rather than only a legal one. Asking for at most four teacher windows
a week took the school's 331 window-hours down to 183.

All open items, including data and rules, are listed in
[OPEN_ITEMS.md](OPEN_ITEMS.md). The product work left, in the order agreed on
2026-12-17:

| | What | Why it matters |
|---|---|---|
| ~~**E1**~~ | ~~Laptop as an extra FET worker~~ — built 2026-12-17 — [ADR 0007](decisions/0007-remote-workers-pull-seeds-into-the-race.md) | The home lab is now the planner's machine, and with ZRZU marked optional (4–5 first-or-last lessons in each fourth-year class) a run had not finished after an hour. The laptop's cores join the race when it is around. |
| **2.4** | Import an existing plan from Vulcan | The school's current week, as made in Plan lekcji Optivum, read into belFER as a plan. Optivum publishes a finished plan as HTML (one page per class, teacher and room); its XML goes the other way, from Arkusz into Optivum. Needs a sample export and a mapping of Optivum's abbreviations to our subjects and teachers. |
| ~~**7**~~ | ~~Re-plan without upheaval — UC-45~~ — built 2026-12-18, [REPLAN.md](REPLAN.md) | "Zmień plan od tej wersji" on any version in "Wersje planu": today's lessons are found in it (by id, or by what they are after a fresh import), asked to stay where they were at 95 %, and the result says what moved. No dial — RUNLOG R14 found no middle between keeping the week and a fresh one. |
| ~~**5.1**~~ | ~~Move and swap — UC-41 … UC-43~~ — built 2026-12-18, [MANUAL_EDITS.md](MANUAL_EDITS.md) | "Edytuj plan" in the class view: click or drag a lesson; every hour and swap is coloured by what it would break (PlanCheck, as for generated weeks); edits go into a copy, can be undone, and rooms can be changed. Breaking a rule warns rather than refuses. Teacher/room views and tuition are not editable yet. |
| ~~**4.5**~~ | ~~Plan list and history in the UI~~ | Done 2026-12-17: "Wersje planu" on the plan page — show an earlier plan, make it current, rename, delete (never the current one). |

Also open, and deliberately parked:

- **4.6 — week-segment view.** Segments exist only while an arkusz is being
  imported, and only one is kept, so this is more than a view. Parked
  2026-12-17 until it is clear what the planner would use it for.
- **2.3 — re-import with a diff** (UC-26). Parked 2026-12-17.

- **A student taught with a class that is not their own.** Found in the first
  real arkusz and not yet modelled: one girl attends some of her lessons with
  a different class. It is a single case and the school handles it by hand, so
  nothing is blocked — but the data model has no way to say it, which means
  the generated week quietly disagrees with the real one in that one place.
  Worth understanding before deciding whether to model it: how many lessons,
  whether it is a whole subject or particular hours, and whether it recurs
  between semesters. Ask the school before designing anything.

- **Found testing the first real import, and waiting on a backend restart:**
  - ~~*Zajęcia z wychowawcą with nobody assigned is not reported.*~~ Done
    2026-12-18: three findings now. The check
    asks whether the line's teacher differs from the wychowawca, and an
    absent teacher differs from nobody — so a class where the hour belongs to
    no one passes silently. Three cases to tell apart: taught by someone
    else, taught by no one, no wychowawca at all.
  - ~~*Tuition assignments cannot be edited.*~~ Done 2026-12-16
    (INDIVIDUAL_TUITION.md §6.5). "Obowiązki nauczyciela
    wspomagającego" came in as thirty hours of phantom tuition and had to be
    deleted in SQL. The planner should be able to do that herself, which
    means the read-only tuition page gains add, edit and delete — and a
    decision about what identifies a plan when a person creates one, since
    the import identifies them by class and ordinal and records no student.
  - ~~*The importer recreates both.*~~ Done 2026-12-18: `NAUCZ.WSPOM.`
    rows and the pseudo-subject are left out, and the preview says so.

- ~~**The `--all-days` cut-transfer contradiction.**~~ Moot: our CP-SAT
  solver was removed on 2026-11-21 (last commit `2a9a1a4`). The write-up stays
  in `SOLVER_EVALUATION.md`.
- **3.5 — infeasibility explanation.** Designed around CP-SAT's unsat core.
  FET reports failure differently, so the design needs revisiting before the
  work is worth starting. Less pressing than it was: a run that fails now
  keeps the current plan and reports FET's own complaint verbatim, which is
  usually the rule that defeated it.
- **Real home rooms.** None in the database as of 2026-11-21: the placeholders
  `testdata/seed-home-rooms.sql` assigned to the busiest teachers are gone.
  The preference works and has nothing to prefer until the school's mapping
  is entered.
- **Comparing two settings fairly.** Every plan now records the seed FET was
  rolled with, so two configurations can be run from the same dice. Nothing
  does this yet, and this week's 331-to-183 measurement changed the setting
  and the seed together.

---

## Phase 0 — Foundations and the risky spike

**0.1 Backend skeleton**
`services/belFER/backend` with Bazel targets modelled on
`services/delFIN/backend/BUILD.bazel`. Copy the full explicit `deps` list, the
`platform_transition_filegroup`, and the `oci_image` `env` block verbatim —
those are non-obvious workarounds, not boilerplate. http4s Ember server,
`/health`, HOCON config. New port (delFIN holds 8080).

**0.2 Database**
Own Postgres schema, own Flyway location, `db/belFER/migrations` plus a second
`filegroup` in `db/BUILD.bazel`. delFIN's migrations are left untouched.

**0.3 Frontend skeleton**
`services/belFER/frontend`: Vite + React + Tailwind, the `@delfin/ui` alias,
Tailwind `content` covering `libs/ui`, a new port, and a `.bazelignore` entry
for its `node_modules`.

**0.4 Test-data directory**
`services/belFER/testdata/` with its `filegroup`, already in place. Anonymised
arkusz samples land in `arkusz/`; `private/` is gitignored for real data.

**0.5 ⚠ Timefold-under-Bazel spike — do this before Phases 1 and 2**

Solve a toy timetable end to end:

- the **whole solver module** as a `java_library` beside the Scala code, with
  a plain-Java interface and DTOs as the only boundary — no Timefold type
  reaches Scala
- `rules_java` added to `MODULE.bazel` if `java_library` is not already
  resolvable, and a `scala_library` → `java_library` dependency proven
- Timefold's transitive dependencies enumerated in `MODULE.bazel`
- reflection-based domain access rather than runtime bytecode generation
- running inside the built container image, not just under `bazel run`

**Outcome: green.** Timefold 1.16.0 compiles, configures and solves under
Bazel, called from Scala across a plain-Java boundary. `rules_java` 9.3.0 had
to be added to `MODULE.bazel` — Bazel 9 no longer provides `java_library`
natively — and `DomainAccessType` lives in `api.domain.common`, not
`config.solver`. Reflection-based domain access is used rather than Timefold's
generated bytecode.

The packaged layer carries the Timefold jar, and the migrations sit inside
`belfer_lib.jar` at `db/belFER/migrations/`, which is where Flyway looks. The
image builds and loads into Docker.

**Running the container is still unverified, and the reason is architecture.**
The image is cross-built for linux/amd64 — the Proxmox deployment target —
while an Apple Silicon machine runs an arm64 Linux VM under Colima with no
binfmt or Rosetta emulation, so it cannot exec the binary. Building an arm64
variant for local use was attempted and abandoned: `rules_oci` 2.3.0 reports
"No matching manifest found … for platform linux/arm64" for
`eclipse-temurin:17-jre-jammy`, even though `docker manifest inspect` lists
linux/arm64 in that index. That is a rules_oci limitation rather than anything
about belFER, and not worth absorbing here.

Two ways to close it when it matters: enable Rosetta in Colima
(`colima start --vz-rosetta`, needs the vz VM type), or run the image on the
amd64 host at deploy time. Until then the risk this check covers — reflection-
based domain access inside a sealed image — stays open, though the same code
path is exercised under `bazel test`, which is itself a sealed sandbox.

> **Later overtaken.** The spike passed, but Timefold lost the engine
> comparison that followed (ADR 0001) and the engine is now FET (ADR 0004).
> Kept as the record of a risk that was worth retiring in week one.

**Why first:** Timefold is the one load-bearing technology choice that could
fail outright under this repo's build constraints. If it cannot be made to
work, the solver strategy changes, and that is worth discovering in week one
rather than after two phases of data modelling. Everything else in the project
is ordinary CRUD-and-UI work with known patterns in the repo.

---

## Phase 1 — Domain model and CRUD

Each subphase is a migration + repository + routes + a page.

- ✅ **1.1** School configuration and bell schedule — UC-01, UC-02, UC-03
- ✅ **1.2** Subjects, room kinds, rooms — UC-05, UC-06, UC-07
- ✅ **1.3** Teachers: subjects, home room, unavailability, limits — UC-08 … UC-11
- ✅ **1.4** Classes and wychowawca — UC-12, UC-13
- ✅ **1.5** Lesson lines, including extension hours, splits and support
  teachers — UC-16 … UC-20
- ✅ **1.6** PE units and groups — UC-21, UC-22
- ✅ **1.7** Specialisation templates — UC-14, UC-15
- ✅ **1.8** Validity windows on assignments, and the derived week segmentation
  — see REQUIREMENTS §4.1
- ✅ **1.8** Validation engine and load figures — UC-23, VAL-01 … VAL-07

> 1.5 and 1.6 carry the model decisions that everything downstream depends on
> (lesson lines; PE units). Worth reviewing against the requirements before
> moving on.

---

## Phase 2 — XML import

> **Runs after 1.6, before the rest of Phase 1.** The anonymised arkusz is
> already committed, so importing it validates the whole domain model against
> 797 real assignments at once — far faster, and far more honest, than
> hand-entering test data. If the lesson-line or PE model is wrong, this is
> where it shows, while it is still cheap to change and before the solver is
> built on top of it.

- ✅ **2.1** Parse and map the XML to the Phase 1 model
- ✅ **2.2** Import preview and unmapped-entity resolution — UC-24, UC-25
- **2.3** Re-import with a diff against current data — UC-26, UC-27

---

## Phase 3 — Solver

> **The engine is FET**, an established AGPL timetabling program, driven as a
> subprocess — see [ADR 0004](decisions/0004-generate-with-fet-verify-with-our-own-rules.md).
> It solves the whole school in one to two seconds, where our own solver
> reached twenty-five classes only with time the school does not have.
> [ADR 0001](decisions/0001-timetable-solver-engine.md) (CP-SAT over Timefold)
> and [ADR 0003](decisions/0003-plan-days-then-place-and-learn-from-what-fails.md)
> (plan the days, place one, learn from it) record how that was arrived at;
> `SOLVER_EVALUATION.md` carries the measurements and the mistakes.
>
> Our own rules did not retire with our solver. They now **verify** whatever
> FET returns, and they are needed again for 5.1, where a planner moves a
> lesson by hand and wants to be told what it breaks.
>
> [ADR 0002](decisions/0002-soft-constraints-as-weighted-penalties.md) shaped
> 3.3's weights for CP-SAT and is **superseded by**
> [ADR 0005](decisions/0005-soft-constraints-are-what-fet-will-weigh.md): FET
> takes a weight per constraint and refuses one below 100 on the rules that
> matter most, so a preference and a bound are different things and the
> interface says which is which.

- ✅ **3.1** The school's own data through the solver, via FET export and
  import — one interval and the assignments active in it (§4.1)
- ✅ **3.2** Hard constraints — fifteen rules, checked against a finished
  timetable whoever produced it, including CT-21 as the regression guard
- ✅ **3.3** Soft constraints and user-editable weights — CT-18 … CT-20,
  UC-04. Six settings on the Konfiguracja tab, split into bounds and
  preferences because FET will not weigh the first kind. Measured: 331
  window-hours to 183, at twenty minutes a run instead of eighty-five seconds
- ✅ **3.4** Start a run from the app — UC-28 … UC-31, UC-34. Started and
  polled rather than waited on; a second press joins the run already going
  rather than searching twice. UC-29 now reports real progress — "432 of
  1331 placed" — read from the log FET keeps as it searches; it is a
  high-water mark rather than a position, which is what makes a wedged run
  look wedged. UC-30 stops by asking rather than killing, so FET writes down
  where it got stuck. See ADR 0006, which also records why UC-30 cannot mean
  what it says: FET builds a week one lesson at a time, so an interrupted
  search holds a partial assignment rather than a worse timetable
- **3.5** Infeasibility explanation and run comparison — UC-32, UC-33.
  **Half of UC-32 arrived with 3.4**: a stopped run reports how far FET got
  and which lesson it could not get past, in FET's own words. What is still
  missing is the same for a run that fails on its own, and UC-33
- ✅ **3.6** Attendance cohorts for optional subjects — religia and etyka are
  attended by part of a class, and saying who lets FET see the rest as free
  rather than forcing every such lesson to the end of the day. 432 of 1331
  activities placed before, 1090 after. **Not yet correct**: FET's year-level
  gap rule does not protect that year's subgroups, so the opt-outs can still
  be given a window. See FEASIBILITY.md

> 3.5 is not polish. The school's instance is solvable — FET proves it — so
> an infeasible run means a mistake somewhere in ~500 assignment rows, and a
> bare "no solution" leaves the planner nothing to act on.

> **The week does not currently fit, and that is the project's open question
> rather than a bug in a phase.** The real school's second years carry 37–38
> occupied hours of a 40-slot week, and with no class gaps permitted that
> leaves one possible day shape. A ninth slot lays the whole week out in under
> forty minutes; eight does not, on any seed or setting tried. Everything
> measured, including what failed and why, is in **FEASIBILITY.md** — read it
> before changing anything about constraints or the exporter.

> **Measured 2026-11-01, and it changes what to try next.** With gaps limited
> to 3 a day and 3 a week, six searches on six different seeds all stop at the
> same place: five at activity 432 of 1331 and one at 350. The wall is
> therefore *not* the dice — FET's difficulty ordering is computed from the
> data, and every seed meets the same lesson. Racing seeds buys nothing on an
> instance like this, which is exactly the case the diagnosis exists to
> identify. The lever here is the constraint: 4 gaps a week has produced a
> plan before, 3 has not.

---

## Phase 4 — Plan views

- ✅ **4.1** Per class, including split rendering — UC-35, UC-39
- ✅ **4.2** Per teacher — UC-36
- ✅ **4.3** Per room — UC-37
- ✅ **4.4** Whole-school grid — UC-38
- ✅ **4.5** PE rendering, plan list and history — UC-40
- **4.6** *(parked)* Week-segment view: where the active assignment set changes, so the
  planner can choose an interval and see where a plan would have to change

---

## Phase 5 — Manual editing safety net

- ✅ **5.1** Move and swap with live validation — UC-41, UC-42, UC-43 (class view; [MANUAL_EDITS.md](MANUAL_EDITS.md))

---

## — MVP ends here —

At this point the tool can import the principal's arkusz, let the data be
corrected, generate a plan, show it four ways, and let it be nudged by hand.

---

## Phase 6 and beyond

- **6** PDF output — UC-44
- **7** Mid-year patching: lock lessons, re-solve the rest, minimise
  disruption — UC-45
- **8** Librus export — UC-46, subject to whether Librus supports import
- **9** Year rollover — UC-47; difficult subjects in the morning; permissions
  and read-only access — UC-48; multi-school

---

## Sequencing notes

- **0.5 gated everything, and is settled.** The risk it covered — a
  load-bearing engine that might not build here — was retired before any data
  modelling, which is exactly what it was for, even though the engine then
  changed twice.
- **Phase 2 runs early**, straight after 1.6, for the reason given above: it is
  the cheapest way to find out whether the domain model survives contact with
  real data. 1.7 and 1.8 follow it.
- **1.8 is the first checkpoint worth showing the school.** Before it the UI is
  data entry and only its shape can be judged; from 1.8 the app starts telling
  the planner something they did not already know. Phase 4 is the first point
  at which an actual timetable can be looked at.
- **Phase 3 needed realistic data**, and got it. The instance is solvable, so the
  open question is not *whether* a plan exists but how long it takes to find
  one and whether the default weights produce a plan the planner actually
  likes. Toy fixtures verify the constraints; only a real year's worth of
  assignments will settle runtime and weighting. Getting one real dataset into
  `testdata/` early is worth more than any amount of synthetic testing.
- **The rules are Scala, not Java.** The Java planning domain went with
  Timefold. `CT-*` are Scala tests against `PlanCheck`, which is where they
  belong: the checker is now an independent verifier of someone else's
  output, so it is the cheapest and most valuable code in the project. Keep
  the tests close to it.
