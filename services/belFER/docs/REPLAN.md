# Re-planning without upheaval — UC-45

**Decided 2026-12-18; not built yet.** How a planner changes a working week
without getting a different one back. Roadmap item 7.

---

## 1. When the school re-plans

From the planner's side, 2026-12-18:

1. **A teacher goes on long leave.** A replacement comes for a while, and the
   hours are redistributed: some to the replacement, some to teachers already
   at the school. The test data already has classes that ran for only a few
   weeks, which is this case.
2. **A new semester.** Mostly the same week, with some unavailabilities moved
   a little.
3. **A room out of use for a while.** Rare.
4. **The oldest classes finish a month early in the summer semester.** The
   rest is re-planned then *to make it better* for everyone left — here the
   planner wants freedom, not the old week.
5. **Starting with belFER part-way through the year.** The school's current
   week comes from Vulcan (roadmap 2.4) or from a fresh arkusz import, and the
   first re-plan has to work from it. This is why matching survives a
   re-import (§3).

In every case the people who use the timetable — teachers, pupils, parents —
pay for each lesson that moves. The point is a week that fits the new facts
and moves as little as it can.

## 2. What the planner does

- **From any version in "Wersje planu"**, not only the current one: a row
  action *Zmień plan od tej wersji…*.
- **No dial.** The plan was a three-step choice in words; the measurement
  (RUNLOG R14) found no middle to offer. A strong "stay where you were" is
  fast and moves only what it must; anything weaker is slower than a fresh
  week and often never finishes. So a re-plan keeps the week, and a planner
  who wants it rearranged — case 4 — generates a fresh one, which already
  exists.
- **It runs like a generation:** the same race, the same progress, the same
  stop button, and a laptop worker joins as it does for a fresh week.
- **The result is a new version** named *Zmiana planu z „⟨base⟩”*, saved and
  made current like any other run. The base stays in the history.
- **It says what moved:** *przeniesiono 14 z 1309 lekcji*, and per class the
  lessons that moved, from where to where. New lessons (nothing to keep) and
  lessons that no longer exist are listed apart.

**Not in the first version:** pinning particular lessons ("these must not
move"). One weight for the whole week first; whether anyone needs pins is a
question for the school.

## 3. Which lesson was which

The hard part. A saved placement names its lesson by internal id — a lesson
line, a cross-class group or a tuition lesson, and the block's number. That
is enough while the planner edits in the app: changing a line's teacher or
hours keeps its id. It is useless after a fresh arkusz import, which
recreates every lesson with a new id; and a plan imported from Vulcan will
have no ids of ours at all, only Optivum's abbreviations.

So **a placement also stores what the lesson is**, in words that outlive ids:

| Lesson | Described by |
|---|---|
| Class line | class, part of class (whole / half / cohort), subject, teacher, length |
| Cross-class group | its unit's subject, the classes it draws from, the group's label, teacher, length |
| Tuition | class, plan number, subject, teacher, length |

Classes, subjects and teachers by their codes, which survive a re-import
because the arkusz is where they come from. Saved for every new plan, and
filled in for existing plans wherever their ids still resolve.

**Matching** a version's placements to today's lessons:

1. **By id first.** Exact, and the common case.
2. **Then by description, without the teacher.** Case 1 changes the teacher
   and the lesson is still the same lesson — the replacement should take it at
   the same hour if they are free. Among several candidates (four maths
   blocks), same teacher first, then in block order.
3. **A different length is a different lesson.** A double that became two
   singles has nothing to keep; it is placed freely.

What is left over is reported: today's lessons with no match are *new*, the
version's placements with none are *removed*.

## 4. How FET is asked

For every matched lesson, the export adds a
`ConstraintActivityPreferredStartingTime` at its old day and hour — FET's own
mechanism, verified against 7.12.1 — and a `ConstraintActivityPreferredRoom`
for its old room if the room still exists, both at one weight. Unmatched
lessons get nothing and go wherever they fit. Every other rule stays as it is,
so the week is checked exactly as a fresh one is.

**The weight is 95%** (RUNLOG R14). With two lessons forced to move, 95–97%
finished in 16–39 s and moved 5–9 lessons; 98% and above wedged, as did 80%
and below. 95 keeps a margin from the cliff.

## 5. Building it

Each step is a commit.

0. ~~**Measure.**~~ Done: RUNLOG R14. On the school's data, with the current plan as base and one
   change made (a teacher's unavailability moved), run at several weights;
   record moves and time in RUNLOG. Pick the three. Also try whether starting
   from a good week helps a hard one — case 4's opposite, the ZRZU
   first-or-last run that never finished.
1. **Placements describe their lesson.** Migration, save, backfill.
2. **The matcher.** Pure, with tests for each case in §3.
3. **Re-plan run.** The export takes a base; `POST /plans/{id}/replan`;
   the run, the race and the workers are the generation's.
4. **What moved.** A comparison of two versions (the base and the result),
   shown after a re-plan — and usable later for any two versions.
5. **The screen.** Row action, the result banner, the list of moved lessons.
