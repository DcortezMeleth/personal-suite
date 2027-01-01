# cHART — fitness metrics

How training load, fitness, recovery and VO₂max are measured, how far each
number can be trusted, and which ones cHART should compute itself. Written
2026-12-31 for issue #7; [PLANNING.md](PLANNING.md) is the other half.

This is research for the owner to decide from, and nothing here is medical
advice. The load, zones, curves and long-run warning it recommends are built
in the backend's `hart.metrics` package; the rest is not. All example numbers
are invented.

`Qn` refers to the owner's questions in `OPEN_ITEMS.md`. Brought in line with
the answers of 2027-01-01: every sport counts towards fitness, running and
cycling are planned, the devices are a **Garmin fenix 6** and an **HRM-Pro**
chest strap, and there is no power meter.

---

## 1. In short

| Question | Recommendation |
|---|---|
| Load of one activity | **Heart-rate load**: Banister's TRIMP, summed second by second, scaled so that one hour at threshold heart rate = 100 |
| When there is no heart rate | Pace load for runs, effort × minutes for rides and everything else, then "cannot tell". Never a silent zero |
| Fitness, fatigue, form | Exponential averages of daily load over **42 and 7 days**, and their difference |
| Fitting the model to the person | Not now. It needs regular all-out tests, and its fits are unstable |
| Acute:chronic ratio | **Do not show it**, and do not warn from it |
| Warning about a risky jump | A run more than 10% longer than the longest in the last 30 days |
| Resting heart rate, sleep | From Garmin, shown against the owner's own usual range |
| HRV | Not expected from the fenix 6; used the same way if Garmin returns it |
| Stress, Body Battery | Shown as Garmin's, not computed with |
| VO₂max | From Garmin, as a trend. Not computed by us at first |
| Is it paying off? | Pace at a fixed heart rate on easy runs, computed by us. Nothing as good for cycling without a power meter |

**The one thing to get right is the threshold heart rate.** Every load is
relative to it. An error there shifts all the numbers, though it barely
changes the shape of the curves.

---

## 2. Training load of one activity

Load answers "how much did that cost?" with one number: roughly duration ×
intensity, with hard minutes counting for more.

### 2.1 The methods

| Method | How it works | Needs | Strong at | Weak at |
|---|---|---|---|---|
| **Banister TRIMP** | minutes × *x* × weight(*x*), where *x* is the fraction of heart-rate reserve and the weight grows exponentially | heart rate, resting and maximum HR | steady endurance work in any sport | short intervals, strength |
| **Edwards** | minutes in each of 5 zones × 1…5 | zones | simple to explain | jumps at zone borders |
| **Lucia** | minutes in 3 zones × 1, 2, 3; borders at the two thresholds | both thresholds | matches the 3-zone language of plans | coarse; weights are arbitrary |
| **Individual TRIMP (iTRIMP)** | Banister's shape, with the weight fitted to the person's lactate curve | a lab test | best physiological basis | the lab test |
| **Session effort (sRPE)** | how hard it felt, 0–10, × minutes | one answer from the owner | strength, anything without a sensor | needs typing every time |
| **Pace load** | hours × (grade-adjusted pace ÷ threshold pace)² × 100 | GPS, elevation, threshold pace | running intervals | trails, heat, wind, treadmill |
| **Power load** | the same with power | power meter, threshold power | cycling; immediate and exact | nothing without the meter |
| **Garmin's load** | oxygen debt after exercise (EPOC), estimated from heart rate | a Garmin watch | already there | formula not public |

The formula for Banister's TRIMP, as given in
[a comparison of load methods](https://pmc.ncbi.nlm.nih.gov/articles/PMC7398532/):

```
x     = (HR − HR_rest) / (HR_max − HR_rest)
TRIMP = minutes × x × 0.64 × e^(1.92·x)        men
        minutes × x × 0.86 × e^(1.67·x)        women
```

The women's constants come from
[secondary descriptions](https://ksendurancetrainingenglish.substack.com/p/training-load-an-individualized-approach);
some tools use 0.64 for both. Scaling (§2.3) makes that disagreement
irrelevant, because the constant in front cancels out.

### 2.2 How good are they?

- **They mostly agree.** In
  [15 cyclists over ten weeks](https://cris.maastrichtuniversity.nl/en/publications/methods-of-monitoring-training-load-and-their-relationships-to-ch/)
  all of them related to the change in fitness (r = 0.54–0.81), and those
  using individual physiology related best. In a
  [fitness-fatigue model of nine people](https://doi.org/10.1123/ijspp.2020-0662)
  the prediction error was similar whichever load went in.
- **But they are not interchangeable.** The second study also found that they
  develop differently over time. Choose one and stay with it.
- **Heart rate lags.** In a short interval it is still climbing when the
  interval ends, so heart-rate load is too low for short, hard work.
- **Average heart rate is not enough.** It hides the hard minutes; summing
  over the recorded samples does not (example below).
- **The sensor matters.** In a
  [comparison during aerobic exercise](https://pubmed.ncbi.nlm.nih.gov/28709155/)
  a chest strap was nearly identical to an ECG (agreement 0.996), while the
  wrist watches reached 0.81–0.92, with a 2015 Garmin lowest. Newer sensors
  may be better. The owner has a strap (HRM-Pro, Q4): worn on interval days, it
  removes most of this error.
- **Session effort is respectable**, not a poor man's substitute:
  [a review of 36 studies](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5673663/)
  found it valid and reliable across sports, ages and levels.

### 2.3 Recommendation

**Banister's TRIMP per sample, scaled to threshold.**

```
w(HR) = x · e^(b·x)                   b = 1.92 or 1.67, a setting
load  = 100 · Σ w(HR) · minutes  /  (60 · w(HR_threshold))
```

One hour at threshold is 100, a scale most training tools share, so numbers
found in books and forums roughly carry over. intervals.icu does the same;
its author describes its heart-rate load as
[normalised TRIMP](https://forum.intervals.icu/t/heart-rate-pace-power/63750).

Why this one: it needs only what a Garmin watch records, works for every
sport, uses the whole recording, and has no jumps at zone borders.

**Order of fallback**, with the result marked as measured or estimated:

1. heart rate, if it covers most of the activity;
2. runs: pace load. Rides have no such fallback, as there is no power meter
   (speed depends too much on wind and hills);
3. effort × minutes, if an effort was entered, converted to this scale from
   the owner's own activities that have both;
4. "cannot tell", reported on the dashboard.

**Every sport counts** (Q2). Hiking, volleyball and the rest get heart-rate load
like a run does, or effort × minutes, and enter the same fitness and fatigue.

**Strength training starts with effort** and takes heart rate only without one,
because heart rate undercounts it (§2.5).

Details the code fixes, each a constant in one place:

- "Most of the activity" is **80%** of its recorded time. The uncovered part
  adds nothing, so the result also says how much was covered.
- A reading stands until the next one, a pause or the end of the activity, if
  that comes within **30 seconds**; before a longer silence it counts for
  nothing. Readings outside 30–230 beats per minute are sensor errors and count
  as missing. A missing reading ends the one before it, so a dropout stays a gap.
- Only recorded time counts. Pauses are given with their start and end, and
  heart rate during them, or past the recorded time, is left out. After a
  pause, heart rate is unknown until the first new reading.
- The effort scale is the median of load ÷ (effort × minutes) over at least
  **five** activities that have both, strength left out. Until there are five,
  effort alone gives "cannot tell".
- Pace load uses speeds (faster is higher), as the average over the run.

Keep one order per sport. Mixing pace load and heart-rate load in one curve
makes a change of sensor look like a change of fitness.

### 2.4 Worked examples

For the tests in roadmap step 2.4. Invented athlete: resting 50, maximum 190,
threshold 170, *b* = 1.92.

| Activity | Load |
|---|---|
| 60 min at 170 | 100.0 |
| 60 min at 134 | 42.7 |
| 120 min at 134 | 85.4 |
| 15 min at 134, 30 at 168, 10 at 140, 10 at 125 | 72.4 |
| the last one again, from its average heart rate | 67.4 (too low) |

### 2.5 What load does not say

- **Not all load is alike.** 85 from two easy hours and 85 from a threshold
  session tire differently. Always show time in zones beside it.
- **Legs are not heart.** Running downhill and jumping cost more than heart
  rate shows; cycling costs the legs less than running. Totals across sports
  are for tiredness, not for injury risk.
- **Strength training** is badly undercounted by heart rate. Prefer effort ×
  minutes there.

---

## 3. Fitness, fatigue and form

### 3.1 The model

Banister's idea: each workout leaves behind two effects, a **fitness** effect
that is smaller and fades slowly, and a **fatigue** effect that is larger and
fades fast. Performance is the difference.

```
performance(t) = p0 + k1 · Σ load(i) · e^(−(t−i)/τ1)  −  k2 · Σ load(i) · e^(−(t−i)/τ2)
```

Fitting its five parameters needs performance measured again and again.
[GoldenCheetah's implementer](https://markliversedge.blogspot.com/2019/01/implementing-banister-impulse-response.html)
wanted more than five all-out tests to fit it, found fits that were
implausible or did not converge, and in the end fixed the two time constants
by hand. A [2022 review](https://pmc.ncbi.nlm.nih.gov/articles/PMC8894528/)
reports that these models describe and predict performance only moderately
well, and that the more complex variants predict about as well as the simple
one.

### 3.2 The simplified version everyone uses

Drop the unknown parameters and keep two running averages. This is
[TrainingPeaks' Performance Manager](https://www.trainingpeaks.com/learn/articles/the-science-of-the-performance-manager/),
with 42 and 7 days as defaults; Runalyze uses
[the same two periods](https://blog.runalyze.com/tutorial/runalyze-understanding-the-calculations/).

```
fitness(d) = fitness(d−1) + (load(d) − fitness(d−1)) / 42
fatigue(d) = fatigue(d−1) + (load(d) − fatigue(d−1)) / 7
form(d)    = fitness(d) − fatigue(d)
```

Its own author calls the result *relative* indicators, not predictions of
performance.

**What to tell the owner on the chart**

- "Fitness" is **how much you have been training**, not how fast you are. It
  rises with any load, sensible or not.
- 42 and 7 are conventions, not measurements of this person.
- It is not comparable between people, nor between two load methods.
- Falling fitness in a taper is intended: fatigue falls faster, so form
  rises. The example in PLANNING §5.4 shows it.

### 3.3 Recommendation

The simplified version, with 42 and 7 as settings. Details that matter:

- **Every day counts, also days without training** (load 0). A day whose load
  is *unknown* is marked, because it bends the curve for weeks. On such a day
  both averages stay where they were, which assumes a usual day; if part of its
  load is known, that part may raise them but never lowers them.
- **The start is wrong until history fills it.** Starting from zero, after 90
  days 11% of the true level is still missing, and after 126 days 5%. Import
  at least four months before the first day shown (all of it is, Q7).
- Form shown on a day should be the **morning's**: yesterday's fitness minus
  yesterday's fatigue. Tools differ here, which is a common reason why two
  apps disagree.
- Test: from zero, 42 days of load 50 give fitness 31.8 and fatigue 49.9.
- No green and red bands at first. The bands other tools use are rules of
  thumb. After some months, the owner's own past form before good and bad
  races says more.

**Later, if wanted:** fit the time constants to the owner's races. The
architecture (`FitnessModel`) already allows swapping the model.

---

## 4. Ratios and warnings

### 4.1 Acute:chronic workload ratio

The last week's load divided by the average of the last three or four. It was
promoted with a "safe" range of about 0.8–1.3.

It should not be used:

- [A 2020 critique](https://pmc.ncbi.nlm.nih.gov/articles/PMC7534938/) finds
  the studies unable to support using it to reduce injuries, and shows a
  simulation in which the "safe range" appears even when injuries have
  nothing to do with the ratio.
- In the usual form the last week is
  [part of both sides of the division](https://bjsm.bmj.com/content/53/15/921.full),
  which creates a correlation by arithmetic alone.
- [5,205 runners with Garmin watches, followed for up to 18 months](https://pmc.ncbi.nlm.nih.gov/articles/PMC12421110/):
  a rising ratio went with *fewer* injuries, and the change from one week to
  the next showed no relationship at all.

Garmin shows the same idea as
[load ratio](https://www8.garmin.com/manuals-apac/webhelp/forerunner965/EN-SG/GUID-4535C8CD-357C-4673-8EBB-F1BCBE878158-2712.html),
calling 0.8–1.4 optimal. The owner can see it on the watch; cHART need not
repeat it.

### 4.2 What to warn about instead

The same study of 5,205 runners found one thing that did matter: **a single
run much longer than recent ones**.

| Run compared with the longest in the last 30 days | Rate of overuse injury |
|---|---|
| up to 10% longer (reference) | 1 |
| 10–30% longer | 1.64 × |
| 30–100% longer | 1.52 × |
| more than twice as long | 2.28 × |

It is one observational study, so it shows an association. But it is large,
on this kind of watch, and easy to compute and explain: *"this run is 25%
longer than any in the last 30 days"*. That is the warning UC-20 needs.

Runs are compared by distance, or all by time if one of them has no distance.
The 30 days are those before the run's own day. Without a run in them there is
nothing to compare with, and the answer says so.

### 4.3 Monotony and strain

Foster's
[monotony](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5673663/) is the
week's average daily load divided by its standard deviation; strain is
monotony × the week's load. It notices weeks where every day is the same.
Useful as a check on a generated plan (hard days hard, easy days easy), not as
a dashboard number. Runalyze has
[changed its formula](https://runalyze.com/glossary/monotony), so values are
not comparable between tools.

---

## 5. Recovery

All of it comes from Garmin. The rule: **compare with the
owner's own usual range, never with a table for the population.**

### 5.1 Resting heart rate

- **Says:** a lasting fall usually goes with better endurance; a sudden rise
  with illness, heat, alcohol, bad sleep or tiredness. It does not say which.
- **How reliable:** Garmin defines it as the
  [lowest 30-minute average of the day](https://pmc.ncbi.nlm.nih.gov/articles/PMC12367097/).
  The study quoting that could not check it, because the time of those 30
  minutes is not shown.
- **Trap:** without a resting value, Garmin's daily summary holds the day's
  minimum instead (ARCHITECTURE §2.2). Use it only for days with
  sleep data.
- **Show:** the 7-day average against the last 60 days.

### 5.2 Heart-rate variability (HRV)

**Probably not available.** The owner's fenix 6 has no HRV status (Q4), so cHART
must be complete without HRV. Whether Garmin returns any values is checked with
a real key (ARCHITECTURE §10). The rest of this section applies if it does, or
after a change of watch. That a study below measured HRV with a fenix 6 does not
mean that Garmin's API offers it.

- **Says:** how much the time between beats varies, usually as RMSSD in
  milliseconds. A drop below one's usual range suggests the body is under
  some strain.
- **How reliable at night:** over
  [536 nights against an ECG](https://pmc.ncbi.nlm.nih.gov/articles/PMC12367097/)
  a Garmin Fenix 6 was usable but not exact (agreement 0.87, error about
  11%), behind two rings and one strap. Good enough for a weekly average, not
  for one night.
- **Beware a worse figure in circulation:** a
  [2022 test](https://pmc.ncbi.nlm.nih.gov/articles/PMC9412437/) found poor
  agreement for a Forerunner 245, but it used a 3-minute reading while awake,
  not a night.
- **Does training by HRV work?**
  [Eight studies pooled](https://pmc.ncbi.nlm.nih.gov/articles/PMC8507742/):
  performance about the same as with a fixed plan (difference 0.20, 95% CI
  −0.09 to 0.48). [Another analysis](https://pubmed.ncbi.nlm.nih.gov/34489178/)
  agrees on performance and notes fewer people who did not respond. It does
  no harm and may help a little.
- **Show:** the 7-day average inside a band of the usual range from the last
  60 days (average ± half a standard deviation, computed on the logarithm,
  because HRV is skewed). The width is a convention; Garmin's HRV status is
  similar and can be shown beside it.
- **Use in plans:** as a reason to *suggest* swapping a hard day for an easy
  one, never to change the plan by itself (Q18).

### 5.3 Sleep

- **Duration: usable. Stages: hardly.** Against a sleep laboratory, a
  Forerunner 245 recognised
  [98% of sleep but only 27% of waking](https://pmc.ncbi.nlm.nih.gov/articles/PMC9412437/),
  overestimated sleep by about 44 minutes, and named the right stage half the
  time. [Garmin's own study](https://www.garmin.com/en-GB/blog/garmin-health-announces-sleep-study-results/)
  reports 69.7% for stages.
- **Show:** duration, bedtime regularity, 7-day average. Keep the stages
  stored and out of the first dashboard. Show Garmin's sleep score as
  Garmin's.

### 5.4 Stress, Body Battery, blood oxygen

The fenix 6 has all three. Garmin derives stress and Body Battery by formulas it
does not publish, so they are stored and shown as Garmin's, beside the marks
below and never inside our own numbers. Blood oxygen is stored; it says little
about training at home altitude, so it has no place on the dashboard.

### 5.5 One readiness number?

No. Garmin's training readiness is a black box, and its personal API has no
call for it. A home-made score would hide which part is bad and pretend to
more certainty than there is. Show separate marks instead (resting heart rate
and sleep, and HRV if there is any), each *usual*, *outside usual* or *not
enough data*.

---

## 6. VO₂max and performance

### 6.1 Garmin's estimate

The watch estimates it from heart rate and pace on ordinary runs. For cycling it
[needs a power meter](https://www8.garmin.com/manuals/webhelp/fenix66s6xpro/EN-US/GUID-E17003DB-1F26-483E-A8B4-BBF04B4E3A9B.html),
so the owner's VO₂max is a running number.
[Against a laboratory](https://pmc.ncbi.nlm.nih.gov/articles/PMC12881131/), in
35 trained athletes:

| Group | Average error | Bias |
|---|---|---|
| Moderately trained (VO₂max up to 59.8) | 3–4% | – |
| Highly trained | 9–10% | about 6 too low |
| All | 7–8% | 4–5 too low |

Fine as a trend, not as a value to set training by. It also depends on the
maximum heart rate set in the watch: if that is wrong, so is the estimate. The
field may be missing from the personal API (ARCHITECTURE §7); then there is
nothing to show, and the app must cope.

### 6.2 What we could compute

- **From a race: Daniels and Gilbert's equations.** With speed *v* in metres
  per minute and time *t* in minutes, as published by
  [several calculators](https://clawhub.ai/arbazex/vdot-running-calculator)
  (check against the book before using):

  ```
  oxygen cost  = −4.60 + 0.182258·v + 0.000104·v²
  fraction     = 0.8 + 0.1894393·e^(−0.012778·t) + 0.2989558·e^(−0.1932605·t)
  race fitness = oxygen cost / fraction
  ```

  As a check, 5 km in 20:00 gives 49.8. Simple, and it turns one race into training paces and other race times. It
  is not a laboratory VO₂max: it includes running economy, which is why it
  predicts races better.
- **From every run**, the way Runalyze does its
  [effective VO₂max](https://runalyze.com/help/article/vo2max): from heart
  rate and pace, averaged over 30 days, corrected by the best race.
- **Critical speed**, the border between hard and very hard, from the best
  times over several distances. In
  [over 25,000 marathon runners](https://uhra.herts.ac.uk/handle/2299/22878)
  it worked on ordinary training data, but predicted the marathon with an
  error of 7.7%. It needs a few truly hard efforts.

### 6.3 "Is it paying off?"

The most useful number needs no model: **pace at a fixed heart rate on easy
runs.** If the same easy heart rate gives a faster pace than two months ago,
endurance has improved. It is the idea behind Maffetone's monthly
[MAF test](https://pmc.ncbi.nlm.nih.gov/articles/PMC7142223/) without a
special test.

Compute it from steady parts of easy runs: skip the first 10–15 minutes, take
flat stretches inside a narrow band of heart rate, show the monthly median.
Heat and tiredness move it, so only the trend over weeks means anything.

---

## 7. Thresholds and zones

Everything above rests on four settings, each with a date it applies from. The
thresholds may differ by sport: on a bike the threshold heart rate is usually
some beats lower than running, so running and cycling each have their own.

| Setting | Source at first | Better |
|---|---|---|
| Maximum heart rate | highest believable value in the history | the end of a hard 5 km race |
| Resting heart rate | Garmin, 60-day median | – |
| **Threshold heart rate** | Garmin's estimate | the average of the last 20 of 30 minutes run as hard as can be kept up; or a lab test |
| Threshold pace (running) | Garmin's estimate, or a recent race | the pace of the same test |

**220 minus age is not used.** For one person it can be wrong by ten beats or
more, which would move every load.

Plans speak in **three zones**, split at the two thresholds: *easy* (below
the first), *moderate* (between them), *hard* (above the second). Garmin's
five zones can still be displayed. The first threshold is rarely measured, so
derive it: about 82% of threshold **speed**, as
[a large study of marathon runners](https://uhra.herts.ac.uk/id/eprint/11487/)
assumed, and as a first guess about 88% of threshold **heart rate**. The owner
can enter it instead; it is roughly where talking in full sentences stops
being comfortable.

---

## 8. What Garmin computes, and what we would

| Number | Garmin | cHART |
|---|---|---|
| Activity load | from EPOC, formula not public | **computes its own** |
| Acute load, load ratio, training status | yes; [status uses VO₂max, load and HRV](https://www8.garmin.com/manuals-apac/webhelp/forerunner265series/EN-SG/GUID-6A5D6D66-1F75-45B3-9E37-3AA5C189148F-8221.html) | does not copy |
| Fitness / fatigue / form over months | not as such | **computes** |
| Time in zones | yes, with the watch's zones | **computes**, with zones valid on that date |
| Resting heart rate, sleep | yes | takes the value, **adds the usual range** |
| HRV | not expected from the fenix 6 | the same, if there is any |
| VO₂max | yes | takes it, shown as Garmin's |
| Pace at easy heart rate | not as such | **computes** |
| Longest run against the last 30 days | not as such | **computes** |
| Readiness | not through the API | does not copy |
| Stress, Body Battery | yes | takes them, shown as Garmin's |

**Why not simply use Garmin's load?** It cannot be recomputed when a threshold
changes, cannot be explained, does not exist for a *planned* workout, and may
be missing from the API. A plan needs to know what next Tuesday will cost, so
the formula must be ours.

---

## 9. Names

TrainingPeaks' [own page](https://trainingpeaks.com/about-us/) lists as
registered trademarks: *TrainingPeaks, TSS, Training Stress Score, IF,
Intensity Factor, NP, Normalized Power, VirtualCoach*. Its glossary uses
*CTL, ATL* and *TSB* without a mark, but they are that product's vocabulary
all the same. The formulas are published and can be used; only the names are
avoided. This is a plain reading, not legal advice.

| Elsewhere | Whose | In cHART | Polish (proposal) |
|---|---|---|---|
| TSS, rTSS, hrTSS | TrainingPeaks (TSS registered) | **load** | *obciążenie* |
| CTL, chronic training load | TrainingPeaks' vocabulary | **fitness** | *kondycja* |
| ATL, acute training load | TrainingPeaks' vocabulary | **fatigue** | *zmęczenie* |
| TSB, training stress balance | TrainingPeaks' vocabulary | **form** | *forma* |
| IF, Intensity Factor | TrainingPeaks (registered) | **intensity**, % of threshold | *intensywność* |
| NP, Normalized Power | TrainingPeaks (registered) | **weighted power** | *moc ważona* |
| Performance Management Chart | TrainingPeaks | **fitness chart** | *wykres formy* |
| VDOT | Daniels' brand | **race fitness** | *forma startowa* |
| XSS, fitness signature | Xert | not used | – |
| Training Status, Training Readiness, Body Battery | Garmin | only as "Garmin's …" | – |
| TRIMP, HRV, VO₂max, RPE, critical speed | common scientific terms | fine as they are | – |

*Kondycja, zmęczenie* and *forma* match the requirements.

---

## 10. For the owner

Everything has a default; answer only what should differ.

**M1. Load from heart rate for every sport?**
- **A. Yes, with pace or power only as a fallback.** One scale everywhere.
- B. Pace for running, heart rate for the rest. Fairer to intervals; wrong on
  trails and in heat, and needs a current threshold pace.

**Recommended: A.** B can be added later beside it and compared.

**M2. Will you enter how hard a workout felt?**
- **A. Only for strength and activities without heart rate.**
- B. For every one. A few seconds each; a good check on the watch.
- C. Never. Strength then counts for too little.

**Recommended: A.** First check whether the effort entered on the watch comes
through the API; then B costs nothing.

**M3. A threshold test?**
- **A. Start with Garmin's estimate; do the 30-minute test when convenient.**
- B. Test first.

**Recommended: A.** Changing the threshold recomputes everything, so nothing
is lost by starting.

---

## 11. How sure this is

- Checked in the papers themselves: the studies on ACWR, injuries, HRV, sleep, HRV-led
  training, fitness-fatigue models and the TRIMP formula. For the others the
  abstract or a summary was read, not the whole paper.
- **From general knowledge of the field, without a source checked here:** the
  field test, the talk test, the lower threshold on a bike and the 88% in §7,
  the error of 220 − age, the causes of a raised resting heart rate, half a
  standard deviation as the HRV band, and the pace load formula in §2.1. Check
  before building on them.
- Most validation studies are small, and most used other or older watches than
  the owner's. The HRV one used a fenix 6.
