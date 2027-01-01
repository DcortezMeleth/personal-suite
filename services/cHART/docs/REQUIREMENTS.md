# cHART — requirements

The owner's own fitness tracker and training planner: the third app of the
suite, beside delFIN and belFER.

Written 2026-12-31, before any feature exists. `ROADMAP.md` sequences the
work; `OPEN_ITEMS.md` holds the questions only the owner can answer. Where a
requirement rests on an answer that is still open, it says so as **(Q5)**,
the number of the question, and assumes the recommended answer.

---

## 1. Context

### 1.1 Why cHART exists

The training data already exists, in two places. The watch sends everything
to Garmin Connect, and Garmin passes the activities on to Strava. Neither
place does all of what the owner wants:

1. **One history.** The same workout is in both services; it should be seen
   and counted once.
2. **Fitness over time**, next to the sleep, steps and heart rate that
   explain it.
3. **Structure.** A plan towards a goal, and an honest view of what was
   planned against what was done.

### 1.2 Goal

Opening cHART answers three questions without any typing:

- *Am I getting fitter?*
- *Am I rested enough for what comes next?*
- *What should I do today, and how is the plan going?*

### 1.3 Principal risk

**The data belongs to somebody else's service.** Access can be withdrawn,
priced or restricted, and in 2026 both services changed theirs (§5).
Therefore:

- what is imported is stored here, and the app keeps working on it when a
  source stops answering;
- each source sits behind its own interface, so replacing one does not touch
  the dashboard, the calendar or the plan;
- importing files by hand is always possible as a way in.

---

## 2. Scope, users, deployment

- **One user: the owner.** No accounts, roles or sharing, and no login
  beyond what the other apps have.
- **Home lab, LAN only**, like delFIN and belFER (Q12). Nothing on the
  internet can call cHART, so it asks the sources for new data on a
  schedule instead of being notified.
- **Language: Polish** (Q10).
- **Desktop first**; today's workout and the calendar must also be readable
  on a phone (Q16).
- Weeks start on Monday. Metric units.

---

## 3. What "fitness level" means here

There is no single true number, so cHART does not invent a score. It shows
a few numbers that answer different questions, each with its trend. **The
trend matters more than the value**: watch estimates and heart-rate-based
load are too rough to read as absolutes.

| Question | Number | Comes from |
|---|---|---|
| How much have I trained? | **Load** of each activity, and hours and distance per week and sport | Computed, from heart rate and duration |
| Am I getting fitter? | **Fitness** (*kondycja*): load averaged over about six weeks | Computed |
| Am I tired? | **Fatigue** (*zmęczenie*): load averaged over about a week | Computed |
| Am I ready to perform? | **Form** (*forma*): fitness minus fatigue | Computed |
| Does an independent estimate agree? | VO₂max trend | Garmin |
| Am I recovering? | Resting heart rate, HRV and sleep, each **against the owner's own recent normal** | Garmin |
| Is it paying off? | Pace at a given heart rate on easy runs; best times over the goal's distance (UC-24) | Computed |

The headline is the **fitness / fatigue / form** chart (Q13). Rules for all
of them:

- Every number can be explained: which activities went into it, and which
  formula.
- An activity without heart rate is not silently counted as zero load. It
  gets an estimate marked as one, or is reported as missing.
- The formulas are chosen in the metrics research (issue #7) and must be
  replaceable: changing one recomputes the whole history.
- Names are plain words. Trademarked ones (TSS, CTL and the like) are not
  used in the interface.
- **Not medical advice.** The app shows trends; it does not diagnose.

---

## 4. Use cases

The issue that builds a use case turns its *Then* into tests.
Numbers are never reused or changed, so later ones stand out of order.

### Connecting and importing

**UC-1 — Connect Garmin**
Create a personal API key in Garmin Connect and put it in the server's
configuration.
*Then* Settings shows Garmin as connected, when it last synchronised, and
when the key expires.

**UC-2 — Connect Strava**
Bring in what exists only on Strava, by the route chosen in Q6.
*Then* Settings shows what was imported and when.

**UC-3 — Import the history**
Start a first import reaching back as far as Q7 says.
*Then* progress is visible, an interrupted import continues where it
stopped, and running it twice adds nothing twice.

**UC-4 — Stay up to date**
Do nothing.
*Then* a new activity appears within an hour of reaching Garmin Connect; a
"sync now" button brings it at once.

**UC-5 — Learn that a connection broke**
A key expires, or a source refuses or changes its answers.
*Then* the app says which source, since when and what to do. Data already
imported stays visible, and the missed days are fetched after the repair.

**UC-6 — Import a file by hand**
Upload a FIT file, or the archive a service lets its user download.
*Then* its activities are treated like any others, including UC-8.

**UC-23 — Delete what came from one source**
Choose a source in Settings and confirm.
*Then* its records, files and daily values are gone, and it is not read again
until the owner reconnects it. An activity that another source also recorded
stays, with that source's values. Totals, load and fitness are recomputed.

### Activities

**UC-7 — See one list of activities**
Browse and filter by sport and date.
*Then* every workout is there once, with badges for the sources it came from.

**UC-8 — Have duplicates merged**
The same workout arrives from two sources, or from two devices.
*Then* it is one activity, linked to every source record. Totals and load
count it once. Which source supplies which field follows Q8.

**UC-9 — Correct a merge**
Split two workouts merged by mistake, or join two that were missed.
*Then* the correction survives every later synchronisation.

**UC-10 — Look at one activity**
Open it.
*Then* it shows the summary, heart rate and pace over time, time in zones,
laps, its load, and the source records behind it.

**UC-11 — Leave an activity out of the metrics**
Mark one as wrong (watch left running, broken heart-rate reading).
*Then* it stays in the list but no longer affects totals or fitness.

### Fitness and health

**UC-12 — See the fitness dashboard**
Open the app.
*Then* one screen shows fitness, fatigue and form over months, weekly volume
by sport, recovery against normal, the last activities and today's workout.

**UC-13 — Follow sleep, steps and heart rate**
Choose a period.
*Then* sleep, steps, resting heart rate and HRV are charted with the owner's
usual range. Days without data are gaps, not zeros.

**UC-24 — See whether training pays off**
Choose a period.
*Then* three trends are shown, independent of load: pace at a given heart
rate on easy runs, best times over the goal's distance, and Garmin's VO₂max.
A computed point leads to the activity behind it; VO₂max is marked as
Garmin's estimate. With too few runs to tell, the app says so.

**UC-14 — Set zones and thresholds**
Take heart-rate zones from Garmin or enter one's own (Q15), with the date
they apply from.
*Then* load and time in zones use the values valid on each activity's date.

### Calendar

**UC-15 — See a month**
*Then* each day shows its activities and planned workouts, and each week its
totals.

**UC-16 — See a week**
*Then* each day shows workouts in detail, with sleep and recovery beside
them.

### Planning

**UC-17 — Set a goal**
A race (distance, date, optionally a target time) or general fitness (Q3).
*Then* the plan and the dashboard count towards it.

**UC-18 — Pick a planning method**
Read in plain words what each offered method asks for and whom it suits, and
choose one. The methods come from issue #7.
*Then* the choice can be changed later without losing what was done.

**UC-19 — Build a plan**
Give the goal, the method, the days available and the longest session on
each.
*Then* a plan of phases, weeks and workouts is generated, starting from the
load actually carried in recent weeks rather than from an ideal.

**UC-20 — Adjust the plan by hand**
Move, change, add or remove a workout.
*Then* the week's load is updated and a risky jump is pointed out. The app
warns; it does not refuse.

**UC-21 — See planned against done**
*Then* each planned workout is matched to the activity that fulfilled it and
marked done, partly done, missed or replaced. The match can be corrected.

**UC-22 — Catch up after missed training**
Workouts were missed through illness, travel or a change of plan.
*Then* the app proposes how to continue, shows what would change, and
changes nothing until the owner accepts (Q18).

---

## 5. Data sources

Checked on 2026-12-31. The architecture (issue #6) decides how to use them;
this section records what limits the requirements.

### 5.1 Garmin: the main source

**Garmin now has an official API for individuals**, which the first issues
did not know about. The owner of a Garmin account creates a key for their own
data; Garmin describes no application or approval step
([overview](https://developer.garmin.com/gc-developer-program/overview/),
[FAQ](https://developer.garmin.com/gc-developer-program/personal/personal-faq/)).

- **Covers what cHART needs.** [Garmin's own
  client](https://github.com/garmin/connect-personal-api-python) reads
  activities and their original files, sleep, steps, daily heart rate, HRV,
  stress, Body Battery, VO₂max, heart-rate zones and weight. It has no call
  for training readiness.
- **Allows the use.** The FAQ calls derived metrics and training
  recommendations from one's own data "consistent with the intended purpose",
  if personal and non-commercial, and leaves storing the data to the user.
- **Limits.** Reading only: it cannot send workouts to the watch. The key
  lasts at most a year and is renewed by hand. Rate limits exist but are not
  published, and neither is how far back it reaches. Some fields shown in
  Garmin Connect may be missing.

The unofficial route is no longer needed and is the weaker one: a widely used
login library for it was
[abandoned in March 2026](https://github.com/matin/garth/discussions/222)
after Garmin changed its login.

### 5.2 Strava: an addition

The Strava API has [new terms since 1 June
2026](https://www.strava.com/legal/api_policy). As written, they do not fit
what cHART is for:

| Policy | Says | Against |
|---|---|---|
| 3.3 | small apps are subject to a paid Strava subscription | a cost for the owner |
| 6.2 | data may not be kept longer than seven days | a history over years |
| 5.4 | no processing for analytics, no combining with other customer data | fitness metrics, merging with Garmin |
| 5.3 | no use with AI applications | asking a model about one's own training |

These sections make no exception for one person's own data. This is a plain
reading, not legal advice; the owner decides (Q6). Until then cHART must be
**complete without the Strava API**. Little should be lost: activities
recorded on the watch are in Garmin first. Strava adds titles, descriptions
and workouts recorded without the watch.

---

## 6. Privacy

Health data is treated like delFIN's finance data.

- It stays on the home lab: no analytics, no outside services, and no
  sending to an AI model (Q19).
- Routes show where the owner lives. Drawing them on a map from an outside
  tile server would reveal them, so there is no map at first (Q17).
- API keys and tokens live in `infra/.env`, never in git, never in logs, and
  never in an answer to the browser.
- **The repository is public.** Tests, mockups, documents, issues and pull
  requests use invented data only, and no screenshots of the running app.
- The owner can delete everything imported from one source (UC-23). The
  nightly backups still hold it until newer ones replace them.

---

## 7. Non-goals

- Other users, coaching other people, social features.
- Replacing the watch: no recording, no live tracking.
- Changing anything in Garmin or Strava. Sending workouts to the watch is a
  possible later exception (Q9).
- Medical advice, diagnosis, injury prediction.
- Nutrition (Q11).
- Segments and route planning.
- A native phone app; notifications.
