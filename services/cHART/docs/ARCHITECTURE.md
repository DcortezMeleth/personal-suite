# cHART — architecture

How cHART gets, stores and computes its data. Written 2026-12-31, before any
of it is built, and brought in line with the owner's answers of 2027-01-01. The
expensive choices have their own records in [decisions/](decisions/README.md).
What the owner answered, and what is still open, is in [§11](#11-questions).

What the app must do is in `REQUIREMENTS.md`; `UC-n` and `Qn` below refer to it
and to `OPEN_ITEMS.md` beside it. How load and fitness are calculated is in
`research/METRICS.md`; here is only where that happens.

**How sure we are.** Nothing here was tried against a real account. Facts come
from the services' own documents where they exist. Where only another project
reports something, the text says "one project reports", and §10 lists what to
check first.

---

## 1. In short

- **Garmin is the main source, through its official Personal API**, which
  opened to individuals in October 2026. The Scala backend calls it directly;
  no sidecar. ([0001](decisions/0001-garmin-personal-api-from-the-backend.md))
- **Strava comes in through its API, and its account archive fills the old
  history.** The API's terms, as written, forbid keeping data for more than
  seven days and combining it with other data. The owner confirms that risk
  before phase 4 (Q22).
  ([0006](decisions/0006-strava-by-api-archive-for-old-history.md))
- **One canonical activity, linked to every source record.** Strava's
  `external_id` cannot be relied on to hold Garmin's activity id, as the issue
  assumed; matching uses the FIT file's identity, then time, sport, duration
  and distance.
  ([0003](decisions/0003-one-activity-many-source-records.md))
- **Every source answer and original file is kept as received, in Postgres.**
  Activities' identities and the owner's edits are permanent; the rest is
  derived and can be rebuilt.
  ([0004](decisions/0004-keep-the-originals-in-postgres.md))
- **Load is stored per activity with the method that made it; the curves are
  computed when asked for.** Changing the method recomputes, it does not
  migrate. ([0005](decisions/0005-metrics-are-derived-and-replaceable.md))
- **The weather for the "what now?" assistant comes from Open-Meteo**, which
  is told only a town's rounded coordinates (§8). Issue #29 designs the
  assistant itself.

```mermaid
flowchart LR
  W([watch]) --> GC[Garmin Connect]
  GC -- uploads --> ST[Strava]
  GC -- "Personal API<br/>polled over HTTPS" --> SY
  GC -. "account export, by hand" .-> IM
  ST -- "API, polled<br/>(once Q22 is answered)" --> SY
  ST -. "account archive, by hand" .-> IM
  OM[Open-Meteo] -- forecast --> AS
  subgraph lab [home lab, LAN only]
    subgraph be [chart-backend]
      SY[sync] --> RAW
      IM[file import] --> RAW
      RAW[store originals] --> MA[match and merge]
      MA --> LO[load per activity]
      LO --> API[HTTP API<br/>curves folded here]
      LO --> AS[assistant: rules]
      AS --> API
    end
    DB[(Postgres<br/>schema chart)]
    be <--> DB
    API --> FE[chart-frontend]
  end
```

---

## 2. Garmin

### 2.1 The options

| | Personal API | Business programme | Unofficial API | Account export | Files from the watch |
|---|---|---|---|---|---|
| **For whom** | a person, own data | organisations with many users | nobody; it is the apps' own API | anyone | anyone |
| **Getting in** | create a key in Garmin Connect | apply, wait for approval | e-mail, password, MFA code | request it, wait for an e-mail | USB cable |
| **Delivery** | we ask | Garmin calls a public URL | we ask | one large ZIP, uploaded by hand | copied by hand |
| **Activities, FIT files** | yes | yes | yes | yes | yes |
| **Steps** | yes | yes | yes | yes | defined in FIT; not confirmed in files |
| **Sleep** | yes | yes | yes | yes | stages |
| **Resting HR** | yes | yes | yes | yes | defined in FIT; not confirmed in files |
| **HRV** | yes | reported, not confirmed | yes | yes | yes |
| **Stress, Body Battery** | yes | yes | yes | daily values | yes |
| **VO₂max** | in the specification; not confirmed (§10) | yes | yes | yes | defined in FIT; not confirmed in files |
| **Training status** | **no** | not among the listed types | yes | yes | no FIT message for it |
| **Training readiness** | **no** | sources disagree | yes | yes | seen, undocumented |
| **Send workouts to the watch** | no | yes (Training API) | yes | no | copy a file |
| **How often it breaks** | too new to know | – | often; see below | rarely; format undocumented | rarely |
| **Terms** | meant for this | not for one person | not a permitted interface | fine | fine |
| **Effort** | small | large | medium, plus a Python sidecar | medium once, then manual for ever | medium, and manual after every workout |

Where the table's less obvious answers come from:

- **Business programme.** Garmin shows the current field lists only to
  approved members, so they cannot be checked. A
  [study of the Health API specification 2.9.6](https://github.com/antsal06/wearable-api-field-guide/blob/main/providers/garmin.md)
  lists its data types: VO₂max is in "User Metrics", resting heart rate in the
  daily summary; training status and readiness are in none, and HRV is known
  only from third parties. One
  [vendor](https://sahha.ai/blog/garmin-developer-program-paused/) says
  readiness is delivered.
- **Account export.** One project
  [described its own export](https://github.com/Wewoc/Garmin_Local_Archive/blob/main/src/docs/REFERENCE_GARMIN_EXPORT.md)
  file by file: `MetricsMaxMetData` has VO₂max, `TrainingHistory` training
  status, `TrainingReadinessDTO` readiness.
- **Files from the watch.** Garmin's
  [FIT profile](https://github.com/garmin/fit-python-sdk/blob/main/garmin_fit_sdk/profile.py)
  defines messages for steps, sleep stages, HRV status, stress, resting heart
  rate and VO₂max, but none for training status or readiness. Which of them a
  watch writes depends on the model. The project above found stress, Body
  Battery, sleep, HRV and (in undocumented messages) readiness in the daily
  files its watches had uploaded; it does not report steps, VO₂max or resting
  heart rate there.

**Recommended: the Personal API, with files as the fallback**
([0001](decisions/0001-garmin-personal-api-from-the-backend.md)).

**Personal API.** Garmin describes it as being for
["developers, hobbyists, data enthusiasts"](https://developer.garmin.com/gc-developer-program/personal/personal-faq/)
building personal applications. The same FAQ says that computing metrics and
training recommendations from one's own data is "consistent with the intended
purpose", if personal and non-commercial.

**Business programme.** [Starter](https://developer.garmin.com/gc-developer-program/overview/)
access delivers by push only, without historical data. Both rule it out for an
app with no public address and one user.

**Unofficial API.** Open-source clients sign in the way Garmin's phone app
does and call the API behind it.

- *How login works now*, in
  [python-garminconnect](https://github.com/cyberjunky/python-garminconnect):
  e-mail and password (and an MFA code) give a one-time ticket, which is
  exchanged at `diauth.garmin.com` for an access and a refresh token. The
  tokens renew themselves until Garmin refuses the refresh token; then
  somebody must log in again.
- *How often it breaks*: `garth`, the login library most clients used, worked
  for over two and a half years and was
  [abandoned in March 2026](https://github.com/matin/garth/discussions/222)
  when Garmin changed its login. Its successors met
  [rate limits at login](https://github.com/cyberjunky/python-garminconnect/issues/344)
  and [rejected tokens in June](https://github.com/cyberjunky/python-garminconnect/issues/369).
  The client is well kept, with six releases between October and December
  2026, which also shows how much keeping it needs.
- *Risk*: it holds the owner's Garmin password or a token as strong as one,
  for a use Garmin has not offered. It remains the only way to training
  readiness and to sending workouts to the watch.

**Account export.** Garmin's
[export](https://www.garmin.com/account/datamanagement/) holds the uploaded
activity files and health data. Runalyze
[imports](https://runalyze.com/changelog) sleep, weight, resting heart rate
and HRV from it, so it can fill in years the API does not return (§6.2). A
trap: its `restingHeartRate` is a seven-day average; the day's value is
`currentDayRestingHeartRate`.

**Files from the watch.** The only way that does not go through Garmin's
servers. Newer watches connect as an
[MTP device](https://github.com/tcgoetz/GarminDB/discussions/156), which macOS
needs extra software for. Useful for a single lost workout, not as a routine.

### 2.2 Using the Personal API

The [specification](https://developer.garmin.com/gc-developer-program/personal/swagger-docs/)
lists 28 read-only endpoints. Garmin's
[Python client](https://github.com/garmin/connect-personal-api-python)
(Apache 2.0) is a good reference to read; cHART does not run it.

```mermaid
sequenceDiagram
  actor O as owner
  participant G as Garmin Connect
  participant B as chart-backend
  O->>G: create a key (30 days to 1 year)
  O->>B: key in infra/.env
  B->>G: POST …/personal-api-key/token<br/>Authorization: ApiKey …
  G-->>B: access token, valid 24 h
  loop every sync
    B->>G: GET … Authorization: Bearer …
    G-->>B: JSON, or a ZIP with the original file
  end
  Note over B,G: there is no refresh token:<br/>exchange the key again
```

| We need | Endpoint | Longest range |
|---|---|---|
| Activity list with summaries | `/activitylist-service/activities/search/activities` | paged, 99 by default |
| One activity, with its last change | `/activity-service/activity/{id}` | one |
| Original file | `/download-service/files/activity/{id}` | one (ZIP) |
| Steps, resting HR, stress, Body Battery | `/usersummary-service/v2/dailysummaries` | 1 year |
| Sleep | `/sleep-service/sleep/dailySleepSummariesByDate` | 31 days |
| HRV | `/hrv-service/hrv/daily/{from}/{to}` | not stated |
| VO₂max | `/metrics-service/metrics/maxmet/daily/{from}/{to}` | not stated |
| Weight | `/weight-service/weight/all/{from}/{to}` | 364 days |
| Blood oxygen | `/wellness-service/wellness/daily/spo2acclimation/{date}` | one day |
| Heart-rate zones | `/biometric-service/heartRateZones/v2` | – |

**As built** (`hart.garmin`). The token is kept in memory and exchanged anew an
hour before it lapses, or once when Garmin rejects it early. "Connected" means
that the key gave a token and the token could read the list of activity types,
which says nothing about the owner. A Garmin that is down, or asks to slow down,
is reported apart from a refused key, because only the latter needs a new one.
The pause after a 429 (§6.3) is kept in memory and holds back every request,
so neither opening Settings nor its button can cut it short; a restart does.
How the owner connects it: [GARMIN.md](GARMIN.md).

Things a first client would trip over:

- The token answer is the bare token as text, not JSON, and asking for JSON is
  refused, [one project reports](https://github.com/jakeBringetto/homebase/blob/main/docs/garmin-api.md).
- `restingValue` in the daily summary is "the absolute minimum if no resting
  value is available", says the specification. A day the watch was hardly worn
  therefore has a wrong resting heart rate. It is trusted only when that
  night also has sleep data.
- The same project saw sleep rows with every field empty, and HRV averages
  still set on nights without a measurement. Both are "no data", never zero.
- **Files may be incomplete.** Runalyze reports that Garmin
  [removes undocumented fields](https://runalyze.com/changelog) (VO₂max
  estimate, recovery time, performance condition) from files it delivers to
  partners. Whether this applies to personal keys
  [is not known](https://the5krunner.com/2026/10/22/garmin-personal-api/).
  Heart rate, pace, power and laps are documented fields.

### 2.3 Why no sidecar

The API is plain HTTPS with one header, and http4s' client is already a
dependency. The original files are FIT, a binary format, and Garmin publishes
its [Java SDK](https://github.com/garmin/fit-java-sdk) on Maven Central
(`com.garmin:fit`), which Scala calls directly. A Python container would add
an image, a second deployment and an internal API to save about a hundred
lines of client code. Only the unofficial API would justify one.

The SDK has [its own licence](https://github.com/garmin/fit-java-sdk/blob/main/LICENSE.txt):
free to use, not to be passed on. Bazel downloads it; it is never committed,
and the images are not published.

---

## 3. Strava

Decision: [0006](decisions/0006-strava-by-api-archive-for-old-history.md).

### 3.1 The API, for what is new

What the API offers is well documented:

| | |
|---|---|
| **Login** | [OAuth 2](https://developers.strava.com/docs/authentication/): the browser is sent to Strava and back with a code, and the backend exchanges the code. Only the browser follows the redirect, so a LAN-only host name works if it is the application's callback domain; `localhost` is always allowed. |
| **Tokens** | access 6 hours; the refresh token can change at every renewal, and only the newest is valid |
| **Scopes** | `activity:read_all`; plain `activity:read` leaves out private activities and data in privacy zones. The user may untick scopes, so the granted ones must be checked. |
| **Limits** | [read requests](https://developers.strava.com/docs/rate-limits/): 100 per 15 minutes and 1,000 a day; a new application serves one athlete, its owner |
| **Data** | activity summary, laps, and streams: time, position, distance, altitude, speed, heart rate, cadence, power, temperature. No sleep, steps, HRV, and no original file. |
| **Webhooks** | [need a callback](https://developers.strava.com/docs/webhooks/) that Strava can reach, answering within two seconds |
| **Changing** | [new base address](https://developers.strava.com/docs/changelog/) `api-v3.strava.com`, available from 4 January 2027 |

**Polling or webhooks.** The home lab has no public address, so webhooks
would mean publishing an endpoint through a tunnel. For one athlete, polling
twice an hour costs about 50 of the 1,000 daily requests. Polling is enough;
what it gives up is hearing of deletions, which needs a periodic re-read. Each
round re-reads the last seven days, so a title changed in that time arrives.

**The open risk is the terms, not the technique.** The
[API policy](https://www.strava.com/legal/api_policy) in force since 1 June
2026 says:

| Section | Text | Against |
|---|---|---|
| 6.2 | "You may not retain Strava Data in your cache for longer than seven (7) days." | a history over years |
| 5.4 | "You may not combine Strava Data with other customer data", nor process it "for the purposes of analytics" | merging with Garmin; fitness curves |
| 5.3 | no use in connection with "any AI Application" | a language model behind the assistant, later |
| 3.3 | small applications are "subject to subscription requirements" | nothing: the owner already pays |

It makes no exception for one's own data in one's own application. This is a
plain reading, not legal advice. The owner chose the API (Q6) and still has to
confirm this risk (Q22); until then nothing calls it. Should the access end,
only the polling stops: what is stored stays, and the archive remains.

### 3.2 The archive, for old history

The same policy does not touch the archive: each user has the right to export
their own data "through the Bulk Data Export Tool", and "nothing in this
Agreement is intended to limit or condition that" (section 6.6).

The [archive](https://support.strava.com/en-us/articles/15401919) is requested
in the account settings and arrives as a link by e-mail. By the accounts of
tools that read it, it holds `activities.csv` (title, description, type, date,
file name) and a folder of the
[original uploaded files](https://runalyze.com/changelog). That is better than
the API for matching: an activity that came from Garmin should bring the same
FIT file Garmin has (§4, §10).

On its own it would bring new titles only with the next archive, which is why
it fills the old history and the API brings what is new. Both write records of
the source `strava` under Strava's activity id, so an activity that came both
ways is one record (§4.2, rule 2). It keeps the file from the archive.

Two traps. The column headers are
[in the account's language](https://flaviocopes.com/apps/archive-organizer-for-strava/),
so the importer maps headers per language and refuses an unknown one rather
than guess. File names are not activity ids; `activities.csv` links the two.

The API is one more source behind the same interface as Garmin: OAuth as above,
polling, and the refresh token stored as in §8.

---

## 4. One activity from several records

Decision: [0003](decisions/0003-one-activity-many-source-records.md).

### 4.1 Why not `external_id`

The issue assumed that a Strava activity uploaded by Garmin carries Garmin's
activity id. It carries *an* id:

- Current values look like `garmin_ping_` followed by twelve digits; older
  ones began with `garmin_push_`.
- Two projects say the number is **not** the activity id:
  [hevy2garmin](https://github.com/drkostas/hevy2garmin/issues/655) found, on
  real data, a push-notification id that "never matches", and
  [garmin-mcp](https://github.com/justmytwospence/garmin-mcp/blob/main/docs/strava-sync.md)
  pairs by start time for this reason.
- Other projects treat it as the activity id, but none found shows a check.

So `external_id` is at most a hint that Garmin was the uploader. It is never
a key.

### 4.2 Matching

A new source record is tried against these rules, in order; the first that
answers wins.

| # | Rule | Result |
|---|---|---|
| 1 | The owner joined or split these records before | do as they said |
| 2 | Same source and same id | the same record, updated |
| 3 | Same original file: equal SHA-256, or equal FIT `file_id` (device serial number and creation time) | **merge** |
| 4 | Start within 60 s, same sport family, elapsed time within 2 % (at least 60 s), distance within 2 % (at least 100 m) when both have one; **they overlap for at least 80 % of the longer one**; and **exactly one** candidate | **merge** |
| 5 | Rule 4 but for the overlap or the single candidate; or any two that overlap for at least 80 % of the shorter one | **suggest**; the owner decides |
| 6 | None of these | a new activity |

```mermaid
flowchart TD
  N[new or changed source record] --> C{owner's correction?}
  C -- yes --> A1[obey it]
  C -- no --> F{same file or FIT file_id?}
  F -- yes --> M[merge into that activity]
  F -- no --> T{one candidate close in start,<br/>sport, duration, distance,<br/>and overlapping?}
  T -- yes --> M
  T -- no --> O{near miss, or overlaps<br/>something by 80 %?}
  O -- yes --> S[own activity + suggestion]
  O -- no --> A2[own activity]
```

**Where the tolerances come from.** intervals.icu started with
[1 minute, 1 % of distance and 1 % of elapsed time](https://forum.intervals.icu/t/garmin-connect-strava-duplicate-handling/2325).
Its developer called that strict on purpose and later considered overlap
instead. One project found Garmin's and Strava's
[start times equal to the second](https://github.com/jakeBringetto/homebase/blob/main/docs/garmin-api.md)
and distances to the metre. 2 % leaves room for a second device. They are
constants in one place, to be tuned on real data.

**Strava's API sends no original file**, so its records skip rule 3 and rest on
rule 4. Rule 3 works for the archive.

**A wrong merge is worse than a missed one.** A missed merge is visible as two
entries on one day; a wrong one silently hides a workout. Hence rule 5
suggests and never merges. The overlap in rule 4 protects short workouts: two
45-second intervals recorded 50 seconds apart pass every other test, but they
do not overlap, so they are two. An hour recorded twice, a minute apart,
overlaps by 98 %.

Rules 3 and 4 also only suggest when both activities already fulfil a planned
workout, since joining them would have to drop one (§4.4).

Special cases:

- **Multisport.** Garmin has a parent activity and its legs (`parentId`). A
  parent is never matched with its own legs, nor one leg with another, even
  though they may share one file (rule 3). Only the legs count towards totals
  and load.
- **Time zones.** All matching is in UTC. Golden Cheetah users
  [got duplicates](https://groups.google.com/g/golden-cheetah-users/c/vuE3gPj_d7E)
  that one of them traced to local time.
- **Manual entries** have no file and often a rounded time, so rule 4 skips
  them; at most they are suggested.

### 4.3 Which source wins

| Field | First | Then |
|---|---|---|
| Start, duration, distance, ascent, calories | Garmin | FIT file, Strava |
| Heart rate, pace, power, cadence, laps, streams | FIT file from Garmin | FIT file from Strava's archive, then the API's streams |
| Sport | Garmin | Strava |
| Title | Strava, unless it is an automatic one ("Morning Run") | Garmin |
| Description | Strava | Garmin |
| Excluded from metrics, corrected title | the owner, in cHART | – |

This is the owner's answer to Q8. The merged activity is **computed from its
records** each time one of them changes, so changing a rule means re-running
it, not repairing data. What the owner edits is kept apart from it and always
wins.

### 4.4 Identity: what a merge changes

Edits, corrections and planned workouts point at an activity's id, so ids must
outlive every rebuild. An `activity` row is therefore **only an identity**;
everything computed about it is in `activity_summary` and can be thrown away.

- **Each new source record gets an identity of its own, for good.** Updating
  the record (rule 2) or rebuilding never changes it.
- **Merging sets one column**: `merged_into` on one identity points at the
  other. Neither row is deleted. The one that stays is the one with an
  owner's edit or a planned workout, otherwise the older.
- **The activity shown** is a row with no `merged_into`, computed from its own
  record and those of every identity merged into it, at any depth.
- **The owner's rows are not moved.** An edit or plan on a merged identity is
  found by following `merged_into`. If both have edited the same field, the
  one that stayed wins.
- **Splitting clears the column**, and each part has its own record, edits and
  plan back. Edits made while they were joined belong to the identity that
  stayed. If it is that one being split off, the oldest of the others takes
  over the rest.
- **One planned workout per activity.** When the owner joins two that each
  fulfil one, they choose which to keep; the other is open again, and a later
  split does not bring that link back.
- **The owner's joins and splits are remembered** as pairs of ids in
  `match_correction`, and rule 1 obeys them.

Two different operations follow. *Recomputing* rebuilds the derived tables and
never touches identities. *Matching again*, after the tolerances change, only
sets or clears `merged_into`, never against a correction. Ids survive both.

```mermaid
flowchart LR
  subgraph joined
    P1[planned workout] --> A1[activity A]
    E1[owner's title] --> B1[activity B]
    B1 -- merged_into --> A1
    G1[Garmin record] --> A1
    S1[Strava record] --> B1
  end
  subgraph split [after a split]
    P2[planned workout] --> A2[activity A]
    E2[owner's title] --> B2[activity B]
    G2[Garmin record] --> A2
    S2[Strava record] --> B2
  end
  joined -- "clear merged_into" --> split
```

---

## 5. Data model

Decision: [0004](decisions/0004-keep-the-originals-in-postgres.md). Names are
indicative; the migrations decide.

```mermaid
erDiagram
  source_record |o--|| activity : "has its own"
  source_record }o--o| source_file : "came with"
  activity |o--o{ activity : "merged_into"
  activity ||--o| activity_summary : "computed, unless merged"
  activity ||--o| activity_edit : "owner's changes"
  activity ||--o| activity_stream : has
  activity ||--o{ lap : has
  activity ||--o{ activity_load : "scored by method"
  activity ||--o{ match_correction : "joined / split, in pairs"
  wellness_raw }o--|| wellness_day : "derives"
  weight_entry |o--o| wellness_day : "typed wins"
  goal ||--o{ plan : has
  plan ||--o{ planned_workout : contains
  planned_workout |o--o| activity : "fulfilled by"

  source_record {
    text source "garmin, strava, file"
    text external_id "unique within source"
    uuid activity_id FK "never changes"
    text file_sha256 FK "may be shared"
    jsonb payload "as received"
    text payload_hash
    timestamptz fetched_at
    timestamptz gone_at "missing at the source"
  }
  source_file {
    text sha256 PK
    bytea content "original file"
    bigint fit_serial
    timestamptz fit_created_at
  }
  activity {
    uuid id PK
    uuid merged_into FK "null when shown"
    timestamptz created_at
  }
  activity_summary {
    uuid activity_id PK
    text sport
    timestamptz start_at
    date local_date
    int elapsed_s
    int moving_s
    real distance_m
    int avg_hr
    text title
  }
  activity_stream {
    int_array t
    smallint_array hr
    real_array speed
    smallint_array power
  }
  wellness_day {
    date day PK
    int steps
    int resting_hr
    int hrv_ms "only if Garmin returns it"
    int stress_avg
    int body_battery_high
    int body_battery_low
    int spo2_avg
    int sleep_s
    int sleep_score
    real weight_kg "Garmin's"
  }
  weight_entry {
    date day PK
    real weight_kg "typed by the owner"
  }
  activity_load {
    text method
    int method_version
    real value
    text basis "measured or estimated"
  }
```

**Four layers.**

| Layer | Tables | Written by | In a rebuild |
|---|---|---|---|
| Originals | `source_record`, `source_file`, `wellness_raw` | sync and import | read |
| Identities | `activity` | a new record; matching, the owner (`merged_into`) | **kept** |
| The owner's | `activity_edit`, `match_correction`, `weight_entry`, settings, goals, plans | the owner | **kept** |
| Derived | `activity_summary`, `activity_stream`, `lap`, `wellness_day`, `activity_load` | computation | emptied and refilled |

Derived tables refer to `activity`; nothing refers to them, so no foreign key
stands in the way of emptying them.

- **Several records can share one file.** Garmin's copy of a workout and the
  one in Strava's archive should bring the same one (§4.2, rule 3), and it is
  stored once, under its SHA-256. Deleting a record deletes its file only if no
  other record refers to it, in the same transaction.
- **Original files are in the database, not in a folder.** A FIT file is
  usually [a few hundred kilobytes](https://github.com/CodeWithCJ/SparkyFitness/blob/main/SparkyFitnessGarmin/personal_api.py),
  so 300 activities a year come to roughly 100 MB. In exchange there is one
  thing to back up, and the nightly dump already does it.
- **Streams are one row per activity with an array per channel**, not a row
  per second. An hour at one sample a second is 3,600 rows otherwise, and
  nothing asks for a single second.
- **`wellness_day` has one row a day, and every value may be missing.** A
  missing value is `NULL`, never 0. `day` is the calendar day Garmin gives.
  Sleep belongs to the day of waking up. Heart rate through the day is not
  fetched at first: it costs one request a day, and nothing uses it yet.
- **Weight has two places** (Q11): what the owner types is theirs and survives
  a rebuild and the deletion of Garmin's data; Garmin's value is derived. For a
  day with both, the typed one is shown.
- **Settings have a date from which they apply**: zones, threshold heart rate
  and pace, maximum and resting heart rate, optionally per sport, and where
  each came from (Garmin or entered). An activity uses the ones valid on its
  date (UC-14).
- **Plans are placeholders.** `goal`, `plan` and `planned_workout` show where
  plans attach: a planned workout has a date, a sport, targets as JSON, and
  the activity that fulfilled it. The real shape, for running and cycling, is in
  [PLANNING §6](research/PLANNING.md#6-the-plan-model).

---

## 6. Sync

### 6.1 Every day

A background fiber in the backend, not a cron job or a second container. A
Postgres advisory lock ensures that only one instance syncs. Without a key in
the environment nothing runs, so tests and the worker's checkout never call
Garmin.

| What | When | Requests a day |
|---|---|---|
| Activities of the last 7 days | every 30 minutes, day and night | about 50 |
| Daily health of the last 7 days (5 endpoints) | every 2 hours, 06:00–22:00 | about 45 |
| Blood oxygen, a request per day | last 7 days, nightly | 7 |
| Original file | once per new or changed activity | a few |
| Activities of the last 90 days | nightly | 1–2 |
| The whole activity list, for deletions | monthly | a few, that night |
| Heart-rate zones | nightly | 1 |

That is about 110 a day. Strava, once connected (step 4.4), is asked every 30
minutes too, within its own limits (§3.1). What it promises, counted from the
moment Garmin Connect has the data and while Garmin answers (§6.3):

- **an activity: within an hour, at any time of day** (UC-4). Half an hour for
  the poll, the rest for the file and the computation;
- **sleep, steps and the other daily values: within about two hours by day**;
  what arrives after the 22:00 round comes with the one at 06:00. UC-4 asks
  for no more.

A "sync now" button runs the first two rows at once.

**Why re-read seven days.** The list can only be filtered by an activity's
start date, not by when it changed, and Garmin corrects sleep and steps after
the fact. Each answer's hash is compared with the stored one, and only a
difference causes work, so running twice changes nothing.

**Deletions.** The API does not report them, so they are inferred from
absence, and only where absence means something. A Garmin record is marked as
gone at the source when all of this holds:

1. **The read was complete**: every page up to the last arrived without an
   error. Otherwise that read says nothing about deletions.
2. **The record's start lies inside the interval read**, at least a day from
   its edges. One that has aged out of the 90 days is not looked for.
3. **The same read returned an older activity**, so Garmin still serves that
   far back. A history limit (§6.2) then cannot look like a deletion.
4. It was absent from **two such reads in a row**.
5. Asked for by its id, it is **not found**.

Older deletions are found by the monthly read of the whole list, under the
same rules, so within about two months. Should one read find more than ten
candidates, none is marked and Settings asks the owner. Records from the
archive or from files are never judged this way.

A gone record stays in the database but no longer supports its activity. If
no other record does, the activity leaves the lists and totals. If the record
comes back, the mark is removed.

### 6.2 The first import

- Newest first, so the dashboard is useful within minutes. Activities are
  paged by position in the list, without dates; daily health goes backwards
  in windows as wide as each endpoint allows (§2.2).
- One request at a time, at most one every ten seconds. A year is about 40
  requests for summaries and health, plus one per activity file: for 300
  activities, about an hour. Blood oxygen is asked for day by day, 365 requests
  or another hour a year, and therefore comes last.
- The position is stored after each window, so a restart continues.
- **It ends at a boundary, never because of silence.** Everything is wanted
  (Q7). For activities the boundary is the end of the list; for daily health,
  the day of the oldest activity, or an earlier one set in Settings. Empty
  windows are passed over: they may be an injury or a year without a watch, and
  cost one request each. Only the owner can stop it early.
- A window counts as empty only if the request succeeded. A failed one is
  tried again (§6.3) and the import does not move past it.
- The oldest day that returned something, and long empty stretches, are
  shown, so that the owner can tell a break from a limit.

**It may not reach far back.** Garmin does not publish a limit. One project
[got nothing older than 365 days](https://github.com/jakeBringetto/homebase/blob/main/docs/garmin-api.md),
and could not tell a limit from the start of the account's data. If there is
one, older years come from Garmin's account export through the file import
(UC-6), activities in step 1.6 and daily health in 3.1. An activity the API
already brought is recognised by its Garmin id or its file (§4.2).

### 6.3 When something fails

| Answer | What happens |
|---|---|
| 401 on a data request | exchange the key once more and repeat; if it fails again, as the next row |
| 401 or 403 on the key exchange | **stop**, status "key refused", say what to do; no retries until the key changes or the owner presses "try again" |
| 429 | wait as long as `Retry-After` says, otherwise 15 minutes, doubling up to 6 hours |
| 5xx, timeout | three attempts with growing pauses, then the next round |
| An answer we cannot read | store it raw, mark the record unreadable, go on with the others |

Garmin publishes no numeric limits and says they
[may change](https://developer.garmin.com/gc-developer-program/personal/personal-faq/),
so the client is slow on purpose and obeys refusals.

```mermaid
stateDiagram-v2
  [*] --> not_configured
  not_configured --> connected: key set, token received
  connected --> waiting: 429 or repeated 5xx
  waiting --> connected: pause over
  connected --> refused: key expired or revoked
  refused --> connected: new key
  note right of refused
    imported data stays visible;
    missed days are fetched afterwards
  end note
```

**The key expires at least once a year.** Garmin e-mails about a week before.
The API does not return the date, so it goes into the environment beside the
key, and Settings warns 14 days ahead (UC-1, UC-5). After a gap, sync starts
from the last successful day instead of seven days back.

---

## 7. Metrics

Decision: [0005](decisions/0005-metrics-are-derived-and-replaceable.md).

```mermaid
flowchart LR
  A[activity + streams] --> L
  S[zones and thresholds<br/>valid on that date] --> L
  L["LoadMethod<br/>(issue #7 picks it)"] --> T[(activity_load<br/>method, version, value, basis)]
  T --> D[load per day]
  D --> F["FitnessModel<br/>fold over days"]
  F --> C[fitness, fatigue, form]
  P[planned workouts] -. later: projection .-> D
```

- **Load per activity is computed in the backend and stored**, with the name
  and version of the method. It needs the streams, so it is too slow to do on
  every page view.
- **The curves are not stored.** They are a running calculation over one
  number a day: ten years are about 3,650 steps, done on request. There is
  nothing to go stale, and a planned future uses the same function.
- **Swapping the method** means a new implementation of `LoadMethod`. Loads
  are computed under the new name beside the old ones; when all are done, a
  setting switches over. Two methods can be compared before that.
- **What triggers a recompute**: a changed activity, a merge or split, an
  exclusion, or new thresholds (from the date they apply).
- **No heart rate is not zero load.** The method returns a value with its
  `basis` (measured or estimated), or "cannot tell", which the dashboard
  reports.
- **Garmin's own numbers** (training effect, activity load, VO₂max) stay in
  the originals and are shown as Garmin's. They are not mixed into our
  curves: the formula is not public, and the field may be empty. One project
  found activity load and VO₂max
  [null on every run](https://github.com/jakeBringetto/homebase/blob/main/docs/garmin-api.md).

---

## 8. Privacy and secrets

| What | Where | Leaves the house? |
|---|---|---|
| Garmin key and its expiry date | `infra/.env` as `CHART_GARMIN_API_KEY`, `CHART_GARMIN_API_KEY_EXPIRES` | to Garmin's token address only |
| Garmin access token | memory only; replaced daily | to Garmin only |
| Health data, routes, original files | Postgres, schema `chart` | no |
| Strava client id and secret | `infra/.env`, under `CHART_STRAVA_…` | to Strava only |
| Strava refresh token | Postgres, encrypted with a key from `infra/.env` | to Strava only |
| Strava archive | read once, not kept; its activity files and titles are stored | no |
| The town for the weather | Postgres, with the settings | its rounded coordinates, to Open-Meteo |

- **Outgoing traffic** goes to three services and no others: Garmin
  (`personal.connectapi.garmin.com`), Strava (its API and its login, from step
  4.4) and Open-Meteo (`api.open-meteo.com`, from step 6.1). No analytics, map
  tiles, fonts or AI service.
- **Open-Meteo** needs no key, and learns rounded coordinates and the home's
  public address. Its [terms](https://open-meteo.com/en/terms) say that logs
  may hold coordinates and are deleted after 90 days. No health data goes
  there.
- **Logs** hold endpoint, status, duration and counts. Never a payload, a key
  or a token, also not inside an exception's text.
- **The browser** never receives the key, only whether there is one.
- **Original files contain routes**, and so the owner's address. The app
  neither draws nor returns positions (Q17).
- **Backups**: the nightly dump of the whole database already includes a new
  schema (docs/CONVENTIONS.md). It will contain health data and routes, so it
  deserves the same care as the finance data in it. The key is not in it; a
  lost key is replaced by creating another.
- **Deleting a source** removes its records, and those files no other record
  refers to, then recomputes the activities they supported. An activity left
  without any record goes too, with the owner's edits to it, and its planned
  workout is open again; the confirmation says how many.
- **Tests** use a fake Garmin and invented FIT files, generated in the test.
- **Strava's refresh token** changes on renewal, so it cannot live in `.env`.
  It is stored in the database, encrypted with a key from `.env`, so that a dump
  alone does not reveal it.
- **A language model behind the assistant**, if one comes, gets nothing that
  came from Strava (its policy, 5.3). An outside one gets no health data unless
  the owner changes the answer to Q19.

---

## 9. What others do

| Tool | How it imports | What we take from it |
|---|---|---|
| [intervals.icu](https://forum.intervals.icu/t/intervals-icu-faq/123707) | Direct connections plus Strava. Merges a Strava copy into the Garmin one when they are close enough, and can take the title from Strava. | Matching is never perfect: its FAQ advises keeping **one source per device**. A user who loaded both full archives [got everything twice](https://forum.intervals.icu/t/is-there-some-advantage-in-importing-from-both-strava-and-garmin/129850). Overlap has to be tested with whole archives, not single workouts. |
| [Runalyze](https://runalyze.com/changelog) | Garmin connection, uploads, Garmin's account export, Strava history. A duplicate is skipped, but fills in data the first copy lacked. New activities go before old history. It recommends Strava's archive over the API because of the original files. | Merge instead of discarding; recent first; the archive for old history, because of its files. |
| [Golden Cheetah](https://github.com/GoldenCheetah/GoldenCheetah/tree/master/src/Cloud) | A desktop app. Has a client for Garmin's Personal API, and builds Strava rides from streams. Recognises an existing ride by start time in the file name, ignoring seconds. | The Personal API is good enough for an established tool. Local time in the key is a trap. |
| [Aurboda](https://github.com/fiddur/aurboda/blob/main/docs/garmin.md) | Self-hosted; login, personal key or push. Stores every raw answer before reading it, and takes detail from the FIT file. | Raw first: a misread field is fixed by reading again, not by downloading again. |

---

## 10. To check with real data

The one list of what nobody could find out without the owner's account.
Before building on an answer, check it in the step named. Record the answers
here, without values.

**Garmin**

1. How far back do activities, sleep and the other daily values reach, and
   what are the rate limits? (§6.2) *Step 1.1.*
2. The supplemental terms shown when creating the key. They were read here
   only [second-hand](https://appsforstrava.com/blog/garmin-connect-developer-program-personal-api-key):
   the key is for the owner's own use, and Garmin may limit it without notice.
   *Step 1.1.*
3. Is a FIT file from the API complete, and byte-identical to the one exported
   by hand from Garmin Connect? If not, is `file_id` still there? (§4.2, rule
   3) [One report](https://the5krunner.com/2026/10/22/garmin-personal-api/)
   says that Garmin removes some undocumented fields; not confirmed for
   personal keys. Through the unofficial API, files
   [were identical](https://github.com/Wewoc/Garmin_Local_Archive/blob/main/src/docs/REFERENCE_GARMIN_EXPORT.md)
   to those in the account export. *Step 2.1.*
4. Does the HRV endpoint return anything for the fenix 6? The owner's watch has
   no HRV status, so nothing is expected. Garmin's manual for the
   [fenix 6 Pro series](https://www8.garmin.com/manuals/webhelp/fenix66s6xpro/EN-US/GUID-9282196F-D969-404D-B678-F48A13D8D0CB.html)
   does describe one, without saying for which models. *Step 3.1.*
5. Does the VO₂max endpoint answer? It is in the specification and in
   Garmin's client, but one project got "not found" from it in November, and
   a [forum thread](https://forums.garmin.com/developer/fit-sdk/f/discussion/446690/vo2-max-is-not-exposed-by-any-personal-api-endpoint)
   reports no VO₂max in the other endpoints or in a downloaded file. *Step
   3.1.*

**Strava**

6. What does the archive hold: original files, and titles in which form? Which
   headers and language does the owner's `activities.csv` have? (§3.2) *Step
   4.1.*
7. Do Strava's start times, durations and distances equal Garmin's? This sets
   the tolerances. (§4.2) *Step 4.2.*

---

## 11. Questions

All questions and answers are in [OPEN_ITEMS.md](OPEN_ITEMS.md). What they mean
here:

| | Answer | Where |
|---|---|---|
| Q5 | Garmin's Personal API, files as the fallback | §2 |
| Q6 | Strava's API, the archive for old history | §3 |
| Q7 | everything, activities and daily health data | §6.2 |
| Q8 | Garmin for numbers, Strava for title and description | §4.3 |
| Q11 | weight typed in, and Garmin's where there is one | §5 |
| Q19 | no outside AI model; the assistant behind an interface | §8 |
| **Q20** | *open:* merge automatically (recommended) or always ask | §4.2 |
| **Q21** | *open:* original files in the database (recommended) or a folder | §5 |
| **Q22** | *open:* Strava's terms, the owner's risk to confirm | §3.1 |

Q23 and Q24, on plans, are explained in `research/PLANNING.md`.
