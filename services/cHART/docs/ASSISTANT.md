# cHART — the "what now?" assistant

The owner says what today allows ("cold, an hour, flat, only running shoes")
and cHART proposes the session that uses it best, with its reasons (UC-26).
Designed 2027-01-01 for issue #29. Nothing here is built.

It can be tried: [mockups/today.html](mockups/today.html) holds these rules in
miniature, and the examples in [§5](#5-worked-examples) can be picked there.
Methods and the plan model come from [PLANNING](research/PLANNING.md), load and
recovery from [METRICS](research/METRICS.md). The decision behind the structure
is [0007](decisions/0007-assistant-is-rules-behind-an-interface.md).

---

## 1. In short

- **A form, then rules.** Five taps and a button; no typing, no model.
- **Two parts.** The *interpreter* turns what the owner says into a request.
  The *advisor* turns the request, and what cHART knows, into a proposal. Only
  the first may ever become a language model.
- **The plan comes first.** The assistant looks for the way to do today's
  session, or a missed key one. Only without a plan does it choose by method.
- **It uses the day; it does not fill it.** More time does not mean more
  training.
- **Every proposal says why**, what it did not know, and what it changes in
  the plan. Nothing changes until the owner accepts (Q18).
- **"Rest" and "nothing fits" are proper answers.**

Rules are applied in a fixed order rather than by adding up points. An order
can be explained in a sentence and tested case by case; a score cannot.

---

## 2. Inputs

### 2.1 What the owner says

| Input | Values | At first |
|---|---|---|
| Time | 20, 30, 45 min, 1 h, 1 h 15, 1 h 30, 2 h, 3 h; warm-up included, changing clothes not | what was chosen last |
| Terrain, one or more | flat, hilly, trail, indoor | what was chosen last |
| Equipment, one or more | running shoes, treadmill, road bike, MTB, trainer | what was chosen last |
| Feeling | fresh, normal, tired, ill or in pain | normal, always |
| Start | now, or a later hour today | now |

With no terrain or no equipment chosen there is nothing to ask the advisor: the
form says which is missing and does not send the request.

Feeling is never remembered: yesterday's tiredness must not decide today. Start
is only needed to read the right hours of the forecast, and sits folded away.
The mockup leaves it out.

### 2.2 The weather

From Open-Meteo, automatically, for the town set in Settings. The backend asks;
the browser never does.

| Used for | Open-Meteo's hourly variable |
|---|---|
| Temperature, feels-like | `temperature_2m`, `apparent_temperature` |
| Wind, gusts | `wind_speed_10m`, `wind_gusts_10m` |
| Rain or snow, in mm | `precipitation` |
| Storm (95 and above) | `weather_code` |
| Darkness | `is_day` |

- **What is sent:** latitude and longitude **rounded to one decimal place**
  (about 11 km north to south), the variable names and the time zone. No
  health data, no name, no exact place. Only looking the town up in Settings
  sends its name.
- The rules look at the **worst hour between start and end**. Past hours
  (`past_hours`) are also read, because rain before frost means ice.
- The answer is kept for an hour. An older one, up to six hours, is used when
  Open-Meteo does not answer, and its time is shown.
- **The owner can overrule it** for one request: dry, wet, icy, storm. A
  forecast does not see the pavement.
- The page names the source (CC BY 4.0).

### 2.3 What cHART already knows

| Fact | From | Without it |
|---|---|---|
| Method, sports planned | Settings | Pyramid, both sports |
| Each day **from this Monday to next Monday**: its session, whether it is key, done or missed, and the longest session that day has room for | the plan (phase 5) | choose by method (§3.3) |
| Every session of the last 30 days and of today (below) | activities | §6 |
| The day history starts, and the last synchronisation | activities | §6 |
| This morning's fatigue and the last 60 days' | METRICS §3 | rule H8 is skipped |
| Resting heart rate and sleep against normal | METRICS §5 (phase 3) | rule H7 is skipped |
| Thresholds per sport | Settings (UC-14) | targets by effort |

Next Monday is there because it is Sunday's neighbour: H4 looks at it on a
Sunday, and F4 when it would move a session to Sunday. When the plan ends on Sunday, it
counts as free.

**A hard day** is one with a session of purpose threshold, intervals, race pace
or race, or with ten or more minutes above the first threshold in *any* sport.
A hard volleyball match therefore counts.

**A session** holds its date and order within the day, sport, duration,
distance if known, whether it was hard, its purpose, and its repeats if it had
any. The purpose is that of the planned workout it fulfilled. Without one it is
read from the recording, for running and cycling only†:

- *intervals*: ten or more minutes above the second threshold;
- *threshold*: otherwise, ten or more minutes above the first;
- *long*: not hard, at least 60 min running or 90 riding, and at least a quarter
  longer than the median of that sport's sessions that were not hard, over the
  last four weeks;
- *easy*: the rest.

A session with no heart rate or no thresholds to judge it by, and no planned
workout, counts as not hard, and the proposal says so.

**The advisor counts these itself**, so that each rule sees the same history:

| Derived | How | Used by | Without it |
|---|---|---|---|
| Days since the last session; yesterday hard or long; a session already today | by date, any sport | H2, H3 | no session at all: H2 |
| Hard days in 7 | days, any sport | H5, W4 | 0 |
| Sessions a week | average of the last four weeks, any sport | H5, W4 (Steady threshold) | fewer than six |
| Were the last four **sessions** all not hard? | sessions, not days, any sport | H5, W4 (80/20) | with fewer than four: no |
| A long session, a threshold session in 7 days | by purpose, running and cycling together | W4 | none |
| The sport that is behind | its share of running and cycling time in the last 7 days is below its share in the last four weeks | W3, W4, F5 | the one not done for longer; if that does not decide, running |
| Longest run and ride in 30 days | by distance, or time | L1, L2 | run: at most 30 min easy; ride: no long one |
| Usual easy duration per sport | median of easy sessions, last four weeks | L3 | 45 min run, 60 min ride |
| Last repeats per sport and purpose | the newest such session in four weeks | F1 | the table in §3.4 |

The share is unknown with less than 14 days of history, or with no running or
cycling in the last 7 days. With only one sport planned there is nothing to
compare: it is that one.

---

## 3. Rules

```mermaid
flowchart TD
  R[Request + weather + what cHART knows] --> H{"H: how hard may<br/>today be?"}
  H -- ill or in pain --> N[Rest]
  H -- recovery, easy or hard --> P["P: which sport, where?"]
  P -- nowhere --> X["Nothing fits:<br/>say why and what would help"]
  P --> W["W: what is wanted,<br/>best first"]
  W --> F{"F: does it fit?"}
  F -- "yes, perhaps shortened,<br/>elsewhere or in the other sport" --> L["L, T: limits and targets"]
  F -- no --> W
  F -- "nothing left" --> X
  L --> A["Proposal + reasons<br/>+ change to the plan + up to two others"]
```

**Format.** A rule has an id, a condition, an effect, parameters and one
sentence for the owner. The sentence is shown when the rule changed the result,
so the explanation is the trace of what happened, not a text written
afterwards. Parameters are settings with defaults; conditions and effects are
code.

† marks a convention of the field or a judgement made here, not evidence.
**All weather limits and all durations are †.**

### 3.1 H: how hard may today be?

The strictest rule wins: none, recovery, easy, hard.

| Id | When | Then |
|---|---|---|
| **H1** | ill or in pain | **no session**; no diagnosis, no advice beyond rest |
| **H2** | no training for 7 days or more, or less than 14 days of history | easy |
| **H3** | yesterday was hard or long | easy; **after a session already done today**, recovery |
| **H4** | a key session is planned tomorrow (on a Sunday: next Monday) | nothing hard that today's plan does not hold |
| **H5** | the method's hard days of the last 7 days are used up (§3.3) | the same |
| **H6** | tired | easy; recovery if a recovery mark is outside normal too |
| **H7** | both recovery marks are outside normal, though the owner feels normal or fresh | easy, and today's planned session is offered as the alternative |
| **H8** | this morning's fatigue is over 10% above every other morning of the last 60 days† | easy, with the same alternative |

*Recovery* is at most 40 minutes easy, and rest is offered beside it. One
recovery mark outside normal changes nothing by itself.

H8 compares the owner with their own past. It is not the acute:chronic ratio,
which METRICS §4.1 rejects, and it claims nothing about injuries. Form has no
limits here, because METRICS §3.3 sets none.

### 3.2 P: which sport, and where?

**P1.** Equipment must match the terrain:

| | Flat | Hilly | Trail | Indoor |
|---|---|---|---|---|
| Running shoes | run | run | run | – |
| Treadmill | – | – | – | run |
| Road bike | ride | ride | – | – |
| MTB | ride | ride | ride | – |
| Trainer | – | – | – | ride |

Weather then closes places. Indoor is never affected.

| Id | When, in the worst hour | Closed |
|---|---|---|
| **P2** | storm (weather code 95 or above) | everything outdoors |
| **P3** | feels like −15 °C or less, or 33 °C or more | everything outdoors |
| **P4** | ice: 1 °C or less, with precipitation now or in the last 6 hours | rides outdoors; runs stay, but only easy |
| **P5** | gusts of 60 km/h or more | rides outdoors, trail |
| **P6** | 1 mm an hour or more | rides outdoors |
| **P7** | dark | trail |

### 3.3 W: what is wanted?

The first that fits wins.

| Id | When | Wanted |
|---|---|---|
| **W1** | the plan has a session today | that session. On the day of an event, only the event: the assistant offers nothing else |
| **W2** | a **key** session was missed this week, today's is not key, and H allows it | the missed one, **before** W1 |
| **W3** | the plan has a rest day | 45 min easy, saying that rest is right too |
| **W4** | there is no plan | by method, below |

W2 follows PLANNING §5.5: a missed key session may move to a free or easy day,
not beside another hard one. When it is not done today, F4 looks for a later
day. Only one session is ever moved, today's before the missed one, and lost load
is never made up.

**W4, without a plan.** In this order, for the sport that is behind (§2.3), or
the other one when today does not allow it:

| Method | First | Then | Then | Hard days in 7 |
|---|---|---|---|---|
| **Pyramid** | long, if none in 7 days | threshold, if none in 7 days; otherwise intervals or hills | easy | 2 |
| **Steady threshold** | just below threshold | long, if none in 7 days | easy | 2; 3 with six or more sessions |
| **80/20** | long, if none in 7 days | intervals, if the last four sessions were all easy | easy | one session in five |

With a plan, the method has already shaped it. It still decides here:

- **Steady threshold** never gets intervals or hills as a substitute; its
  repeats stay just below threshold with one minute's rest (running).
- **80/20** never gets threshold as a substitute, since it avoids the middle.
  If intervals do not fit, today is easy.
- **Pyramid** may replace intervals with hills.

### 3.4 F: making it fit

Tried in this order:

| Id | What | Limits |
|---|---|---|
| **F1** | **Shorten.** Repeats go first, then warm-up and cool-down (to 10 and 5 min). The intensity stays. | at least 2 threshold repeats, 3 intervals, and uphill 5 running or 3 riding; a long session keeps three quarters of its planned length, and at least 60 min running or 90 riding |
| **F2** | **Another place.** Intervals become hills where it is hilly; threshold and intervals may move indoors. | no hard work on trail; no long run on a treadmill |
| **F3** | **The other sport**, same purpose. | never for a planned long session |
| **F4** | **Another day.** A key session moves to the next free or easy day this week that has room and no hard or long neighbour. Today counts as what is done today, and Sunday's neighbour is next Monday. Today becomes easy. | no such day: it is dropped, and nothing is made up |
| **F5** | **Easy**, in either sport. | from 20 min running, 30 riding |
| **F6** | **Nothing fits.** | §6 |

Sizes to start from when neither the plan nor the last four weeks give any:

| | Run | Ride |
|---|---|---|
| Threshold | 3 × 8 min, 2 min between (Steady threshold: 1) | 3 × 10 min, 3 min between |
| Intervals | 5 × 3 min, 2 min between | 4 × 4 min, 3 min between |
| Hills | 8 × 2 min up, jogging down | 4 × 4 min up |

Warm-up is 15 minutes and cool-down 10.

### 3.5 L and T: limits and targets

| Id | Rule |
|---|---|
| **L1** | **No run is more than 10% longer than the longest in the last 30 days** (METRICS §4.2). Compared by distance; by time when distance is missing. It applies to every run, and the assistant never proposes past it. |
| **L2** | No ride is more than 15 min longer than the longest in 30 days†. The 10% rule comes from runners and is not used for rides. |
| **L3** | An easy session takes its planned or usual length, up to a quarter more when fresh. Time left over stays free. |
| **T1** | Hills, trail, or wind of 30 km/h or more: targets in heart rate or effort, not pace. |
| **T2** | Feels like 27 °C or more: outdoors only easy. Hard work moves indoors or to another day. |
| **T3** | Feels below 0 °C: outdoors the warm-up is not shortened. At −10 °C or less, no intervals or hills outdoors. |

Targets otherwise follow PLANNING §7 (P4): easy by heart rate, hard runs by
pace, rides by heart rate, short repeats by effort.

---

## 4. The two parts

```mermaid
flowchart LR
  subgraph B[Browser]
    FO[form]
    CF["filled form,<br/>confirmed by the owner"]
    PR[proposal]
  end
  subgraph HL[cHART backend, home lab]
    I["Interpreter<br/>1: form · later: local model"]
    C[(plan, activities,<br/>recovery, thresholds)]
    WC[weather client]
    AD["Advisor: rules"]
  end
  OM[Open-Meteo]
  FO --> I --> CF --> AD
  C --> AD
  WC --> AD
  WC -- rounded coordinates --> OM
  AD --> PR
  PR -- accepted --> PL[change to the plan]
```

```
Interpreter.read(words or form fields)        → DayRequest, or what is unclear
Advisor.advise(DayRequest, DayFacts, weather) → Advice
```

| Type | Holds |
|---|---|
| `DayRequest` | minutes, terrains, equipment, feeling, start, weather correction: §2.1 and nothing else |
| `DayFacts` | today's date and the facts of §2.3: method, sports, the plan from this Monday to next Monday, the sessions of 30 days, when history starts, the last synchronisation, fatigue, recovery marks, thresholds. Gathered before the advisor runs, which derives the counts |
| `Advice` | a session (sport, place, steps with targets, planned load) or none; the rules that fired, with their sentences; what was unknown; the change to the plan; up to two alternatives, **each with its own change to the plan** |

- **The advisor is a pure function**: no clock, database or network. The same
  input gives the same answer, so §5 becomes a table of tests.
- **The form is the first interpreter**, and almost empty: it checks values.
- **A later interpreter fills in the form; it does not choose the training.**
  The owner sees what it understood and can correct it before the rules run. A
  misread sentence then costs one tap, not a wrong workout.
- A session has the shape of a `planned_workout` (PLANNING §6.1), so accepting
  one is an edit by hand (UC-20): marked as such, surviving a rebuild, recorded
  in `plan_change`. Without a plan the proposal is only shown: there is nothing
  to accept.
- **A proposal belongs to its request.** Changing anything in the form removes
  it, with its button, until the advisor has answered again.
- The advisor sits apart from a method's `generate`, `check` and `repair`
  (PLANNING §6.3), and runs `check` on the changed week to warn of a broken
  rule.

### What crosses, and what never leaves

| Crosses | To | Holds |
|---|---|---|
| Form fields or a sentence | interpreter | the owner's words, which may speak of health |
| The list of allowed values | interpreter | nothing personal |
| `DayRequest` | advisor | §2.1 |
| `DayFacts` | advisor only | health data. **The interpreter never gets it** |
| Rounded coordinates | Open-Meteo | the only thing a request sends out of the home lab |

**Never leaves the home lab:** activities, heart rate, sleep, load, thresholds,
the plan, the request itself ("my knee hurts" is health data), the exact place
and the proposals. Requests are not logged.

**Codex is not local.** It runs on this machine but sends its input to an
outside service. As an interpreter it would receive the owner's sentence, so it
needs a changed answer to Q19 first; a model running in the home lab does not.
Neither may get anything that came from Strava
([ARCHITECTURE §8](ARCHITECTURE.md#8-privacy-and-secrets)), and since an
interpreter gets no facts, neither would.

---

## 5. Worked examples

Each is a test for step 6.2 or 6.3, and a button in the mockup. All are
invented. Unless stated: the day feels normal, 11 °C and dry; yesterday was
easy; the longest run in 30 days is 1 h 40 min and the longest ride 2 h 15 min;
usual easy sessions are 45 min (run) and 60 min (ride).

| | Method, sport | Request | What cHART knows | Proposal | Rules |
|---|---|---|---|---|---|
| **1** | Pyramid, run | 1 h, flat, running shoes | feels −3 °C; planned threshold 4 × 8 min (63 min); tomorrow, Thursday, is easy | **Threshold 3 × 8 min**, 53 min, full warm-up | W1 F1 T3 |
| **2** | Pyramid, run | 1 h 15, flat or hilly, running shoes | planned 45 min easy; Tuesday's threshold 3 × 10 min was missed; nothing key tomorrow, and no good day later this week | **Threshold 3 × 10 min**, 59 min; the easy run is dropped | W2 |
| **3** | Pyramid, run | 1 h, flat or trail, running shoes | planned long run of 1 h 50; Sunday is easy, next Monday too | **Easy run, 45 min**; the long run moves to Sunday | W1 F4 F5 |
| **4** | Steady threshold, ride | 45 min, flat or indoor, road bike or trainer | rain 2.4 mm/h; planned threshold 3 × 10 min (61 min) | **Threshold 2 × 10 min on the trainer**, 38 min with a shorter warm-up | W1 P6 F2 F1 |
| **5** | Steady threshold, run | 2 h, flat or hilly, running shoes | no plan; two threshold days and no long run in 7 days; longest run 1 h 20 | **Long run, 1 h 25**, not two hours | H5 W4 L1 |
| **6** | 80/20, run | 1 h, hilly, running shoes, fresh | no plan; the last four sessions were easy; a long run this week | **Hills 8 × 2 min**, 55 min, by effort | W4 F2 |
| **7** | 80/20, ride | 1 h 30, flat, road bike | a hard volleyball match yesterday; planned intervals 5 × 4 min; Saturday is easy | **Easy ride, 1 h**; the intervals move to Saturday | W1 H3 F4 L3 |
| **8** | Pyramid, ride | 3 h, trail, MTB | no plan, **no forecast**; no long session in 7 days | **Long ride, 2 h 30**, saying that the weather is unknown | W4 L2 |
| **9** | Pyramid, run | 1 h, flat, running shoes, **tired** | resting heart rate outside normal; planned threshold; no good day left this week | **Easy run, 40 min, or rest**; the threshold is dropped | W1 H6 F4 |
| **10** | Pyramid, run | 1 h, flat, running shoes | feels 30 °C; planned threshold; Saturday is easy | **Easy run, 45 min**; the threshold moves to Saturday | W1 T2 F4 |
| **11** | Pyramid, ride | 1 h, flat, road bike only | ice; planned easy ride | **Nothing fits**; with running shoes, 45 min easy would | P4 F6 |
| **12** | any | 1 h, flat, running shoes, **in pain** | planned easy run | **Rest** | H1 |
| **13** | Pyramid, run | 1 h, flat, running shoes | **Sunday**; planned 45 min easy; Tuesday's threshold was missed; a key session **next Monday** | **Easy run, 45 min**; the missed threshold is dropped | W1 H4 F4 |
| **14** | Pyramid, run | 30 min, flat, running shoes | **Saturday**; planned threshold 4 × 8 min; Sunday is easy, but **next Monday** is key | **Easy run, 30 min**; the threshold is dropped, not moved to Sunday | W1 F4 F5 |

What the owner reads in the first one:

> **Próg 3 × 8 min** · 53 min · po płaskim
>
> *Dlaczego*
> - Plan ma na dziś: próg 4 × 8 min, 1 h 03 min.
> - Próg 4 × 8 min trwa 1 h 03 min, a masz 1 h: ubywa powtórzeń, intensywność
>   zostaje.
> - Jest zimno, więc rozgrzewki nie skracamy.
>
> *Co to zmienia w planie:* ten trening zastępuje dzisiejszy. Reszta tygodnia bez
> zmian.
>
> *Albo:* spokojny bieg, 45 min, gdy jednak nie masz na to siły. Próg przechodzi
> wtedy na czwartek, w miejsce spokojnego treningu.

**Alternatives** are at most two: an easy version of a hard or long session, and
the same work in the other sport when both are possible. After H7 or H8, the
planned session comes first.

**Each alternative says what it does to the plan**, before and after it is
chosen, by the same rules as the proposal. The same work in the other sport
still counts as the key session. The easy version does not, so F4 decides whether
that session moves or is dropped. In example 2 the easy version is today's
planned run: it stays, and the missed threshold is dropped. The easy version is
today's planned session whenever that is easy.

---

## 6. When it cannot help

It always answers, and says what it did not know.

| Situation | What happens | What it says |
|---|---|---|
| No town set, or no forecast | the P and T weather rules are skipped; the owner can still set ice, rain or storm | *Nie znam pogody. Sprawdź ją przed wyjściem; zakładam, że jest sucho i bez skrajności.* |
| No plan | W4 | *Nie ma planu, więc wybieram według metody: Piramida.* |
| A recent session could not be judged | it counts as not hard | *Nie wiem, jak mocny był ostatni trening. Jeśli był mocny, wybierz spokojny.* |
| Less than 14 days of history | only easy; runs up to 30 min if there was none in 30 days | *Za mało wiem o ostatnich tygodniach, więc na początek spokojnie.* |
| The last synchronisation is over a day old | goes on | *Ostatnie dane z Garmina są sprzed … Jeśli wczoraj był mocny trening, wybierz spokojny.* |
| No thresholds | targets by effort | *Nie znam Twoich progów, więc cele podaję jako wysiłek.* |
| No terrain or no equipment chosen | the form does not ask | *Zaznacz, gdzie możesz trenować.* or *Zaznacz, co masz pod ręką.* |
| Too little time | no session | *15 min to za mało: bieg ma sens od 20 minut, rower od 30.* |
| Equipment does not match the terrain | no session | *Żaden z zaznaczonych sprzętów nie pasuje do tego terenu.* |
| The weather closes every place | no session | the reason, for example *Ślisko: rower na zewnątrz odpada.* |
| Ill or in pain | no session | *Przy chorobie lub bólu aplikacja nie proponuje treningu.* |

When nothing fits, it looks for **one change that would help** (45 minutes, or
one more piece of equipment) and names at most two: *Dałoby się z butami do
biegania: spokojny bieg, 45 min.*

---

## 7. How sure this is

- **From evidence:** the 10% limit for runs, and mostly easy training with few
  hard days. Sources are in PLANNING and METRICS.
- **Judgement:** everything marked †, the order of the rules, the shortest
  useful sessions, and all weather limits. They are sensible starting values;
  the owner's reactions should move them.
- **Checked here:** the fourteen proposals come from running the mockup's rules,
  not from writing them down by hand. The mockup leaves out the start
  hour, the weather correction, the planned session as the alternative after H7
  and H8, and the cases of §6 about missing history, old data and thresholds. It is
  given the counts of §2.3 instead of deriving them. Open-Meteo was asked once,
  for a large city, and returned every variable in §2.2.

**To react to**

1. Is a missed key session more important than today's easy one (W2)?
2. Should tiredness always rule out hard work (H6), or only suggest it?
3. Do the weather limits match what you would really go out in (§3.2, T2, T3)?
4. Is 45 minutes easy right when a long run does not fit (example 3)?
