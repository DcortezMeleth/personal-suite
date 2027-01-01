# cHART — roadmap

Requirements and the use cases (`UC-`) are in `REQUIREMENTS.md`; the owner's
open questions (`Q`) are in `OPEN_ITEMS.md`.

Each step is one issue: something that can be built, checked and merged on
its own. A phase ends with something new to look at.

---

## The order, and why

| Phase | The owner gets | Needs first |
|---|---|---|
| **0** Foundations | an empty app and an agreed direction | – |
| **1** First look | own activities, a first dashboard, a month calendar | issue #6 merged, Q5, a Garmin key |
| **2** Fitness | fitness, fatigue and form; signs of progress | issue #7 merged |
| **3** Health | sleep, steps, heart rate and HRV beside the training | – |
| **4** Strava | what exists only on Strava, without duplicates | Q6 |
| **5** Planning | a plan towards a goal, planned against done | issue #7 merged, Q3, Q9 |
| **6** Later | – | – |

**Garmin comes first, not Strava.** Issue #5 suggested Strava first, unless
there was a reason against it. There is one: Garmin now has an official API
for one's own data (REQUIREMENTS §5.1).

- Garmin's key is created by the owner alone, and its terms leave room for
  keeping and analysing the data. Strava's API needs a subscription, and its
  terms, as written, forbid keeping data beyond a week or merging it (§5.2).
- Garmin already holds every activity recorded on the watch, so the first
  dashboard comes just as early.
- Sleep, steps and HRV later come through the same connection.

If the owner still wants Strava early (Q6), phase 4 can move before phase 2;
phase 1 does not change.

**Duplicates are designed for from the start and handled in phase 4.** Step
1.2 already keeps an activity separate from the source records behind it.
With one source there is almost nothing to merge.

**Calendar before health data**, because a month view needs only the
activities. **Planning last**, because a plan should start from the load
really carried (UC-19), which phase 2 measures.

---

## Phase 0 — Foundations

**0.1 Skeleton** (issue #4). Backend, frontend, schema and home-lab
configuration.
*Done when* the empty app opens with its five pages.

**0.2 Direction** (issues #5–#8). Requirements, architecture, research and
mockups.
*Done when* they are merged and the questions in OPEN_ITEMS are answered or
their recommendations accepted.

**0.3 Interface language.** The skeleton is in English; the default in Q10
is Polish. Cheapest while the pages are empty.
*Done when* the skeleton is in the language Q10 settles on.

---

## Phase 1 — First look

**1.1 Garmin connection** (UC-1). A client that exchanges the key for a
token and renews it, and a status in Settings.
*Done when* Settings says connected, not configured or refused, and the key
appears in no log or response. Tests run against a fake Garmin. The owner has
checked once with a real key how far back the API reaches; the answer goes
into the architecture document.

**1.2 Activities, stored** (UC-4). Tables for an activity and its source
records; import of the last 90 days, by a button and on a schedule.
*Done when* importing twice changes nothing, and an activity edited in Garmin
is updated here.

**1.3 Activity list** (UC-7).
*Done when* activities can be filtered by sport and date, with source badges.

**1.4 First dashboard** (UC-12, in part). Hours and distance per week and
sport, and the last activities.
*Done when* its totals agree with the activity list.

**1.5 Month calendar** (UC-15, activities only).
*Done when* a month shows each day's activities and each week's totals.

**1.6 Whole history** (UC-3, UC-5). The import as far back as Q7 says, in
the background.
*Done when* it slows down when told to, continues after a restart, shows its
progress, and a broken connection is reported with what to do.

---

## Phase 2 — Fitness

**2.1 Original files.** Download and keep each activity's FIT file; read
heart rate, pace and laps from it.
*Done when* an invented FIT file is read correctly in a test, and one
unreadable file does not stop the rest.

**2.2 One activity** (UC-10).
*Done when* it shows the summary, charts, laps and source records. Time in
zones and load join it in 2.3 and 2.4.

**2.3 Zones and thresholds** (UC-14).
*Done when* zones come from Garmin or are entered by hand, with a date they
apply from, and an activity shows its time in zones.

**2.4 Load** (UC-11). Load for each activity by the method issue #7
recommends, behind an interface.
*Done when* worked examples pass as tests, activities without heart rate are
marked, one can be left out, and all load can be recomputed.

**2.5 Fitness, fatigue, form** (UC-12).
*Done when* the dashboard shows the curves, and a day on the chart leads to
the activities behind it.

**2.6 Signs of progress** (UC-24, without VO₂max). Pace at a given heart rate
on easy runs, and best times over a distance. Until a goal can be set (5.1),
the distance is chosen on the chart.
*Done when* both are charted over a chosen period, tests with invented runs
cover what counts as an easy run and a best time inside a longer run, a point
leads to its activity, and too few runs gives "not enough data".

---

## Phase 3 — Health

**3.1 Daily health import.** Sleep, steps, resting heart rate, HRV, VO₂max
and weight, one row a day.
*Done when* a day that Garmin later corrects is updated, and a missing value
stays missing rather than becoming zero.

**3.2 Trends** (UC-13, UC-24).
*Done when* each can be charted over a chosen period with its usual range,
and VO₂max stands beside the signs of progress from 2.6, marked as Garmin's
estimate.

**3.3 Recovery on the dashboard** (UC-12).
*Done when* the dashboard says how resting heart rate, HRV and sleep compare
with normal, and says "not enough data" when it cannot tell.

**3.4 Week calendar** (UC-16).
*Done when* a week shows activities with sleep and recovery beside them.

**3.5 Deleting a source** (UC-23). Here rather than in phase 4, because by now
everything sensitive is stored, and it must not depend on Q6.
*Done when* Settings deletes one source after a confirmation that says what
will go, and tests with two invented sources show that:

- its records, files and daily values are gone, and the other source's are
  untouched;
- an activity linked to both stays, with the other source's values;
- totals, load and fitness equal those of an import that never had it;
- the next scheduled import does not bring it back.

---

## Phase 4 — Strava, without duplicates

**4.1 Import by hand** (UC-2, UC-6). A FIT file or a Strava account archive.
*Done when* an invented archive is imported, and importing it again adds
nothing.

**4.2 Merging** (UC-8). Recognise the same workout by the source's own id,
then by start time, sport, duration and distance.
*Done when* tests cover the same workout from two sources, two devices, two
short workouts close together, and a different time zone. Fields follow Q8.
Deleting either source (3.5) leaves a merged activity with the other's fields.

**4.3 Correcting a merge** (UC-9).
*Done when* a split or a join survives the next synchronisation.

**4.4 Strava API** (UC-2). *Only if Q6 is answered "use the API".*
*Done when* new activities arrive by polling, and the terms the owner
accepted are recorded in an ADR.

---

## Phase 5 — Planning

**5.1 Goal and availability** (UC-17).
*Done when* a race or general fitness can be set, with days and longest
sessions.

**5.2 A plan by hand** (UC-20). The plan model from issue #7: goal, phases,
weeks, workouts with targets.
*Done when* a week can be planned by hand and is shown in the calendar.
Useful even before anything is generated.

**5.3 Planned against done** (UC-21).
*Done when* workouts are matched to activities and marked, and a wrong match
can be corrected.

**5.4 The first method** (UC-18, UC-19). The one issue #7 recommends.
*Done when* a plan is generated from the goal, the availability and recent
load; tests check the method's own rules on every generated week.

**5.5 Catching up** (UC-22).
*Done when* missed workouts lead to a proposal showing what would change, and
nothing changes until it is accepted.

**5.6 A second method** (UC-18).
*Done when* it is added without changing the plan model. If it cannot be, the
model was wrong, and it is better to learn that with two methods than five.

---

## Phase 6 — Later, not promised

- **Workouts on the watch.** The personal API only reads, so this needs a
  workout file copied by hand or the unofficial route (Q9).
- **Race time prediction** from the owner's own history.
- **Maps** that do not reveal places to an outside server (Q17).
- **Comparing periods**: this preparation against the last one.
