# cHART — requirements

The owner's own fitness tracker and training planner: the third app of the
suite, beside delFIN and belFER.

Written 2026-12-31, before any feature exists, and brought in line with the
owner's answers of 2027-01-01. `ROADMAP.md` sequences the work;
`OPEN_ITEMS.md` holds the questions and the answers. A number such as **(Q5)**
is the question a requirement rests on.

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
3. **Structure.** A plan for running and cycling, and an honest view of what
   was planned against what was done.
4. **An answer for today**, when the day allows something other than the plan.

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
- **Desktop first.** Today, the "what now?" assistant and the calendar must
  work well on a phone (Q16), which reaches them only at home.
- **Every sport is recorded and counts** towards fitness: running, cycling,
  hiking, volleyball and the rest. **Running and cycling can be planned**, both
  from the start (Q2).
- **Devices:** a Garmin fenix 6 and an HRM-Pro chest strap; no power meter
  (Q4). The watch gives wrist heart rate, sleep stages, stress, Body Battery
  and blood oxygen, but no HRV status.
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
| Am I recovering? | Resting heart rate and sleep, each **against the owner's own recent normal**; stress and Body Battery as Garmin gives them | Garmin |
| Is it paying off? | Pace at a given heart rate on easy runs; best times over a distance (UC-24). Running only: cycling would need a power meter | Computed |

The headline is the **fitness / fatigue / form** chart (Q13). HRV joins the
recovery row if Garmin turns out to return it for this watch (ARCHITECTURE
§10); nothing may depend on it. Rules for all of them:

- Every number can be explained: which activities went into it, and which
  formula.
- An activity without heart rate is not silently counted as zero load. It
  gets an estimate marked as one, or is reported as missing.
- The formulas are recommended in `research/METRICS.md` and must be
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
Load the account archive for the old history, and sign in to Strava so that new
activities, titles and descriptions follow by themselves (Q6, once Q22 is
answered).
*Then* Settings shows what was imported, by which way and when.

**UC-3 — Import the history**
Start a first import of everything there is, activities and daily health data
(Q7). What Garmin's API no longer returns comes from its account export
(UC-6).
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
count it once. Garmin supplies the numbers, Strava the title and description
(Q8).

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
*Then* sleep, steps, resting heart rate and stress are charted with the
owner's usual range. Days without data are gaps, not zeros.

**UC-25 — Follow weight**
Type it in, or let it come from Garmin where there is a value (Q11).
*Then* it is shown over time. A typed value wins over Garmin's for the same
day, and can be deleted.

**UC-24 — See whether training pays off**
Choose a period.
*Then* three trends are shown, independent of load: pace at a given heart
rate on easy runs, best times over a distance (the event's, if there is one),
and Garmin's VO₂max.
A computed point leads to the activity behind it; VO₂max is marked as
Garmin's estimate. With too few runs to tell, the app says so.

**UC-14 — Set zones and thresholds**
Take heart-rate zones from Garmin or enter one's own (Q15), with the date
they apply from, for running and cycling separately where they differ.
*Then* load and time in zones use the values valid on each activity's date.

### Calendar

**UC-15 — See a month**
*Then* each day shows its activities and planned workouts, and each week its
totals. It works on a phone.

**UC-16 — See a week**
*Then* each day shows workouts in detail, with sleep and recovery beside
them.

### Planning

**UC-17 — Set a goal**
General fitness, the usual case, or an event the owner has signed up for
(sport, distance, date, optionally a target time) (Q3).
*Then* the plan and the dashboard count towards it. Signing up for an event
rebuilds the weeks ahead and leaves the past alone.

**UC-18 — Pick a planning method**
Read in Settings, in plain words, what each offered method asks for and whom it
suits, and choose one: at least **Pyramid** (the default), **80/20**
(polarized) and a **threshold-heavy** one (Q9).
*Then* the choice can be changed later without losing what was done.

**UC-19 — Build a plan**
Give the goal, the method, the sports, the days available and the longest
session on each (Q14).
*Then* a plan of weeks and workouts, runs and rides, is generated, starting
from the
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

### What now?

**UC-26 — Ask what to do now**
Say what today allows: the time there is, the terrain, the equipment, how one
feels. For example: cold, an hour, flat, only running shoes.
*Then* cHART proposes the run or ride that uses it best, from the plan, the
recent load and the weather (Open-Meteo, for the town set in Settings), and
says why. Without a plan or a forecast it still answers, and says what it did
not know. When nothing sensible fits, it says so. It works well on a phone.

It starts as a form and rules. The part that understands the request sits
behind an interface, so that a local small language model or Codex can take it
over later (Q19). The design is in [ASSISTANT.md](ASSISTANT.md).

---

## 5. Data sources

Checked on 2026-12-31 and 2027-01-01. `ARCHITECTURE.md` decides how to use
them; this section records what limits the requirements.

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

**The owner chose the API** (Q6); the account archive fills the old history.
The API has [new terms since 1 June
2026](https://www.strava.com/legal/api_policy). As written, they do not fit
what cHART is for:

| Policy | Says | Against |
|---|---|---|
| 3.3 | small apps are subject to a paid Strava subscription | nothing: the owner already pays |
| 6.2 | data may not be kept longer than seven days | a history over years |
| 5.4 | no processing for analytics, no combining with other customer data | fitness metrics, merging with Garmin |
| 5.3 | no use with AI applications | a language model behind the assistant, later |

These sections make no exception for one person's own data. This is a plain
reading, not legal advice. The owner confirms the risk before phase 4 (Q22,
`decisions/0006`). Access can also be withdrawn, so cHART must be **complete
without the Strava API**. Little would be lost: activities
recorded on the watch are in Garmin first. Strava adds titles, descriptions
and workouts recorded without the watch.

### 5.3 Open-Meteo: the weather

Needed by the dashboard, the assistant and the Today page. [Open-Meteo](https://open-meteo.com/en/terms)
is free for non-commercial use without a key, under 10,000 calls a day, and its
data is CC BY 4.0, so the app names the source. Its server logs may hold
coordinates and are deleted after 90 days, by its own account. cHART therefore
sends rounded coordinates of the town and nothing else, except when the owner
looks the town up in Settings: the name typed there goes to Open-Meteo's
search for places. When it does not answer, everything but the weather works.

---

## 6. Privacy

Health data is treated like delFIN's finance data.

- It stays on the home lab: no analytics, and no sending to an outside AI
  model (Q19). The sources are only read from.
- The one other service is Open-Meteo, which gets the town's name when it is
  looked up, its rounded coordinates after that, and no health data (§5.3).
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
- Changing anything in Garmin or Strava. Sending planned workouts to the
  Garmin calendar is a possible later exception; the official API cannot.
- Plans for sports other than running and cycling (Q2).
- Medical advice, diagnosis, injury prediction.
- Nutrition (Q11).
- Segments and route planning.
- A native phone app; notifications.
