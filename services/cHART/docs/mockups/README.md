# cHART — clickable mockups

Pages to judge the direction by, before any of it is code (issues #8 and #34).
**All data is invented**: an imaginary athlete, a random generator with a fixed
seed, and a "today" fixed at Thursday, 11 March 2027.

**In the app:** Ustawienia → *Makiety*, or `/makiety`. From a checkout, open
[dashboard.html](../../frontend/public/mockups/dashboard.html) in a browser (GitHub shows only
the source). Each page stands alone: no server, no network.

Nothing is saved: changes are gone when the page is reloaded or left. The
yellow line at the top of every page marks it as a mockup.

They follow the owner's answers of 2027-01-01 (`../OPEN_ITEMS.md` §2), and the
recommended ones for Q20, Q21, Q23 and Q24. `Qn` below is a question there; the
methods and formulas come from `../research/`.

**Dziś** is a [placeholder](../../frontend/public/mockups/today.html): issue #29 draws the Today
page and the "what now?" assistant.

---

## The pages, and what each proposes

Everything is a proposal to react to, for example "D2 no, P3 yes".

### Dashboard — [dashboard.html](../../frontend/public/mockups/dashboard.html)

A strip for today, then fitness / fatigue / form over six weeks to a year,
weekly hours by sport, and the last activities (Q13).

- **D1.** The strip holds today's workout, recovery and the week so far.
- **D2.** Recovery is two separate marks, resting heart rate and sleep, each
  against your own usual range. Not one readiness score. Body Battery and stress
  stand below as Garmin's.
- **D3.** Form has its own small chart under fitness and fatigue.
- **D4.** Weekly volume is in hours, because kilometres of running and cycling
  do not add up. Strength and volleyball are in it too.
- **D5.** Sleep, steps and pace trends moved to Zdrowie and Postępy.

### Calendar — [calendar.html](../../frontend/public/mockups/calendar.html)

Month and week, from December 2025 to the last planned week. February 2027
shows an illness, missed workouts, a night without the watch and a possible
duplicate.

- **C1.** The month shows one entry per workout: the activity once done, the
  plan until then. The week shows plan and activity separately.
- **C2.** A day carries sleep and two marks (T heart rate, S sleep).
- **C3.** A planned workout ends as done, partly done, replaced or missed.
- **C4.** The last column sums up the week against the plan.
- **C5.** On a phone the month shows one coloured mark per workout, and the day
  you tap is written out below. The week is a list of days.

### Activity — [activity.html](../../frontend/public/mockups/activity.html)

Any activity: heart rate and pace, zones, laps, plan against done, and the
source records. Try
[a merged one](../../frontend/public/mockups/activity.html#2027-03-02),
[one cut short](../../frontend/public/mockups/activity.html#2027-02-18) and
[a possible duplicate](../../frontend/public/mockups/activity.html#2027-02-27-b), which has no heart rate.

- **A1.** In a merged activity numbers come from Garmin and the title from
  Strava (Q8). The table shows which value was used.
- **A2.** A doubtful match is not merged; you are asked, and until then both
  count.
- **A3.** Merging and splitting by hand, and leaving an activity out of the
  totals, happen here.
- **A4.** Heart rate and pace are two charts with a shared cursor, not one
  with two scales.
- **A5.** No map (Q17).
- **A6.** "Aktywności" opens the latest activity. A list with filters is
  needed too, but was not part of this issue.

### Plan — [plan.html](../../frontend/public/mockups/plan.html)

General fitness, running and cycling in one plan, now in week 10. Tuesday's
threshold run was missed, so the page opens with a proposal. The second tab,
[Cel, metoda i dni](../../frontend/public/mockups/plan.html#cel), sets what the plan is made from.

- **P1.** General fitness has no date: cycles of three growing weeks and a
  lighter one, without an end (Q23). An event, for running or cycling, turns the
  weeks ahead into phases counted back from it.
- **P2.** Three methods: *Piramida* (the default), *Stały próg* and *80/20*.
  Picking one and recalculating rebuilds only the weeks ahead.
- **P3.** You enter the days and the longest session on each (Q14). The longest
  day gets the long ride, the next one the long run. One week can have other
  days, and keeps them until the plan is recalculated. On a day too short for the
  usual hard workout it gets fewer repeats and a shorter warm-up.
- **P4.** After a missed key workout the app shows what would change, and
  changes nothing until you accept (Q18). Either answer keeps the workouts you
  moved by hand.
- **P5.** A workout can be moved by hand; the app warns about two hard days in
  a row but does not refuse.
- **P6.** Running and cycling have a target each week, and their hard days are
  kept apart (Q24). Strength and volleyball are never planned, but count.
- **P7.** *Co się zmieniało* lists every change to the plan, including workouts
  moved by hand, and who made it.

### Progress — [progress.html](../../frontend/public/mockups/progress.html)

- **R1.** Pace at a fixed heart rate (135–145) on easy runs, without the first
  12 minutes: one dot per run, and the month's median as the line.
- **R2.** Best times over 1, 5 and 10 km and a half marathon, also inside a
  longer run. Too few runs says so.
- **R3.** A dot leads to its run. Cycling has no chart: there is no power meter.

### Health — [health.html](../../frontend/public/mockups/health.html)

- **H1.** Sleep, resting heart rate, steps, stress, Body Battery and VO₂max, each
  against your own usual range from the last 60 days.
- **H2.** Stress, Body Battery and VO₂max are marked as Garmin's.
- **H3.** Short periods also show single days; long ones only the average.
- **H4.** Sleep stages are left out, because the watch is poor at them. Days
  without the watch are gaps.

### Settings — [settings.html](../../frontend/public/mockups/settings.html)

The planning method, Garmin and Strava with their state, the last
synchronisations, possible duplicates, zones and thresholds. One button shows how
an expired Garmin key would look.

- **S1.** Garmin through its personal API, every hour (Q5).
- **S2.** Strava through its API, with the archive for old history (Q6). It is
  marked as **waiting for the owner's answer (Q22)**; the other pages are drawn
  as if that were a yes.
- **S3.** Zones come from Garmin and can be replaced by your own (Q15), for
  running and cycling separately.
- **S4.** Zones are a percentage of heart-rate reserve.
- **S5.** A new threshold applies from a date and recalculates load from then.
- **S6.** The method can be picked here and on the plan page. One of them may be
  enough.

---

## What is real in them

Load, fitness, fatigue, form and the usual ranges are calculated in the page
with the formulas proposed in `../research/METRICS.md`, so the curves behave as
they would in the app. The plan page really builds its weeks, by a small version of
the rules in `../research/PLANNING.md` §5.2, so changing the goal, the method or
the days shows different workouts. It is a sketch, not the app's algorithm. What
does not work: pages do not remember each other's changes, a target time changes
nothing, and thresholds do not recalculate anything.

Colours, type and spacing are copied from `libs/ui`. The colours for sports and
zones are new, checked for colour blindness, and always carry a label.

## Changing them

The HTML files are generated into `services/cHART/frontend/public/mockups/`, which
Vite serves as it is. Edit `src/` and run `python3 build.py`; it copies the shared
parts into every page. Commit both: `bazel test //services/cHART/docs/mockups:all`
fails when they differ, or when a page would fetch something from outside. A new
page also needs a line in `PAGES` in `build.py`, in `frame()` in `src/ui.js`, and in
the frontend's `MockupsPage.tsx`.

| File | Holds |
|---|---|
| `src/data.js` | the invented athlete, the plan generator, the formulas |
| `src/ui.js` | navigation, dialogs, charts |
| `src/suite.css` | the look, copied from `libs/ui` |
| `src/<page>.js` | one page |
