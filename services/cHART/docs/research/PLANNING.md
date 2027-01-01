# cHART — training-planning methods

How training plans are built, what the evidence says, how other tools do it,
which method cHART should support first, and a plan model that fits them all.
Written 2026-12-31 for issue #7; [METRICS.md](METRICS.md) is the other half
and defines *load*, *fitness*, *threshold* and the rest.

This is research for the owner to decide from. Nothing here is built, and
nothing here is medical advice. All example numbers are invented.

`Qn` and `UC-n` refer to `OPEN_ITEMS.md` and `REQUIREMENTS.md`. Brought in line
with the owner's answers of 2027-01-01: plans for **running and cycling**;
**general fitness as the usual goal**, and an event when the owner signs up for
one; a method picked in Settings; no power meter; the app proposes and the
owner accepts. "Race" below means any such event, a cycling one too. Most of the
evidence is about runners; where it is not, the text says so.

---

## 1. In short

- **No method wins clearly.** Compared fairly, the well-known ones end up
  close together. What they share matters more: mostly easy running, one to
  three harder days a week, gradual growth, easier weeks, a taper.
- **Three methods to pick from** (Q9): Pyramid, a threshold-heavy one and
  80/20.
- **The default, built first: "Pyramid"** (*Piramida*). Easy running, a weekly
  long run, one or two harder days mostly around threshold, in classic phases
  towards a race, or in repeating cycles without one. It suits an amateur best,
  resembles most published marathon plans, and is the easiest to generate and
  repair.
- **The threshold-heavy one: "Steady threshold"** (*Stały próg*), after the
  "Norwegian singles" idea: the same week repeated, with no race date. It
  covers general fitness between races, and being built differently it is the
  real test of the plan model.
- **80/20 (polarized) is offered as a method, and built as a variant of
  Pyramid.** It changes what the hard days contain, not how the plan is built.
- **Do not copy named plans** (Pfitzinger, Hansons, Daniels). They are books.
  Their principles can be used; their tables and names should not be.
- **The model:** goal → phases → weeks → workouts → steps. Each workout knows
  its **purpose** and its **importance**. That is what lets the app decide
  what to do when one is missed.

---

## 2. Two separate questions

Methods get compared as if they were alternatives, but they answer different
questions. Separating them keeps the model simple.

```mermaid
flowchart LR
  subgraph D["How hard? — intensity distribution"]
    d1[pyramidal]
    d2[polarized]
    d3[threshold-heavy]
    d4[low heart rate only]
  end
  subgraph P["In what order? — periodization"]
    p1[linear]
    p2[block]
    p3[reverse]
    p4[none: the same week repeated]
  end
  D --> M["a method = one of each<br/>+ rules for the week"]
  P --> M
```

So "Hansons" is a threshold-to-marathon-pace emphasis with linear phases, and
"Norwegian singles" is threshold-heavy with no phases.

**Three zones** are used throughout: *easy* (below the first threshold),
*moderate* (between the two), *hard* (above the second). METRICS §7 says where
they come from. A trap when comparing methods: "80/20" usually counts
**sessions**, while watches count **minutes**. The same week can be 80/20 by
sessions and 90/10 by minutes, because a hard session is mostly warm-up, rest
and cool-down.

---

## 3. The methods

"Generate" and "adapt" are judged for cHART: how hard it is to produce a
sensible plan by rules, and to repair it after a missed workout.

### 3.1 Overview

| Method | Easy / moderate / hard | Evidence | Suits | Generate | Adapt |
|---|---|---|---|---|---|
| **Pyramidal** | ~80 / 15 / 5 | good | most amateurs | easy | easy |
| **Polarized (80/20)** | ~80 / 5 / 15 | good; no better overall | trained, 5+ sessions a week | easy | easy |
| **Threshold-heavy** | ~55 / 35 / 10 | fair | few hours a week; cycling | easy | medium |
| **Linear periodization** | shifts over time | the default others are tested against | a race with a date | easy | easy |
| **Block periodization** | one focus per block | small gain, weak studies | trained, stuck, plenty of rest | medium | hard |
| **Reverse periodization** | intensity first, volume later | no better | long races, dark winters | easy | easy |
| **MAF / low heart rate** | ~100 / 0 / 0 | thin, mostly by its author | return after a break, base building | trivial | trivial |
| **Daniels** | pyramidal to polarized | principles sound, plan untested | who likes exact paces | medium | medium |
| **Pfitzinger** | pyramidal | plan untested | experienced marathoners | medium | hard |
| **Hansons** | much at marathon pace | plan untested | marathon, six days a week | medium | hard |
| **Lydiard** | almost all easy, then sharpening | historical | plenty of time and volume | medium | medium |
| **Norwegian double threshold** | much just under threshold | observation of elites only | professionals | medium | hard |
| **"Norwegian singles"** | ~75 / 25 / 0 | no controlled study found | 5–9 hours a week, no race date | easy | easy |

The distributions are approximate and by time; sources define zones
differently.

### 3.2 Intensity distributions

**What the comparisons found**

- [A 2025 analysis of individual data](https://www.stir.ac.uk/research/hub/publication/2095779)
  (13 studies, 348 athletes): no difference between polarized and pyramidal in
  VO₂max or time trials. Competitive athletes may gain more from polarized,
  **recreational ones from pyramidal**.
- [A 2024 meta-analysis](https://pmc.ncbi.nlm.nih.gov/articles/PMC11329428/)
  (17 studies, 437 people): polarized is slightly better for VO₂peak (0.24),
  only in studies under 12 weeks and in highly trained people. For time
  trials the difference is nil (−0.01).
- [16 weeks with 60 well-trained runners](https://pubmed.ncbi.nlm.nih.gov/34792817/):
  the best 5 km improvement, about 1.5%, came from **pyramidal first, then
  polarized**. One study, men only.
- [119,452 marathon runners' logs](https://uhra.herts.ac.uk/id/eprint/11487/):
  over 80% of the fastest trained pyramidally. The faster runners differed
  mainly in **more easy running**; the moderate and hard amounts were
  similar. This shows what they do, not that it caused the result.

**Pyramidal.** *Idea:* mostly easy, some moderate, a little hard.
*Inputs:* threshold heart rate or pace, days, longest session.
*Week:* long run; one threshold session; optionally a second harder one; the
rest easy. *Missed workout:* drop an easy run without a second thought; move
the threshold session if a day's gap can be kept.

**Polarized.** *Idea:* easy or really hard, avoiding the middle.
*Inputs:* the same, plus a good idea of the upper threshold.
*Week:* one or two interval sessions of 3–5 minutes' repeats; the rest easy.
*Weak spot:* hard intervals are where wrist heart rate is worst (METRICS
§2.2), so targets must be pace or effort.

**Threshold-heavy**, also "sweet spot" in cycling. *Idea:* a lot of work at
moderate intensity, for the most effect per hour. *Suits:* three or four
sessions a week. *Inputs:* a **good** threshold; an error puts the work in
the wrong zone. *Week:* two or three sessions with 20–40 minutes near
threshold. *Risk:* little contrast between days, tiredness creeping up.

**MAF / low heart rate.** *Idea:* only easy, under a ceiling of
[180 minus age](https://pmc.ncbi.nlm.nih.gov/articles/PMC7142223/): −10 with
illness or medication, −5 after injury or a break, 0 when training steadily,
+5 after more than two good years. *Evidence:* the paper describing it says
the link to fat burning, health and performance "must be verified
scientifically", and its first author owns the company built on it. *Inputs:*
age. *Week:* easy runs, a pace test once a month. *Weak spot:* a formula from
age can be far off for one person. *Worth taking:* the ceiling for easy runs
(from the measured threshold instead) and the monthly comparison of pace at
the same heart rate.

### 3.3 Periodization

**Classic linear.** *Idea:* from general to specific: volume first, then
intensity, then a taper. Usually three weeks up, one easier.
*Evidence:* long practice, and the usual comparison group. *Inputs:* race
date, current load. *Missed workout:* the phase continues; after a longer gap
the phases can be shortened.

**Block.** *Idea:* concentrate one kind of stress in 1–4 weeks, such as five
interval sessions in one week, then maintain it. *Evidence:*
[a meta-analysis](https://pmc.ncbi.nlm.nih.gov/articles/PMC6802561/) found a
small advantage in VO₂max (0.40) from small studies of low quality. A later
[12-week trial with trained cyclists](https://pmc.ncbi.nlm.nih.gov/articles/PMC8921659/)
found no difference. *Missed workout:* bad; losing three days can lose the
block. Too risky for running generated by rules.

**Reverse.** *Idea:* intensity in winter, volume towards the race.
*Evidence:* [a review of 11 studies](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC9023617/)
found it no more effective than the others. *For us:* the same phases in
another order, so the model supports it for free. Not worth building
separately.

**Taper**, on which there is real agreement:
[41–60% less volume over up to three weeks, with the same intensity and number
of sessions](https://pmc.ncbi.nlm.nih.gov/articles/PMC10171681/) improves time
trials.

### 3.4 Named systems

Apart from the Norwegian review, these rest on books read here only through
secondary summaries.

**Daniels.** *Idea:* one number from a recent race gives five training paces:
easy, marathon, threshold, interval, repetition. *Structure:*
[four phases, often of six weeks](https://www.coachray.nz/2021/10/11/jack-daniels-phd-formulaic-approach-to-periodisation/):
foundation, early quality, transition quality (the hardest), final quality.
*Inputs:* a race result, weekly distance. *Week:* two quality days; the
marathon version puts all hard work in them, one inside the long run.
*Worth taking:* paces from a race (METRICS §6.2) and two quality days with
everything else free.

**Pfitzinger.** *Idea:* endurance through a **medium-long run** in midweek as
well as the long run. *Structure:*
[endurance, lactate threshold, race preparation, taper](https://ctyeh.com/articles/2754?lang=en)
over 12 or 18 weeks, starting at a peak of 88 km a week. *Inputs:* weekly
distance, threshold. *Suits:* people already running a lot. *Missed workout:*
hard to repair, because the week is full.

**Hansons.** *Idea:* [cumulative fatigue](https://lauranorrisrunning.com/marathon-monday-hansons-marathon-method-weekly-workouts/):
six days a week, three of them demanding (speed or strength, tempo at marathon
pace, long), and a long run usually capped at 16 miles (26 km). *Inputs:* a
goal time that is realistic, because the tempo runs depend on it. *Missed
workout:* the tiredness *is* the method, so gaps undermine it.

**Lydiard.** *Idea:* a great aerobic base first, sharpening last.
*Structure:* [10–12 weeks of base, 6–8 of hills, 10–12 of track work and
racing](https://pmc.ncbi.nlm.nih.gov/articles/PMC10000870/); other summaries
differ on the lengths. *Suits:* people with about half a year and many hours.
*Worth taking:* base before intensity, which every later system kept.

**Norwegian double threshold.** *Idea:* a large amount of work just **below**
the threshold, kept there by measuring lactate, so it can be repeated often.
*Week:* [two days with two threshold sessions each, one day of short hill
repeats, the rest easy](https://pmc.ncbi.nlm.nih.gov/articles/PMC10000870/),
about 180 km in one published case. *Evidence:* the authors, one of whom
developed it, state that no controlled study has tested it, and that its use
for the marathon is uncertain. *Suits:* not amateurs with jobs.

**"Norwegian singles".** The [amateur version](https://marathonhandbook.com/norwegian-singles-training/):
two or three single sub-threshold interval sessions a week, everything else
easy, no hard intervals. *Evidence:* popular; no controlled study found.
*Inputs:* threshold pace. *Week:* the same every week; repeats grow slowly.
*Weak spot:* no sharpening before a race. *For us:* the simplest thing that
still trains well without a date.

---

## 4. How the tools do it

| Tool | Method | How it plans | After a missed workout | Worth reusing |
|---|---|---|---|---|
| **[intervals.icu](https://www.intervals.icu/features/annual-training-plan/)** | any; the generator builds base, build and peak backwards from the race | weekly targets for load, time or distance; recovery weeks; A/B/C races (still in beta). [Workouts as text](https://www.intervals.icu/features/workout-builder/) with targets in % of threshold or zones | by hand | **the closest model**: weekly targets, relative intensities, load of planned workouts |
| **[TrainingPeaks](https://help.trainingpeaks.com/hc/en-us/articles/224662768-Annual-Training-Plan-Methodologies)** | automatic mode is linear (Friel); others by hand | from hours, weekly load, or a target fitness on race day, worked backwards | by hand, or a coach | three- or four-week cycles; a limit on weekly growth |
| **Garmin [daily suggestions](https://www8.garmin.com/manuals/webhelp/GUID-2366BA73-C5B3-4189-B75F-EFA9B2402BD5/EN-GB/GUID-1F857C7A-31A2-46AF-A639-2C3F5ECC3AF1.html)** | fills whichever kind of load is lacking | one day at a time, from load, recovery and VO₂max | simply suggests again | a check on ours; no overview to plan by |
| **[Garmin Coach](https://the5krunner.com/garmin-features/training/garmin-coach/)** | not published | adapts to fitness, schedule and race date | adjusts itself; a run cannot be moved by hand | what to avoid: no explanation, no control |
| **[Runna](https://support.runna.com/en/articles/18514748-how-to-use-the-plan-realignment-feature)** | own templates | from goal, level and days | **clear rules by length of the gap** (below) | those rules |
| **[TrainerRoad](https://www.trainerroad.com/blog/how-trainerroad-plans-are-built-and-adapt-to-you/)** | base, build, specialty; cycling | blocks of 3–4 weeks, then recovery | makes the next workouts easier or harder by how the last went | a level per zone; plan reacts to *how it went*, not only to *whether* |
| **[Xert](https://baronbiosys.zendesk.com/hc/en-us/articles/43810698726157)** | targets of load per day, in three kinds; cycling power | forecasts towards a goal | [recalculates only when asked](https://baronbiosys.zendesk.com/hc/en-us/articles/43846828275341) | recalculating on request, as Q18 proposes |
| **[Runalyze](https://runalyze.com/glossary/marathon-shape)** | mainly analysis | – | – | "marathon shape": is the weekly distance and long run enough for the goal? |
| **[GoldenCheetah](https://groups.google.com/g/golden-cheetah-users/c/XRHMoM9oon8)** | open source, desktop; planning by hand | the 3.8 development version adds a plan calendar | – | expected fitness curve from planned workouts; marking a plan done on import |

**Runna's rules**, the most explicit found:

| Missed | Offered |
|---|---|
| one workout | move it by up to a week, or skip it |
| more than three, or a week | skip them, or rearrange without doubling up |
| several weeks | extend the plan; or rebuild it to the same date |
| more than four weeks | start again; or rebuild to the same date |

**Could the owner simply use one of them?** intervals.icu would cover much of
it. cHART makes sense for keeping the data at home, showing plan, sleep and
fitness together, and explaining its decisions. While planning is not built,
Garmin's daily suggestions cost nothing.

**What can be reused as code?** No library was found that does the planning.
Open tools exist for *writing workout files*, such as
[Kaiord](https://github.com/pablo-albaladejo/kaiord) (between FIT, TCX and
ZWO). They matter once workouts go to the watch, which the official API cannot
do.

---

## 5. Recommendation

### 5.1 What to build

| Order | Method | For | Structure |
|---|---|---|---|
| **1** | **Pyramid** (*Piramida*), the default | general fitness or a race | four-week cycles, or linear phases towards a race; pyramidal; may turn polarized near the race |
| **2** | **Steady threshold** (*Stały próg*) | general fitness, few hours a week | one week repeated; no phases |
| **3** | **80/20** (*80/20*) | five or more sessions a week | as Pyramid, with polarized hard days |
| later | Easy only (*Spokojna baza*) | after a break or illness | easy runs under a ceiling |
| not planned | block, double threshold, copies of named plans | – | – |

**Why Pyramid first**

1. **Evidence for people like the owner.** Recreational athletes may gain more
   from pyramidal, and nothing beats it clearly.
2. **It is what plans already are.**
   [92 published marathon plans](https://pmc.ncbi.nlm.nih.gov/articles/PMC11065819/),
   Daniels, Hansons and Pfitzinger among them, are pyramidal at every volume
   on average. That study also gives numbers to test a generated plan against.
3. **It forgives.** Most of the week is easy running that can be moved or
   dropped.
4. **It forgives the sensor too.** Threshold work is long and even, where
   heart rate from the wrist is still useful.

**What speaks against it:** someone very well trained, or preparing for 5 km,
may do better polarized. The last phase allows for that, and 80/20 can be
picked. For cycling a threshold-heavy plan suits as well (§3.1), and can be
picked too.

**80/20 counts sessions** (§2): about four of five are easy, and the fifth is
hard rather than moderate. With three sessions a week that leaves less than one
hard day, so the app recommends Pyramid there.

### 5.2 The rules of Pyramid

Rules marked † are conventions of the field, not proven; they are settings.

**Without a race**, the usual case, there are no phases to count back. The
recommendation (Q23) is **four-week cycles without an end**: three building
weeks and a lighter one, one harder day a week in one cycle and two in the
next†. Load grows as below up to the ceiling, or to what the owner's days allow,
and then holds. There is no taper. Signing up for a race rebuilds the weeks
ahead into the phases below.

**With a race**, the phases are counted back from it:

| Phase | Weeks of 16 | Harder days | Contents |
|---|---|---|---|
| Base (*baza*) | 8 | 1 | threshold in short pieces, strides, long run grows |
| Build (*budowa*) | 4 | 2 | longer threshold work; second day hills or intervals |
| Specific (*faza startowa*) | 2 | 2 | race pace; for 5–10 km more hard intervals |
| Taper (*świeżość*) | 2 | 1–2, shorter | same intensity, 41–60% less volume by race week |

With less time, shorten the base first, down to four weeks, then the build. Under
about eight weeks the app says that it can only maintain and taper.

**Weeks**

- Start from the **average load of the last four weeks** (UC-19), not from an
  ideal.
- Grow by about 4% in each building week†. The published plans above grow by
  5 ± 3% a week.
- Every fourth week is lighter, about 70%†.
- Never more than 1.5 × the starting load in one plan†. If the goal needs
  more, say so. A plan without an end holds there, until the owner raises it.
- With both sports planned, each week has a target per sport (Q24), and each
  starts from that sport's own last four weeks. Other sports are not planned,
  but their load counts in fitness and fatigue.

**Workouts**

- Never harder days back to back, whichever sport they are in; at least one
  easy day between them and the long run where the owner's days allow†.
- The long run is **at most 10% longer than the longest in the last 30 days**
  ([5,205 runners](https://pmc.ncbi.nlm.nih.gov/articles/PMC12421110/)), no
  longer than the owner's limit for that day, and about a third of the week†.
- Easy runs have a heart-rate ceiling; harder ones a pace or effort target,
  because heart rate lags.
- With three days a week: long, threshold, easy. Fewer than three: the app
  says that the method does not fit.

**What differs for cycling.** This is practice, not checked in studies here:

- Targets are **heart rate for easy and threshold rides, effort for short
  intervals**. Speed is no target, and there is no power meter.
- The threshold heart rate is the cycling one (METRICS §7).
- The 10% rule for the long run comes from a study of runners' injuries and
  applies to runs only. A long ride is held by the week's growth and the
  owner's limit for the day.
- Races by distance do not compare: a ride's goal is mostly its expected time.
- An easy ride may replace an easy run, since it spares the legs; a long run is
  not replaced when a running race is ahead.

**What the code had to settle** (issue #37, 2027-01-02). The rules above left
these open. All are judgement (†), kept together in `PyramidRules` and
`Sessions`, and easy to change:

| What | Value |
|---|---|
| Hours into load | 47 an hour for a whole week, hard work included: §5.3's week |
| Load of an hour | easy 42.7 (METRICS §2.4), threshold 100, intervals 110; an event 110, 90 or 70 as it takes up to one hour, three, or more |
| Least recent training | 2 h a week, of which 1 h 20 in one sport. Less is a case for *Easy only* |
| Sessions a week | one on each available day, at most six: one day stays free |
| Shortest day that counts | 30 min |
| Most in a week | running 10 h, cycling 14 h, unless the owner already does more; 1.5 × the start still applies |
| Longest sessions | long run 3 h, long ride 5 h; easy run 1 h 30, easy ride 2 h 30 |
| Long session | 37% of its sport's week (§5.3), more with three sessions or fewer; with four or more never over half |
| Hard work | threshold and race pace up to 8% of the week's time, intervals 4.5%, race pace of an event of an hour or less 5%; never more intervals than threshold; at least 80% of every week is easy. A share of the week as it turns out, so a small week gets repeats of 2–4 min, and a very small one none |
| First run with none in the last 30 days | 30 min, as in ASSISTANT §2.3. After any run the 10% rule holds, however short that run was: in whole minutes, or in seconds after runs under 10 min, which would otherwise never grow |
| Targets | easy 70–88% of threshold heart rate; threshold runs 97–101% of threshold speed, rides 95–100% of threshold heart rate; running intervals 104–110% of speed; hills and riding intervals effort 8–9 |
| Taper | 70%, then 45% of the best week, the event not counted. Before an event from Monday to Thursday these are the two weeks before its own |
| Hard work before an event | none in the last two days |
| Event of an hour or less | its pace counts as hard, so the last phases turn polarized (§5.1) |
| Event known by distance only | expected time at 10 km/h running, 25 km/h riding |

- **Growth is counted from the best week so far**, or from the usual load when
  the first weeks hold less. A week the days cannot hold gets a smaller target,
  and the plan says so.
- **Never more than three full weeks in a row.** Where the two specific weeks
  would make it four or more (10 or 11 weeks to an event, for example), the week
  before them is lighter as well.
- **Both sports, no event:** each has its own long session when it has two
  sessions or more. They take turns at the harder day and share the weeks that
  have two.
- **Both sports, an event:** harder days belong to the event's sport; the other
  one takes the second when that sport has too few sessions. The event sport's
  own main session comes first, even where that leaves one harder day. That
  sport gets at least two sessions a week, also when it is done less, unless it
  has under an hour a week to fill them.
- **The recent runs are an input** beside the hours, each with its day, as the
  10% rule needs them and each counts for 30 days only. Planned runs are
  compared by time.

### 5.3 A generated week

Five days available, running only, in the build phase, load 340:

| Day | Workout | Purpose | Importance | Load |
|---|---|---|---|---|
| Mon | rest | – | – | 0 |
| Tue | 15 min easy, 4 × 8 min at threshold with 2 min jogging, 10 min easy | threshold | **key** | 75 |
| Wed | 45 min easy | easy | optional | 32 |
| Thu | 15 min easy, 9 × 2 min uphill hard, jogging down, 15 min easy | hard intervals | supporting | 65 |
| Fri | rest | – | – | 0 |
| Sat | 55 min easy with 6 strides | easy | optional | 43 |
| Sun | 2 h 55 min easy | long run | **key** | 125 |

### 5.4 A whole plan, checked

Sixteen weeks towards a race, from a steady 250 a week, using the rules above
and the model from METRICS §3. *B* base or build, *r* lighter, *S* specific,
*T* taper; the last week leaves out the race.

| Week | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 | 13 | 14 | 15 | 16 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Kind | B | B | B | r | B | B | B | r | B | B | B | r | S | S | T | T |
| Load | 250 | 260 | 270 | 190 | 280 | 290 | 305 | 215 | 315 | 330 | 340 | 240 | 355 | 370 | 260 | 165 |
| Fitness | 36 | 36 | 36 | 35 | 36 | 37 | 38 | 37 | 38 | 39 | 41 | 40 | 41 | 43 | 42 | 39 |
| Form | 0 | −1 | −2 | 4 | −1 | −3 | −5 | 2 | −4 | −6 | −7 | 1 | −5 | −8 | 1 | 10 |

It behaves as it should: fitness rises slowly, lighter weeks bring form back
above zero, and the taper trades a little fitness for much form. Note how
little "fitness" moves, from 36 to 43. The owner should expect that, and not
chase the number.

### 5.5 When a workout is missed

Always a proposal with its consequences shown, never a silent change (Q18).

```mermaid
flowchart TD
  A[Workout missed] --> B{How long is the gap?}
  B -- "one or two workouts" --> C{Importance?}
  C -- optional --> D[Drop it]
  C -- supporting --> E["Drop it, or swap with a later easy day"]
  C -- key --> F{"A free or easy day this week,<br/>not beside another hard one?"}
  F -- yes --> G[Move it there]
  F -- no --> D
  B -- "up to a week" --> H["Continue; first week at about 80%,<br/>long run by the 30-day rule"]
  B -- "one to four weeks" --> I["Rebuild from today's load to the same date:<br/>shorten base, then build; keep the taper"]
  B -- "over four weeks" --> J["New plan; suggest a later race<br/>or a smaller goal"]
```

- **Never make up lost load** by adding it to later weeks.
- Two weeks without training cost runners
  [about 4% of VO₂max and 9% of time to exhaustion](https://pubmed.ncbi.nlm.nih.gov/1487339/).
  A few lost days are nothing to repair.
- After illness, start easy whatever the plan says. The app asks for the
  reason but gives no medical advice.
- **Done, but differently** counts too. If the key workouts were clearly
  harder than planned twice in a row, suggest checking the threshold.
- Poor recovery (METRICS §5) may *suggest* swapping a hard day for an easy
  one.

---

## 6. The plan model

### 6.1 Structure

```mermaid
erDiagram
  goal ||--o{ plan : "aimed at by"
  method_config ||--o{ plan : "generated with"
  plan ||--|{ phase : "in order"
  phase ||--|{ plan_week : contains
  plan_week ||--|{ week_target : "one per sport"
  plan_week ||--o{ planned_workout : contains
  planned_workout ||--o{ step : "in order"
  planned_workout |o--o| activity : "fulfilled by"
  plan ||--o{ plan_change : "history of"

  goal {
    text kind "race or general"
    text sport "running or cycling; empty when general"
    date race_date "empty when general"
    int distance_m
    int target_time_s "optional"
    text priority "A, B or C"
  }
  method_config {
    text method "pyramid, steady-threshold, polarized"
    int version
    jsonb parameters "growth, lighter weeks, limits"
  }
  plan {
    date start_on
    date end_on "empty = open-ended"
    text status "draft, active, finished, abandoned"
    jsonb inputs "sports, days, limits, starting load, thresholds"
  }
  phase {
    int position
    text focus "base, build, specific, taper, steady, cycle"
  }
  plan_week {
    date monday
    text kind "building, lighter, holding, taper, race"
  }
  week_target {
    text sport
    real target_load
    int target_minutes
  }
  planned_workout {
    date day
    text sport
    text purpose "easy, long, threshold, intervals, race-pace, strength, race"
    text importance "key, supporting, optional"
    real planned_load
    text origin "generated or by hand"
    text status "planned, done, partly, missed, replaced"
  }
  step {
    int position
    int repeat_group "steps repeated together"
    int repeat_count
    text role "warm-up, work, recovery, cool-down"
    int duration_s "or distance_m, or open"
    text target_kind "zone, heart rate, pace, power, effort"
    real target_from
    real target_to
  }
```

Steps could equally be one JSON column in `planned_workout`, since they are
always read together. The table above shows
what they contain; the migration decides.

### 6.2 The choices in it

- **Targets are relative**: percent of threshold, a zone, or effort. Absolute
  pace and heart rate are worked out for display from the settings valid on
  that day. A new threshold then updates every future workout.
- **Purpose and importance are stored**, not guessed from the steps. All of
  §5.5 depends on them.
- **Planned load is computed by the same formula as actual load** (METRICS
  §2.3), from the expected heart rate of each step, so planned and done
  compare, and the fitness chart can continue into the future.
- **The week has a target per sport; the workouts add up to it**, and the
  sports' loads to the week's. Moving a workout
  shows at once what happens to the week.
- **Workouts changed by hand are marked** and survive regenerating.
- **The past is never regenerated.** Rebuilding replaces only future
  workouts, and `plan_change` records what changed and why.
- **Inputs are stored with the plan**, so the app can explain why it looks as
  it does.

### 6.3 The method, as an interface

In code: `hart.plan.Method`, with Pyramid in `hart.plan.pyramid`. `repair`
comes with roadmap 5.5, and priority A, B or C with planning around more than
one event.

```
generate(goal, inputs, parameters)              → plan
check(plan)                                     → list of broken rules
repair(plan, what happened, today)              → proposals, each with its effect
```

`check` runs on plans edited by hand too (UC-20), and is what the tests use on
every generated week. A method is rules and parameters. It never adds tables.

### 6.4 Does it fit them all?

| Method | How it is expressed | Fits? |
|---|---|---|
| Pyramidal, polarized, threshold-heavy | the mix of `purpose` per phase | yes |
| Linear | phases base → build → specific → taper | yes |
| Block | short phases, weeks with many `intervals`; the rule against hard days in a row is a parameter | yes |
| Reverse | the same phases, another order | yes |
| MAF | one open-ended phase; `easy` steps with a heart-rate ceiling; a monthly test workout | yes |
| Daniels | four phases; pace targets as a percentage of threshold | yes |
| Pfitzinger | purpose `long` twice a week, the medium one `supporting` | yes |
| Hansons | `race-pace` weekly, a limit on the long run | yes |
| Lydiard | base, hills as `intervals`, sharpening; long phases | yes |
| Double threshold | two workouts on one `day` | yes; **a day may hold several workouts** |
| Norwegian singles | one `steady` phase without an end; weeks are created a few ahead | yes; **`end_on` may be empty** |
| Pyramid without a race | one `cycle` phase without an end, weeks building, lighter or holding | yes, the same way |
| Several races | the A race shapes the phases; B and C are workouts with purpose `race` | yes |
| Running and cycling (Q2) | `sport` on each workout, a target per sport in each week | yes |
| Xert, Garmin suggestions | a day's load target without a workout | no, on purpose |

The two in bold are the easiest to rule out by accident, and expensive to add
later.

---

## 7. For the owner

P1 and P2 are settled. P3 and P4 have a default; answer only what should
differ.

~~**P1. The first method?**~~ **Settled 2027-01-01 (Q9):** Pyramid, the
default.

~~**P2. How many methods to offer?**~~ **Settled 2027-01-01 (Q9):** at least
three: Pyramid, a threshold-heavy one and 80/20.

**P3. How fast may load grow?**
- **A. About 4% in a building week, at most 1.5 × in one plan.**
- B. More careful: 2–3%.
- C. Faster.

**Recommended: A.** It is a setting.

**P4. What are targets shown in?**
- **A. Easy runs by heart rate, harder ones by pace, with effort beside
  both.** Rides by heart rate, short intervals by effort.
- B. Everything by heart rate. Simple, and wrong for short repeats.
- C. Everything by pace. Wrong on hills, in heat and on trails.

**Recommended: A.**

---

## 8. What it means for the roadmap

`ROADMAP.md` has the steps; these are the details behind them.

- **5.1** takes the sports, the longest session for each day, and priority A, B
  or C for a race.
- **5.2** creates the model in §6, including several workouts a day and plans
  without an end.
- **5.3** needs purpose and importance to be set by hand as well.
- **5.4** is Pyramid, with a race and without. Test `check` on many generated
  plans, and compare them with the averages of the 92 published ones.
- **5.5** follows §5.5.
- **5.6** is Steady threshold.
- **5.7** is 80/20, as a variant of Pyramid.

---

## 9. How sure this is

- **Read in the papers themselves:** the 2024 polarized review, the 92 plans,
  the Norwegian review, MAF, the reverse and block studies, the taper and the
  5,205 runners. The rest from abstracts, official help pages or summaries.
- **Named systems** come from summaries, not from the books. Before building
  anything close to one, read the book.
- **Tools** were judged from their own pages and forums, not by using them.
  They change often.
- **Judgement, not evidence:** the ratings for generating and adapting, the
  approximate distributions in §3.1, the phase lengths in §5.2, the gap limits
  in §5.5 (modelled on Runna's), the cycles without a race and the rules for
  cycling in §5.2, and every rule marked †.
- Most studies last 8–16 weeks, with few women and mostly trained people.
  None compares what matters most here: whether the owner keeps following the
  plan. That is one more reason to choose the forgiving one.
