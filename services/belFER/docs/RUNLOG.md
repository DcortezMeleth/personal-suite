# belFER — run log

The record of every significant generation run: what went in, what came out,
whether it was better than before, what changed in the app or the data
between runs, and what is in the way next.

It exists because the runs before it were not kept. On 2026-10-29 the school's
week completed in about a minute. By 2026-11-01 it stalled at 432 lessons. Nobody
can now say exactly what changed in between, because neither the files nor the
settings were saved.

---

## How to record a run

- **One entry per significant run**, appended at the bottom, plus one row in
  the summary table. Not every run belongs here, only ones that answer a
  question or set a new best or worst.
- **The file goes in `testdata/private/runs/<run id>/`.** That means
  `school.fet` exactly as sent to FET, and FET's `out/` directory when it is
  worth keeping. That directory is **gitignored and must stay so**: the file
  and FET's logs carry real staff names. This log names classes and subjects,
  never people.
- **The first run keeps the whole file. Later runs record what changed**:
  settings, data, exporter. Keep the whole file anyway when it is cheap to do
  so (about 2 MB).
- **Every entry states:** rules version, app commit, what changed since the
  previous run, input size and hash, settings, result, verdict, and the next
  blocker.

### Producing and running a file by hand

```sh
# write the school out as FET sees it, without solving
set -a && . infra/.env && set +a && export BELFER_DATABASE_PASSWORD="$POSTGRES_PASSWORD"
bazel run //services/belFER/backend:solve -- <schoolId> --fet=$PWD/services/belFER/testdata/private/runs/<id>/school.fet

# run FET on it (add --timelimitseconds=N for a bounded check)
docker run --rm -v <run dir>:/data belfer-fet:local --inputfile=/data/school.fet --outputdir=/data/out
```

How far it got is in `out/logs/max_placed_activities.txt`, and where it stuck
is in `out/logs/difficult_activities.txt`.

### Checking the export against FET

No test runs FET, so this is how to find out, without a generation, that FET
still takes the file the app writes:

```sh
services/belFER/fet/check-sample.sh              # 60 s of search
services/belFER/fet/check-sample.sh --limit=15   # a quicker look
```

Run it after changing the exporter and after moving to a newer FET. It needs
docker (it starts colima if that is stopped) and builds the FET image first.
It needs no database and no real data: the school is the anonymised sample
sheet (`testdata/arkusz/full-semester.xml`, first semester), with the room
counts from REQUIREMENTS §2 and the limits of R11 added, because a sheet has
neither.

It says whether the file loaded, how many activities FET placed and when it
got that far, and what FET said or was stuck on. If FET skipped part of the
file and then refused the rest, it gives both. A FET that crashes or hangs
fails the check, but the file still counts as loaded if the search had begun;
if it had not, that is "not known".

| It fails (exit 1) when | It passes when |
|---|---|
| FET cannot read the file | every activity was placed |
| FET skipped part of it: an element it does not know, or activities missing | time ran out while FET was still placing |
| FET calls the timetable impossible | |
| FET placed nothing, crashed, or did not start | |
| FET had to be killed, or ended with an error, even if its logs look good | |

The seed is fixed (`--seed=` changes it), so the same code asks FET the same
question. How far it gets in the time still depends on the machine. On failure
the `.fet` file and FET's output stay in `~/.belfer/fet/check-…`; `--keep`
keeps them always.

It covers what the sample and those settings put in the file. Rules that are
written only when a planner asks for them are not in it: home rooms, other
preferences, unavailable hours, attendance, mixed pupils, a re-plan's base.

### Reading a result (from FEASIBILITY.md, learned the hard way)

- **Only a completed run is a result.** "Placed N" is comparable between two
  runs **only when the input is the same file**: a bigger instance explores
  more slowly, so a lower count is not a worse instance.
- **A 15-second check is a check, not a run.** It shows that the file loads
  and where the search gets stuck early. It says nothing about whether the
  week can be finished.
- **Check one case by hand** before believing an aggregate.

---

## Summary

| Run | Date | Lessons | What was different | Result | Better? |
|---|---|---|---|---|---|
| H1 | 2026-10-22 | 1131 | no rooms; no tuition | **complete**, 2 s | — |
| H2 | 2026-10-29 | 1191 | + rooms | **complete**, ~65 s | — |
| H3 | 2026-11-01 | 1331 | + tuition data (probably: same count as today); teacher gaps ≤3/day, ≤3/week | stuck at 432 (5 seeds), 350 (1 seed); 15 h | worse |
| H4 | 2026-11-01 | 1331 | religia/etyka "begins the day" instead of "ends" | 1089, not complete | — |
| H5 | 2026-11-01 → 11-21 | 1331 | attendance groups, made-up numbers | best 1115, never complete | — |
| H6 | ≤ 2026-11-21 | 1331 | H5 + a ninth slot | **complete**, < 40 min; 16–18 groups with a window | not legal |
| R1 | 2026-11-21 | 1331 | data fixes (PE rooms, shortest day off) | 15 s check: stuck at 433 | same as H3 |
| R2 | 2026-11-21 | 1128 | R1 without individual tuition | 15 s check: stuck at 323 | no |
| R3 | 2026-11-21 | 1331 | R1's file on FET 7.12.1 instead of 6.8.5 | stuck at 433 in 2 s (6.8.5: 34 s) | same wall, reached faster |
| R4 | 2026-11-21 | 1331 | religia/etyka "first or last" (FET 7); G10 fix | **complete**, 46 s and 47 s, 2 of 2 seeds | **yes — first complete 8-slot week since 10-29** |
| R5 | 2026-11-21 | 1331 | + S4's whole-class link, S5's pairs | **complete**, 52 s and 63 s, 2 of 2 seeds; 16 of 17 rules | **yes — only teacher run length left** |
| R6 | 2026-11-21 | 1331 | teacher free periods ≤1 a day (was 2) | **complete**, 60 s and 37 s, 2 of 2 seeds; **17 of 17 rules** | **yes — first week that keeps every checked rule** |
| R7 | 2026-11-21 | 1331 | + teacher free periods ≤3 a week (was 4) | **complete**, 86 s and 75 s, 2 of 2 seeds; 17 of 17 rules | **yes — avg 2.4 free periods a week** |
| R8 | 2026-11-21 | 1331 | + class days: longest − shortest ≤ 2 (by script) | **complete**, 198 s and 253 s, 2 of 2 seeds; 17 of 17 rules; 0 of 25 classes over | **yes — not yet in the app** |
| R9 | 2026-11-21 | 1331 | R7 + class days ≤ 3 (by script), the planner's limit | **complete**, 132 s and 105 s, 2 of 2 seeds; 17 of 17 rules; 0 classes over | baseline for R10 |
| R10 | 2026-11-21 | 1331 | R9 + teacher free periods ≤2 a week (was 3) | **complete**, 144 s and 183 s, 2 of 2 seeds; 17 of 17 rules; 0 classes over | **yes — avg 1.6–1.7 free periods a week** |
| R11 | 2026-11-21 | 1331 | R10, written by the app itself (setting `max_class_day_spread` = 3) | **complete**, 135 s and 181 s; **18 of 18** rules, R17 new; the same weeks as R10 | **confirms the app** |
| R12 | 2026-11-22 | 1331 | the app's own Generate path after the review fixes (RULES 1.4 checker, V19–V20, error handling, importer) | **complete**, 139 s, 4 seeds raced; **19 of 19**; saved as the current plan | **nothing broken** |
| R13 | 2026-11-22 | 1331 | individual pupils known to FET: each a student set of their own, on-site (none has a kind yet); tuition may use classrooms; free periods counted | **complete**, 220 s; **23 of 23**, incl. R18 and R19 | **yes — no pupil double-booked or waiting** |
| R14 | 2026-12-18 | 1331 | re-plan spike: the current plan as base, one teacher unavailable for two hours they taught (2 lessons must move), "stay where you were" at weights 40–99.9, plus same-day-any-hour | **95–97 % complete in 16–39 s, 5–9 lessons moved**; ≥98 % and ≤80 % mostly never finish; fresh moves ~1250 | **re-plan = one strong weight; no middle setting** |
| R15 | 2026-12-18 | 1309 | home lab, live app: a fresh week with the 4th years' ZRZU compulsory, then ZRZU optional again and a re-plan from that week (22 lessons gain "first or last of the day", 19 of them sit mid-day) | fresh **complete**, 508 s, 23 of 23; re-plan **stuck at 909** for 15 of 22 min, stopped | **re-plan does not get past the edge-of-day rule** |
| R16 | 2026-12-29 | 1331 | engine only: FET 7.14.2 instead of 7.12.1, the laptop's school, one file | 15 s check, side by side: 1052 vs 1044 placed; both load it without a warning | **nothing broken; complete run still to do** |

---

## History before this log (reconstructed)

From the decision records, FEASIBILITY.md and commit messages. **No files or
full settings survive**: anything not stated in those sources is unknown, and
is marked so.

- **H1 — 2026-10-22** (ADR 0004)
  - 25 classes, 1131 activities, complete in 2 seconds.
  - The export had days, hours, subjects, teachers, student sets and
    activities. It had **no rooms**, and no individual tuition.
  - Teacher limits: unknown.
- **H2 — 2026-10-29** (ADR 0004, postscript)
  - 1191 activities, complete in 64–68 s; the same file without rooms took
    4–5 s.
  - Rooms were added (1146 room constraints).
  - "The school's data has no individual plans at all right now."
  - Religia and etyka were exported as "ends the day". Whether the subjects
    were flagged optional in the data at that point is unknown.
- **H3 — 2026-11-01** (ADR 0006, ROADMAP)
  - 1331 activities. Teacher gaps at most 3 a day and 3 a week.
  - Stuck at 432 within 3 seconds; five seeds stopped at 432 and one at 350.
    An overnight run made no progress in 15 hours.
  - Removing the gap limits left it at 432.
  - "4 gaps a week has produced a plan before, 3 has not." Which plan, and on
    what data, is unknown.
- **H4 — 2026-11-01** (ADR 0006), two minutes per variant:

  | Religia/etyka rule | Placed |
  |---|---|
  | All "ends the day" | 432 |
  | All "begins the day" | 1089 |
  | Mixed per activity | 432–1079 |
  | Rule removed | 1052–1127 |

- **H5 — 2026-11-01 → 11-21** (commit 5a79896, FEASIBILITY)
  - Attendance groups with made-up numbers (82/10/8), deleted afterwards: 1090.
  - The best ever on 8 slots is 1115, never complete, on any seed, encoding or
    setting.
  - Removing the class no-gaps rule completes the week, with 252 class
    gap-hours.
- **H6 — before 2026-11-21** (FEASIBILITY)
  - Ninth slot: complete on both seeds in under 40 minutes.
  - **Not legal**: 16–18 of the 46 attendance groups get a one-hour window.
  - Probably 9 lessons a day were allowed too. The exporter writes the class
    cap as "slots per day", and FEASIBILITY counts the capacity as 45. How the
    ninth slot was introduced was not recorded.
  - The ninth slot was ruled out on 2026-11-21.

**The open question H1–H3 leave:** the same school completed in about a minute
on 2026-10-29 and has never completed on 8 slots since. R2 below rules out
individual tuition as the sole cause.

---

## R1 — 2026-11-21-baseline

The first run recorded under this log. Today's data after the fixes below.

- **Rules:** RULES.md 1.0 · **App:** `e28a4e1`
- **Changed since the last run (data):**

  | What | Before | After |
  |---|---|---|
  | Wychowanie fizyczne room requirement | none, soft | Sala gimnastyczna, **hard** |
  | 14 PE cross-class units, room type | none | Sala gimnastyczna |
  | "Pracownia chemiczna" room type | existed (no rooms, subjects or units) | deleted |
  | Shortest class day (`min_class_hours_daily`) | 4, hard | off |

  The PE fix closes RULES G6. Before it, FET put PE groups in classrooms.
  Clearing the shortest day closes G8.
- **Input:** `school.fet`, sha256 `59f85f4f692bb382…`, **1331 activities**:

  | Part | Activities |
  |---|---|
  | Class lesson blocks | 942 (922 single, 20 double) |
  | Cross-class occupancy | 45 |
  | Cross-class group lessons | 141 (138 PE in PE spaces, 3 PE as tuition) |
  | Individual tuition | 203 |

- **Constraints written:**

  | Constraint | Count |
  |---|---|
  | `ActivityPreferredRooms` | 1286 |
  | `MinDaysBetweenActivities` | 275 |
  | `ActivitiesSameStartingTime` | 45 |
  | `ActivityEndsStudentsDay` | 26 |
  | `StudentsSetMaxGapsPerDay` | 25 |
  | `StudentsSetMaxHoursDaily` | 25 |
  | `TeacherNotAvailableTimes` | 6 |
  | `TeachersMaxGapsPerDay` | 1 |
  | `TeachersMaxGapsPerWeek` | 1 |
  | `TeachersMaxHoursDaily` | 1 |

- **Settings:**
  - 5 × 8.
  - Teacher windows: at most 1 in a row, 2 a day, 4 a week.
  - Teacher defaults: 5 days, 8 lessons.
  - Preferences: all off.
  - Attendance: **none entered**, so all 26 religia/etyka activities fall back
    to "ends the day".
- **Teacher data is thinner than REQUIREMENTS expects.** 6 of 77 teachers have
  unavailable hours, and none works fewer than 5 days. REQUIREMENTS expects
  about 15 of each. Until it is entered, these runs are *easier* than the real
  school.
- **Result:** 15-second check only. **433 of 1331**, stuck early.
  - FET's chain starts with the PE unit 2A + 2H and fails on a maths lesson
    of 1H.
- **Verdict:** the same wall as H3 (432), even with PE now confined to six
  spaces.
- **Next blocker:** the "ends the day" fallback. See R2's chain, and RULES G1.

## R2 — 2026-11-21-no-tuition

Tests the lead that individual tuition, absent on 10-29 and present since, is
what stalls the week.

- **Rules:** 1.0 · **App:** `e28a4e1`
- **Changed:** R1's file with the 203 individual-tuition activities and their
  203 room constraints removed, by a throwaway script. One
  `MinDaysBetweenActivities` was trimmed rather than dropped, because of the
  exporter bug G10 (below).
- **Input:** 1128 activities, sha256 `40ef94e405ab4a66…`
- **Result:** 15-second check. **323 of 1128**, reached in the first second;
  nothing after.
  - FET's chain **starts with the 7-class etyka block (1A, 1C–1H)**, then the
    PE units, and fails on a maths lesson of 2H.
- **Verdict:** **individual tuition is not, on its own, what stalls the
  week.** The count is not comparable with R1, which had a different input.
- **Next blocker:** the 7-class etyka block under "last only". It has to end
  the day of seven classes at the same hour. That is G1. Implementing the
  confirmed default (assume all three attendance groups, which gives first or
  last) is the next run.

### Found while preparing R1–R2

- **G10 — exporter off-by-one.** The first individual-tuition lesson (a
  rewalidacja hour) reuses the group number of the last cross-class unit (4F's
  PE). FET is therefore told to keep it on a different day from 4F's PE. Minor,
  but wrong. Fix: allocate the tuition group the same way as every other.
- **FET warns about our no-gaps rule.** On every load it says that
  `StudentsSetMaxGapsPerDay` is "not perfectly optimized for speed… long
  generation time or even impossible timetables". At zero, "no gaps per day"
  and "no gaps per week" are the same rule, and the per-week constraint is not
  on FET's list. That makes it worth one run.
- **Version mismatch.** The exporter stamps files as FET `7.12.0`; the binary
  is `6.8.5`. FET opens the file anyway. Worth ruling out before blaming FET
  for the attendance-group windows (G2): either write `6.8.5`, or move the
  image to a current FET.

---

## R3 — 2026-11-21-r3-engine

Does a newer engine alone move the wall?

- **Rules:** 1.2 · **App:** none; R1's file, exported at `e28a4e1`
- **Changed:** only the engine. FET **7.12.1**, built from upstream source in
  `services/belFER/fet/Dockerfile`, against **6.8.5** from Ubuntu, kept as
  `belfer-fet:6.8.5`.
- **Input:** R1's file, byte for byte (`59f85f4f692bb382…`)
- **Settings:** as R1. 120 s each, run side by side.
- **Result:** **both stuck at 433 of 1331.**
  - 7.12.1 got there in 2 s, 6.8.5 in 34 s.
  - 7.12.1 no longer prints the "students max gaps per day … not optimized"
    warning.
- **Verdict:** the engine is not what stalls the week. The newer one searches
  faster and is the one to keep: R4 below needs it, and 6.8.5 cannot read R4's
  file.

## R4 — 2026-11-21-r4-begins-or-ends

The first complete eight-slot week since 10-29.

- **Rules:** 1.2 · **App:** `453e9f0` · **Engine:** FET 7.12.1
- **Changed (exporter):**
  - **Religia/etyka:** with no attendance entered, the 26 activities are
    `ActivityBeginsOrEndsStudentsDay` (first or last, checked per subgroup)
    instead of `ActivityEndsStudentsDay`. This is RULES G1.
  - **The off-by-one:** the first tuition lesson no longer shares a PE unit's
    group (G10).
  - **The version stamp** in the file is now `7.12.1`.
- **Input:** 1331 activities, sha256 `d0e3f38cf23e901c…`
  - Constraint counts as R1, except `ActivityEndsStudentsDay` 26 →
    `ActivityBeginsOrEndsStudentsDay` 26.
- **Settings:** as R1. Two fixed seeds (1,2,3,4,5,6 and 101,…,606), 120 s
  limit each.
- **Result:** **complete on both seeds: 1331 of 1331, in 46 s and 47 s.**
- **Our checker** (`solve --read`), 1286 lessons, both weeks:
  - **Kept:** R1, R2, R3, R3b, R3c, R3d, R5, R7, R9, R10, R11, R12, R13, R14.
    That covers every lesson placed once, nobody double-booked, no student
    window, religia/etyka first or last, PE in PE spaces, and rooms.
  - **Broken, R15:** teachers with two free periods in a row, on 20 and 18
    teacher-days. This is G5: FET is told "at most 2 a day", which allows a
    2-hour hole.
  - **Broken, new checks:** run against these weeks after they were added,
    whole class and half on the same day (R5b) 25 and 22 times, and halves not
    level (R16) at 23 and 15 whole-class lessons. FET was not yet told about
    S4's link or S5.
- **Verdict:** **the wall was "last only", our encoding, not the school's
  arithmetic.** FEASIBILITY.md's conclusion that the week needs a ninth slot
  was wrong. It was measured under a rule stricter than the school's.
- **Next blocker:** the halves rules (R5), then teacher windows (G5).

## R5 — 2026-11-21-r5-halves

The halves rules, measured against R4.

- **Rules:** 1.2 · **App:** `82f458b` · **Engine:** FET 7.12.1
- **Changed (exporter):**
  - **S4's whole-class link (G3).** For the 30 class–subject cases with both
    whole-class and half lessons, the whole-class blocks are spread together
    with each half's.
  - **S5 (G4).** Each half lesson is held at most a day from its counterpart,
    like for like.
- **Input:** 1331 activities, sha256 `c956e80e40830c6b…`
  - `MinDaysBetweenActivities` 275 → 290.
  - New: `MaxDaysBetweenActivities` 49 (one per pair).
  - Both checked against a hand count by shape: +20 +1 −3 −3 spreading
    constraints, and 10 + 26 + 1 + 6 + 6 pairs.
- **Settings:** as R4. Same two seeds, 120 s limit.
- **Result:** **complete on both seeds, in 52 s and 63 s.**
- **Our checker:** **16 of 17 kept on both weeks**, including the new R5b and
  R16. Broken: R15, teacher run length, on 25 and 29 teacher-days.
- **Verdict:** the halves rules cost little search time, since the week still
  completes in about a minute. R4 broke them 22–25 and 15–23 times.
- **Next blocker:** teacher windows, G5, left as it is for now by the
  planner's decision. Then real teacher availability, then real attendance
  numbers.

### Not done: the home-lab image

The home-lab backend image (`infra/belfer-backend-fet.Dockerfile`) needs FET
7.x too, because 6.8.5 cannot read R4's constraint. Compiling it for amd64 on
the arm64 laptop fails: FET's build tool (`qmake`) cannot read the compiler's
output under emulation, although the compiler itself works there. **Do not
redeploy the home lab until this is settled.**

## R6 — 2026-11-21-r6-gaps-day-1

The first of three tightenings, one per run: teacher free periods a day, then
a week, then how uneven a class's days may be.

- **Rules:** 1.2 · **App:** `7ee9d22` · **Engine:** FET 7.12.1
- **Changed (data, the school's settings):** teacher free periods **at most 1
  a day** (`max_teacher_gaps_per_day` 2 → 1). The weekly cap stays at 4.
  - That is stricter than T5's "never 2 in a row" and "at most 2 a day", so
    it can only make a week more legal. It also settles G5 for as long as it
    holds: with one free period a day there cannot be two in a row.
- **Input:** 1331 activities, sha256 `42314ae18e2e9cd0…`. The only difference
  from R5's file is that one value, in its two places.
- **Settings:** as R5, apart from the above. Same two seeds, **30-minute
  limit** (was 120 s).
- **Result:** **complete on both seeds, in 60 s and 37 s.**
- **Our checker:** **17 of 17 kept on both weeks.** R15, teacher run length,
  is kept for the first time.
- **Teacher free periods a week** (63 teachers with lessons; a free period is
  an empty hour between a teacher's first and last lesson of a day):

  | Week | Avg | Median | Min | Max | Total | 2 in a row |
  |---|---|---|---|---|---|---|
  | R5 seed a | 3.33 | 4 | 0 | 4 | 210 | 25 days |
  | R5 seed b | 3.30 | 4 | 0 | 4 | 208 | 29 days |
  | R6 seed a | 3.05 | 3 | 0 | 4 | 192 | 0 |
  | R6 seed b | 2.90 | 3 | 0 | 4 | 183 | 0 |

  Teachers at the weekly cap of 4: 43 and 47 in R5, 31 and 25 in R6.
- **Class days, measured for the next step** (not a rule yet): longest day
  minus shortest per half. 16 of 25 classes are over 2 in both weeks, up to
  8 against 2 in one class.
- **Verdict:** **one free period a day costs nothing measurable** and is the
  first week with every checked rule kept.
- **Next:** the weekly cap down to 3 (R7).

## R7 — 2026-11-21-r7-gaps-week-3

- **Rules:** 1.2 · **App:** `7ee9d22` · **Engine:** FET 7.12.1
- **Changed (data):** teacher free periods **at most 3 a week**
  (`max_teacher_gaps_per_week` 4 → 3), on top of R6's 1 a day.
  - H3 on 2026-11-01 never completed at 3 a week, but it was stuck under
    "last only", so that told us nothing about this cap.
- **Input:** sha256 `6da545d2ff5a3339…`. The only difference from R6's file is
  that one value.
- **Settings:** as R6. Same two seeds, 30-minute limit.
- **Result:** **complete on both seeds, in 86 s and 75 s.**
- **Our checker:** 17 of 17 kept on both weeks.
- **Teacher free periods a week:**

  | Week | Avg | Median | Min | Max | Total | At the cap |
  |---|---|---|---|---|---|---|
  | R7 seed a | 2.41 | 3 | 0 | 3 | 152 | 41 of 63 |
  | R7 seed b | 2.33 | 3 | 0 | 3 | 147 | 39 of 63 |

- **Class days** (not a rule yet): 15 of 25 classes over 2 in both weeks.
- **Verdict:** the cap of 3 costs about 30 seconds of search. FET still fills
  the allowance, about two thirds of teachers sit at it, so a cap of 2 is the
  next lever if the school wants one.
- **Next:** how uneven a class's days may be (R8).

## R8 — 2026-11-21-r8-class-spread-2

Even class days (RULES P2), given to FET for the first time.

- **Rules:** 1.2 · **App:** `7ee9d22`, plus a throwaway script ·
  **Engine:** FET 7.12.1
- **What was off before, to be exact:** G8 cleared a different setting, the
  school-wide "shortest day at least 4". P2 itself, *longest day minus
  shortest at most 2*, was never sent. The app can only send one school-wide
  minimum and maximum, and that cannot express a spread.
- **Changed (file, by script `add_spread.py`, kept in the run directory):**
  R7's file plus, per class, a range of day lengths centred on its average
  day, which keeps the spread at 2 or less:
  - `StudentsSetMinHoursDaily` (no empty days) per class, 25 new;
  - that class's existing `StudentsSetMaxHoursDaily` lowered where needed, 14
    changed.

  | Classes | Weekly load | Day length |
  |---|---|---|
  | 1st and 4th year (14) | 28–32 | 5–7 |
  | 2nd and 3rd year (11) | 34–38 | 6–8 |

  Both halves of every class carry the same load, which the script asserts.
  FET applies a class's constraint to each half.
- **What the range gives up:** a 32-hour class can no longer run 8/6/6/6/6,
  and the 28-hour class (4G) cannot run 4/6/6/6/6. Each class keeps every
  other day layout with a spread of 2 or less. Counted per class over ordered
  day lengths: 30 of 35 kept at 32 and at 28 hours, all of them elsewhere.
- **Input:** sha256 `6195a0a4f82d9436…`
- **Settings:** as R7. Same two seeds, 30-minute limit.
- **Result:** **complete on both seeds, in 198 s and 253 s.**
- **Our checker:** 17 of 17 kept on both weeks. It has no spread check yet,
  so that was measured by script (`class_days.py`, scratch) and by hand for
  1A: days of 5, 7, 6, 7, 7 for both halves.
- **Class days:**

  | Week | Spread 1 | Spread 2 | Over 2 |
  |---|---|---|---|
  | R7 seed a (no rule) | 8 halves | 18 | 24 halves, 15 classes |
  | R8 seed a | 15 | 35 | **0** |
  | R8 seed b | 10 | 40 | **0** |

- **Teacher free periods a week:** avg 2.35 and 2.27, median 3, max 3. The
  same as R7: the class rule did not push teachers' weeks apart.
- **Verdict:** **every rule tried today holds at once,** at about 4 minutes of
  search instead of 1–1.5. This is the first rule that has cost noticeable
  search time.
- **Next:** build P2 into the app (a setting, the per-class range in the
  exporter, a check in `PlanCheck`), then re-run to confirm the app's own
  file does what the script did.

## R9 — 2026-11-21-r9-class-spread-3

- **Rules:** 1.2 · **App:** `7ee9d22`, plus `add_spread.py` · **Engine:** FET
  7.12.1
- **Changed:** the planner set the class-day limit at **longest − shortest ≤
  3** ("fine for now"), not R8's 2. Built from **R7's** file, so R10 can be
  read against it with one change.
  - The script now picks, per class, the range of day lengths that keeps the
    most layouts, rather than a fixed formula. At 2 it reproduces R8's file
    byte for byte.

  | Classes | Day length |
  |---|---|
  | 16 | 5–8 |
  | 7 (all of 4th year, 28–30 hours) | 4–7 |
  | 2 (38 hours: 2A, 2H) | 6–8 |

  - Most classes keep every allowed layout. The 4th year loses most: at 30
    hours, 4F keeps 101 of 151, because it gets 4–7 and loses the layouts
    with an 8.
- **Input:** sha256 `f2970f014710ec64…`. R7's file plus 25 minimum-day
  constraints and 7 lowered maximums.
- **Settings:** as R7. Same two seeds, 30-minute limit.
- **Result:** **complete on both seeds, in 132 s and 105 s.**
- **Checks:** 17 of 17. Class days by script: no class over 3. Teacher free
  periods avg 2.37 and 2.38, max 3.
- **Verdict:** at 3 the rule costs about half what it did at 2 (R8).

## R10 — 2026-11-21-r10-gaps-week-2

- **Rules:** 1.2 · **App:** `7ee9d22`, plus `add_spread.py` · **Engine:** FET
  7.12.1
- **Changed (data):** teacher free periods **at most 2 a week**
  (`max_teacher_gaps_per_week` 3 → 2), on top of R9.
- **Input:** sha256 `f6a9184d543d6d64…`. The only difference from R9's file is
  that one value. `app.fet` in the run directory is the app's export before
  the script.
- **Settings:** as R9. Same two seeds, 30-minute limit.
- **Result:** **complete on both seeds, in 144 s and 183 s.**
- **Checks:** 17 of 17 on both weeks. Class days by script: no class over 3.
- **Teacher free periods a week:**

  | Week | Avg | Median | Min | Max | Total | At the cap |
  |---|---|---|---|---|---|---|
  | R9 seed a | 2.37 | 3 | 0 | 3 | 149 | 41 of 63 |
  | R9 seed b | 2.38 | 3 | 0 | 3 | 150 | 41 of 63 |
  | R10 seed a | 1.60 | 2 | 0 | 2 | 101 | 43 of 63 |
  | R10 seed b | 1.70 | 2 | 0 | 2 | 107 | 51 of 63 |

  Checked by hand for the busiest teacher (32 lessons): one free period on
  each of two days, none on the other three.
- **Verdict:** **2 a week is doable**, at about 30–80 s more search than R9.
  Since R5 the total has fallen from about 210 free periods a week to about
  105, and no teacher has more than 2.
- **Next:** build the class-day rule into the app (queue item 2). Whether 1 a
  week is worth a run is the planner's call.

## R11 — 2026-11-21-r11-app-spread-3

Does the app, given the setting, write what the script wrote?

- **Rules:** 1.3 · **App:** `76d22c5` · **Engine:** FET 7.12.1
- **Changed (app):** the class-day limit is a school setting,
  `max_class_day_spread` (migration V18, Konfiguracja page), set to **3**.
  The exporter picks each class's range the way `add_spread.py` did
  (`ClassDays`), per subgroup where loads differ. `PlanCheck` gains **R17**,
  the limit checked exactly, per half.
- **Input:** sha256 `fe7a7c0b627f0930…`, exported by the app with no script.
  Against R10's file: the same 495 time and 1287 space constraints and
  identical activities, students and rooms. Only the order of constraints
  differs.
- **Settings:** as R10. Same two seeds, 30-minute limit.
- **Result:** **complete on both seeds, in 135 s and 181 s.** **The same weeks
  as R10**, all 1331 activities at the same day, hour and room on both seeds.
  The order of constraints did not change FET's search.
- **Our checker:** **18 of 18** on both weeks. Teacher free periods as R10
  (avg 1.60 and 1.70, max 2).
- **R17 checked against the script** on earlier weeks: R7 (no day rule) 13
  halves over 3, as the script counts; R10 none.
- **Verdict:** the setting works as measured. The throwaway script is retired.
- **Next:** the queue below. The local server on 8081 still runs code from
  2026-11-01 and needs a restart to use any of today's changes.

## R12 — 2026-11-22, generation through the app after the review fixes

Did the day's fixes break anything? Run through the path the Generate button
uses (`solve --generate`: export, four FET searches raced on random seeds,
read-back, check, save), not by hand.

- **Rules:** 1.4 · **App:** `4cce692` · **Engine:** FET 7.12.1
- **Changed since R11 (app):** the checker per attendance group with R4, R3e,
  bounds and block matching (RULES 1.4); deletes and plans keeping their
  lessons (V19, V20); error handling and logging; importer fixes. Data and
  settings as R11.
- **Settings:** 4 workers, 30-minute backstop, seeds random (recorded with the
  plan).
- **Result:** **complete in 139 s; 19 of 19 checks kept**, including the new
  R4, R3e and R12; saved and made current, the school's first saved plan.
- **Stored:** 1286 placements (942 line blocks, 141 PE group lessons, 203
  tuition hours), every one with a room, none unresolved. No FET containers or
  work directories left behind.
- **Teacher free periods a week:** avg 1.75, median 2, max 2; 52 of 63 at the
  cap; no two in a row. As R10–R11.
- **Verdict:** nothing broken. No files kept: the app's runs work in a
  temporary directory, and the plan is in the database.

## R13 — 2026-11-22, individual pupils as FET student sets

The first run in which FET knows individual pupils exist (RULES S9,
INDIVIDUAL_TUITION.md steps 1–5).

- **Rules:** 1.6 · **App:** `864fbb8` · **Engine:** FET 7.12.1
- **Changed since R12 (app):**
  - every pupil on individual tuition is a FET year of their own. No kind is
    set yet, so all 24 are planned as on-site: no two lessons at once, no
    windows;
  - individual lessons may use ordinary classrooms as well as the 6 tuition
    rooms;
  - the checker counts teachers' free periods per day and week (R15b, R15c)
    and checks pupils (R18, R19);
  - case-variant pseudo-classes merge (import only; no re-import was done).
- **Settings:** as R12. 4 workers, 30-minute backstop.
- **Result:** **complete in 220 s; 23 of 23 checks**; saved as the current
  plan. R12 took 139 s, so knowing the pupils cost about 80 s.
- **Before, measured on R12's week:** 22 pupil-days with two individual
  lessons at once and 39 with windows. Now none (R18, R19).
- **Wall clock:** 73 minutes, because the laptop went to sleep on battery
  part-way; the search itself took 220 s.
- **Next:** mixed pupils inside their class's timetable (step 6). Then a run
  once the planner has set kinds and halves.

## R14 — 2026-12-18, how strongly to keep a week (REPLAN.md step 0)

Which weight on "stay where you were" gives a week that fits a small change
and moves little — the measurement behind re-planning's dial.

- **Rules:** 1.6 · **App:** `4e965ed` · **Engine:** FET 7.12.1
- **Data:** the laptop's copy of the school (diverged from the home lab's);
  base = its current plan, 1286 placements, all still resolving.
- **The change:** one of the ten busiest teachers made unavailable for
  periods 1–2 on the day they teach most — the 2 lessons there must move.
  Case 2 of REPLAN.md, "an unavailability moved a little".
- **The ask:** every lesson gets `ConstraintActivityPreferredStartingTime` at
  its old day and hour, and `ConstraintActivityPreferredRoom` for its old
  room, at weight *w*. 2 seeds each, 5 runs at once on 8 cores, 300–900 s
  limits. Script and files outside the repo; the files are deleted.

| *w* | finished | seconds | lessons moved | room only |
|---|---|---|---|---|
| none (fresh week) | 2/2 | 204, 219 | 1242, 1253 | 42, 33 |
| 99.9 | 0/2 | — (stuck ~1085 placed) | | |
| 99 | 1/2 | 494 | 3 | 5 |
| 98 | 0/2 | — (stuck ~1086) | | |
| **97** | **2/2** | **30, 21** | **5, 5** | 16, 11 |
| **95** | **2/2** | **16, 39** | **9, 8** | 15, 25 |
| 90 | 2/2 | 20, 31 | 10, 8 | 30, 48 |
| 80 | 0/2 | — (stuck 1007–1082) | | |
| 60 | 0/2 | — (stuck 1054–1079) | | |
| 40 | 0/2 | — (stuck ~1110) | | |
| same day, any hour, 95 | 0/2 | — | | |
| same day, any hour, 97 | 1/2 | 255 | 1074 (57 to another day) | 202 |

- **Verdict:** a strong "stay" — 90 to 97 — is both the fastest run this
  school has had and the gentlest: the 2 lessons that had to move, plus 3–7
  knock-on moves. Stronger leaves FET no room around the change and it
  wedges. **Weaker is worse than nothing**: from 80 down the hints pull the
  search apart and it does not finish where a fresh week does in 3½ minutes.
  Keeping only the day reshuffles every hour and is slow.
- **So there is no middle setting.** "Keep the week" is one weight — 95, for
  the margin from the cliff at 98 — and "rearrange freely" is a fresh
  generation, which already exists. REPLAN.md's three-step dial is dropped.
- **Next:** a change bigger than two lessons (a teacher replaced, a class
  gone) at 95, to see that it stays fast.

## R15 — 2026-12-18, re-plan into the edge-of-day rule (home lab)

Whether a week made without ZRZU's "first or last of the day" can be
re-planned into one with it — the fresh week with it had stalled at
1092/1309 for 5 h earlier in the week.

- **Rules:** 1.6 · **App:** `9d6c88f`, deployed · **Engine:** FET 7.12.1,
  3 searches on the home-lab server, no laptop worker
- **Data:** the home lab's copy of the school (1309 activities).
- **Step 1:** ZRZU_k_nauko set compulsory, a fresh week generated:
  **complete** in 508 s, 1264 placed, 23 of 23 rules. Saved, became current.
- **Step 2:** ZRZU_k_nauko optional again, re-plan from that week (keep at
  95). 22 ZRZU lessons in 4A, 4C–4H now must be first or last; only 3 of
  them already were — **19 must move**, each to an edge its class already
  fills with other optional subjects.
- **Result:** 809 placed after seconds, **909 from minute 6 to 22**, then
  stopped by hand. Worse than the fresh week's 1092: the "stay" hints hold
  the other 1240 lessons in place while the 19 need the 4th years' days
  rebuilt around them.
- **Verdict:** re-planning is for small changes (R14); it does not route
  around a rule that is too tight for a fresh week either. The blocker is the
  edge-of-day rule itself on the 4th years.
- **Left behind:** the step-1 week is current; ZRZU is optional again, as
  before.
- **Next:** the edge-of-day rule as a strong preference instead of a must
  for optional subjects, measured fresh with ZRZU optional.


## R16 — 2026-12-29-r16-engine

Does moving the engine to FET 7.14.2 break anything on our files?

- **Rules:** 1.6 · **App:** `4e33ccf` · **Engine:** FET 7.14.2 against
  7.12.1, both built from source by `services/belFER/fet/Dockerfile` (the
  old one kept as `belfer-fet:7.12.1`)
- **Why move:** 7.12.1 was two releases behind. 7.13.0–7.14.2 bring a
  generation fix for "max single gaps" (7.14.0, could slow some
  timetables), more pre-generation checks of min/max hours constraints
  (7.14.1), and crash and import fixes in modes we do not use.
- **What could break, checked before the run:**
  - 7.14.0 renames the elements of the teacher/students *home rooms*
    constraints. The exporter writes only per-activity preferred rooms,
    which keep `Number_of_Preferred_Rooms` / `Preferred_Room`.
  - 7.13.0 is built upstream with Qt 6.12; the README still allows QMake
    with Qt 5.15+, and it compiles against Noble's Qt 6.4.
- **Input:** the laptop's school (diverged from the home lab's), exported
  at `4e33ccf`: 1331 activities, `82c8808cbd00238f…`.
- **Settings:** the app's own export; `--timelimitseconds=15`, both engines
  at once on the same file.
- **Result:**
  - Both load it without a warning in `file_open.log`, in the same
    initial order.
  - 7.12.1: 1044 placed at 15 s. 7.14.2: 1052.
  - The exporter's header now says `<fet version="7.14.2">`; that file is
    byte-identical to the first apart from the header, and 7.14.2 reads it
    the same way (1050 placed at 15 s).
- **Verdict:** a 15-second check, not a result. It shows the new engine
  reads our files and searches the same early ground. Whether it finishes
  the week, and how fast, is the next full generation's to say.
- **Next:** the first fresh generation on the home lab after this deploy is
  the complete run on 7.14.2. Compare its time with R15's step 1 (508 s,
  3 searches, ZRZU compulsory) only if the data are set up the same way.

---

## Queue

Moved to [OPEN_ITEMS.md](OPEN_ITEMS.md) on 2026-11-21, which keeps every open
item in one list. Runs that answer one of them are still logged here.
