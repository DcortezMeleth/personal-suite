# cHART — clickable mockups

Six pages to judge the direction by, before any of it is code (issue #8).
**All data is invented**: an imaginary athlete, a random generator with a fixed
seed, and a "today" fixed at Thursday, 11 March 2027.

Open [dashboard.html](dashboard.html) from a checkout in a browser (GitHub
shows only the source). Each page stands alone: no server, no network.

The interface is in Polish, the default given in issue #5. Nothing is saved:
changes are gone when the page is reloaded. A dashed label marks what belongs
to the mockup and not to the app.

`Qn` below is a question in `../OPEN_ITEMS.md`, and the methods and formulas
come from `../research/`.

**Drawn before the owner's answers of 2027-01-01**, and not redrawn since. Where
they differ, the requirements are right:

- Strava comes through its API, with the archive for old history only (S2).
- Running **and** cycling are planned (P6), and the usual goal is general
  fitness (P1).
- The methods are Pyramid, Steady threshold and 80/20 (P2).
- HRV is probably not there: recovery is then two marks, not three (D2, C2).

The Today page is newer and follows those answers.

---

## The pages, and what each assumes

Please confirm or correct the numbered points, for example "D2 no, P3 yes".

### Today — [today.html](today.html)

Drawn for a phone first: today's planned session, the weather, the "what now?"
form, and a proposal with its reasons. The form really answers, by the rules of
[ASSISTANT.md](../ASSISTANT.md) in miniature. Below it, fourteen other situations
can be tried, each with its own plan, history and weather.

- **T1.** The form is buttons only, and opens with the last choices, except for
  how you feel.
- **T2.** A missed key session goes before today's easy one.
- **T3.** Each reason shows the number of its rule, for discussing them. The app
  would leave the numbers out.
- **T4.** Nothing changes in the plan until you press *Biorę to*. Without a plan
  the proposal is only shown, so there is no such button.
- **T5.** Changing the form removes the proposal until you ask again. Without a
  terrain or equipment chosen, you cannot ask.
- **T6.** Each option under *Albo* says what it does to the plan.

### Dashboard — [dashboard.html](dashboard.html)

Today's workout, recovery, fitness / fatigue / form, and trends over six weeks
to a year: hours by sport, easy-run pace, resting heart rate, HRV, sleep,
steps. Then the last activities.

- **D1.** Today's workout and recovery come first, the fitness chart below
  (Q13 suggests the chart first, with today as a strip above it).
- **D2.** Recovery is three separate marks against your own usual range, not
  one readiness score.
- **D3.** Form has its own small chart under fitness and fatigue.
- **D4.** Weekly volume is in hours, because kilometres of running and cycling
  do not add up.
- **D5.** Pace of easy runs is worth a place as the sign that training pays
  off. The issue did not ask for it.

### Calendar — [calendar.html](calendar.html)

Month and week, from December 2025 to the race. February 2027 shows an
illness, missed workouts, a night without the watch and a possible duplicate.

- **C1.** The month shows one entry per workout: the activity once done, the
  plan until then. The week shows plan and activity separately.
- **C2.** A day carries sleep and three marks (T heart rate, H HRV, S sleep).
- **C3.** A planned workout ends as done, partly done, replaced or missed.
- **C4.** The last column sums up the week against the plan.

### Activity — [activity.html](activity.html)

Any activity: heart rate and pace, zones, laps, plan against done, and the
source records. Try
[a merged one](activity.html#2027-03-02),
[one cut short](activity.html#2027-03-04) and
[a possible duplicate](activity.html#2027-02-27-b), which has no heart rate.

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

### Plan — [plan.html](plan.html)

A half marathon in 16 weeks, now in week 10: phases, load planned and done, a
week's workouts, and where fitness should be on race day. The second tab,
[Cel i metoda](plan.html#method), sets the goal, the method and the days.

- **P1.** The goal is a race, with general fitness as the other choice (Q3).
- **P2.** Three methods: *Piramida*, *Stały próg*, *Spokojna baza*. Changing
  the method rebuilds only the weeks ahead.
- **P3.** You enter the days and the longest session on each (Q14).
- **P4.** After a bad week the app proposes a change and waits for a yes (Q18).
- **P5.** A workout can be moved by hand; the app warns about two hard days in
  a row but does not refuse.
- **P6.** Running is planned, cycling and strength fill in (Q2).

### Settings — [settings.html](settings.html)

Garmin and Strava with their state, the last synchronisations, possible
duplicates, zones and thresholds. One button shows how an expired Garmin key
would look.

- **S1.** Garmin through its personal API, every hour (Q5).
- **S2.** Strava has two variants to compare: the archive loaded by hand, as
  proposed, and the API (Q6). The other pages assume the archive, last loaded
  on 7 March, so later activities show Garmin only.
- **S3.** Zones come from Garmin and can be replaced by your own (Q15).
- **S4.** Zones are a percentage of heart-rate reserve.
- **S5.** A new threshold applies from a date and recalculates load from then.

---

## What is real in them

Load, fitness, fatigue, form and the usual ranges are calculated in the page
with the formulas proposed in `../research/METRICS.md`, so the curves behave as
they would in the app. What does not work: changing the method or the days does
not generate new workouts, and thresholds do not recalculate anything.

Colours, type and spacing are copied from `libs/ui`. The colours for sports and
zones are new, checked for colour blindness, and always carry a label.

## Changing them

The HTML files are generated. Edit `src/` and run `python3 build.py`; it copies
the shared parts into every page. Commit both.

| File | Holds |
|---|---|
| `src/data.js` | the invented athlete, the plan, the formulas |
| `src/ui.js` | navigation, dialogs, charts |
| `src/suite.css` | the look, copied from `libs/ui` |
| `src/<page>.js` | one page |
