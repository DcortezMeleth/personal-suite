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
| **1** First look | own activities, a first dashboard, a month calendar, weight | a Garmin key |
| **2** Fitness | fitness, fatigue and form; signs of progress | phase 1 |
| **3** Health | sleep, steps, heart rate and stress beside the training | – |
| **4** Strava | its titles and what exists only there, without duplicates | the archive; Q22 for the API |
| **5** Planning | plans for running and cycling, planned against done | phase 2, Q23, Q24 |
| **6** What now? | the session that fits today | phase 2; beside phase 5 |
| **7** Later | – | – |

**Garmin comes first, not Strava.** Issue #5 suggested Strava first, unless
there was a reason against it. There is one: Garmin now has an official API
for one's own data (REQUIREMENTS §5.1).

- Garmin's key is created by the owner alone, and its terms leave room for
  keeping and analysing the data. The terms of Strava's API, as written,
  forbid keeping data beyond a week or merging it (§5.2), and the owner has
  that risk to confirm first (Q22).
- Garmin already holds every activity recorded on the watch, so the first
  dashboard comes just as early.
- Sleep, steps and resting heart rate later come through the same connection.

If the owner wants Strava earlier, phase 4 can move before phase 2; phase 1
does not change.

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

**0.3 Interface language and address** (issue #22). Polish (Q10), at
`chart.lab.piernik.dev` (Q1). Cheapest while the pages are empty.
*Done when* every text in the skeleton is Polish and the address is used
everywhere.

---

## Phase 1 — First look

**1.1 Garmin connection** (UC-1). A client that exchanges the key for a
token and renews it, and a status in Settings.
*Done when* Settings says connected, not configured or refused, and the key
appears in no log or response. Tests run against a fake Garmin. The owner has
checked once with a real key how far back the API reaches; the answer goes
into the architecture document.

**1.2 Activities, stored** (UC-4). Tables for an activity and its source
records; import of the last 90 days, every sport (Q2), by a button and on a
schedule.
*Done when* importing twice changes nothing, and an activity edited in Garmin
is updated here.

**1.3 Activity list** (UC-7).
*Done when* activities can be filtered by sport and date, with source badges.

**1.4 First dashboard** (UC-12, in part). Hours and distance per week and
sport, and the last activities.
*Done when* its totals agree with the activity list.

**1.5 Month calendar** (UC-15, activities only).
*Done when* a month shows each day's activities and each week's totals, and
works well on a phone (Q16).

**1.6 Whole history** (UC-3, UC-5, UC-6). Every activity Garmin has (Q7), in
the background. The Personal API may stop at about a year (ARCHITECTURE §6.2);
older years then come from Garmin's account export, uploaded by hand.
*Done when* it slows down when told to, continues after a restart, shows its
progress, and a broken connection is reported with what to do. An invented
account export is imported too, without doubling what the API brought.

**1.7 Weight** (UC-25). Typed in, and from Garmin where it has one.
*Done when* an entry can be added and deleted, a typed one wins over Garmin's
for the same day, and the dashboard shows the last year.

---

## Phase 2 — Fitness

**2.1 Original files.** Download and keep each activity's FIT file; read
heart rate, pace and laps from it.
*Done when* an invented FIT file is read correctly in a test, and one
unreadable file does not stop the rest.

**2.2 One activity** (UC-10).
*Done when* it shows the summary, charts, laps and source records. Time in
zones and load join it in 2.3 and 2.4.

**2.3 Zones and thresholds** (UC-14), which may differ for running and cycling.
*Done when* zones come from Garmin or are entered by hand, with a date they
apply from, and an activity shows its time in zones.

**2.4 Load** (UC-11). Load for each activity of every sport, by the method
recommended in METRICS §2.3, behind an interface.
*Done when* worked examples pass as tests, activities without heart rate are
marked, one can be left out, and all load can be recomputed.

**2.5 Fitness, fatigue, form** (UC-12).
*Done when* the dashboard shows the curves, and a day on the chart leads to
the activities behind it.

**2.6 Signs of progress** (UC-24, without VO₂max). Pace at a given heart rate
on easy runs, and best times over a distance, which is chosen on the chart
unless an event is set (5.1). Running only: cycling has no such number without
a power meter.
*Done when* both are charted over a chosen period, tests with invented runs
cover what counts as an easy run and a best time inside a longer run, a point
leads to its activity, and too few runs gives "not enough data".

---

## Phase 3 — Health

**3.1 Daily health import.** Sleep, steps, resting heart rate, stress, Body
Battery, blood oxygen and VO₂max, one row a day; HRV only if Garmin returns any
(ARCHITECTURE §10). The whole history first (Q7), then every day.
*Done when* a day that Garmin later corrects is updated, a missing value stays
missing rather than becoming zero, and the history import continues after a
restart.

**3.2 Trends** (UC-13, UC-24).
*Done when* each can be charted over a chosen period with its usual range,
and VO₂max stands beside the signs of progress from 2.6, marked as Garmin's
estimate.

**3.3 Recovery on the dashboard** (UC-12).
*Done when* the dashboard says how resting heart rate and sleep compare with
normal (and HRV, if there is any), says "not enough data" when it cannot tell,
and shows stress and Body Battery as Garmin's.

**3.4 Week calendar** (UC-16).
*Done when* a week shows activities with sleep and recovery beside them, and
works well on a phone.

**3.5 Deleting a source** (UC-23). Here rather than in phase 4, because by now
everything sensitive is stored, and it must not depend on Strava.
*Done when* Settings deletes one source after a confirmation that says what
will go, and tests with two invented sources show that:

- its records, files and daily values are gone, and the other source's are
  untouched;
- an activity linked to both stays, with the other source's values;
- totals, load and fitness equal those of an import that never had it;
- the next scheduled import does not bring it back.

---

## Phase 4 — Strava, without duplicates

**4.1 Import by hand** (UC-2, UC-6). A FIT file, or the Strava account archive
for the old history.
*Done when* an invented archive is imported, and importing it again adds
nothing.

**4.2 Merging** (UC-8). Recognise the same workout by the original file, then
by start, sport, duration and distance. Not by Strava's `external_id`, which
cannot be relied on (ARCHITECTURE §4.1).
*Done when* tests cover the same workout from two sources, two devices, two
short workouts close together, and a different time zone. Fields follow Q8.
Deleting either source (3.5) leaves a merged activity with the other's fields.

**4.3 Correcting a merge** (UC-9).
*Done when* a split or a join survives the next synchronisation.

**4.4 Strava API** (UC-2). *Only once the owner has accepted the risk in its
terms (Q22,
[decisions/0006](decisions/0006-strava-by-api-archive-for-old-history.md)).*
*Done when* that answer is recorded in an ADR, new activities and titles arrive
by polling, and an activity the archive already brought is not doubled.

---

## Phase 5 — Planning

For running and cycling, both from the start (Q2). Rides are planned by heart
rate and effort, as there is no power meter (Q4).

**5.1 Goal and availability** (UC-17).
*Done when* general fitness or an event can be set, for running, cycling or
both, with days and longest sessions.

**5.2 A plan by hand** (UC-20). The plan model from issue #7: goal, phases,
weeks, workouts with targets.
*Done when* a week of runs and rides can be planned by hand and is shown in
the calendar.
Useful even before anything is generated.

**5.3 Planned against done** (UC-21).
*Done when* workouts are matched to activities and marked, and a wrong match
can be corrected.

**5.4 The first method** (UC-18, UC-19): Pyramid, the default (Q9).
*Done when* a plan is generated from the goal, the availability and recent
load, for running, cycling and both, with an event and without; tests check the
method's own rules on every generated week.

**5.5 Catching up** (UC-22).
*Done when* missed workouts lead to a proposal showing what would change, and
nothing changes until it is accepted.

**5.6 A threshold-heavy method** (UC-18): Steady threshold.
*Done when* the method is picked in Settings, and this one is added without
changing the plan model. If it cannot be, the model was wrong, and it is better
to learn that with two methods than five.

**5.7 80/20** (UC-18), the polarized method. It shares Pyramid's structure and
differs in what the hard days contain.
*Done when* it can be picked like the other two, and tests check the share of
easy sessions in every generated week.

---

## Phase 6 — What now?

The assistant (UC-26), designed in [ASSISTANT.md](ASSISTANT.md)
([decisions/0007](decisions/0007-assistant-is-rules-behind-an-interface.md)). It
comes after phase 2, because it needs load. It needs no plan at first, so it can
be built beside phase 5; only 6.4 waits for it.

**6.1 Weather.** The forecast from Open-Meteo for the town set in Settings.
*Done when* the Today page shows temperature, wind and rain, only rounded
coordinates are sent, and the page works without a forecast.

**6.2 The advisor, without a plan.** The rules as pure code: how hard today may
be, where, what the method wants, and how it is made to fit.
*Done when* examples 5, 6, 8 and 12 of ASSISTANT §5 pass as tests, with Pyramid,
Steady threshold and 80/20; and generated requests never lead to a session
longer than the time given, a run over the 30-day limit, or a hard day after a
hard one.

**6.3 The Today page.** The form, behind the interpreter interface, and the
proposal with its reasons, as in [mockups/today.html](mockups/today.html).
*Done when* it works well on a phone, each case of ASSISTANT §6 says what was
missing, and no request or proposal appears in a log.

**6.4 With the plan.** Needs 5.2 for the plan model, and 5.4 for plans worth
asking about.
*Done when* the other examples pass as tests, and accepting a proposal changes
the plan the way an edit by hand does (UC-20). Nothing changes before that.

Recovery marks (rules H6 and H7) join once 3.3 is built; until then they are
skipped.

---

## Phase 7 — Later, not promised

- **Planned workouts in the Garmin calendar**, and so on the watch. The
  official API only reads and cannot send them, so this needs a workout file
  copied by hand or the unofficial route.
- **A language model that fills in the assistant's form** from a sentence: a
  local one. Codex is an outside one and needs the owner's yes first (Q19).
- **Race time prediction** from the owner's own history.
- **Maps** that do not reveal places to an outside server (Q17).
- **Comparing periods**: this preparation against the last one.
