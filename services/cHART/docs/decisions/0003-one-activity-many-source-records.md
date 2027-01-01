# 0003 — One activity, many source records

**Status:** Accepted (2027-01-01, by merging). Proposed 2026-12-31.

## Context

The same workout can arrive from Garmin, from the Strava archive, from a file,
or from two devices. It must be shown and counted once.

The plan was to match by the Garmin id in Strava's `external_id`. A project
that compared real data found that the number in `garmin_ping_<number>` is
[a notification id, not the activity id](https://github.com/drkostas/hevy2garmin/issues/655),
and others disagree. It cannot be the key.

The simple alternative, dropping the second copy on arrival, loses what only
that copy has (the title) and cannot be undone.

## Decision

**What a source says is a `source_record`. What the owner did is an
`activity`. Every record has an activity of its own, and matching merges
activities by pointing one at another.** What is shown is computed from all
the records behind it.

**An activity's id is permanent.** The `activity` row is only an identity; the
computed values are in `activity_summary`. Edits and planned workouts refer to
the identity, so rebuilding, merging and splitting never orphan them
([ARCHITECTURE §4.4](../ARCHITECTURE.md#44-identity-what-a-merge-changes)).

Activities are merged by, in order: the owner's correction; the same original
file (hash, or FIT `file_id`); one single candidate close in start, sport,
duration and distance that also overlaps it in time. Anything less certain
becomes a suggestion. The exact rules and the table of which source wins are in
[ARCHITECTURE §4](../ARCHITECTURE.md#4-one-activity-from-several-records).

The owner's edits and corrections are stored apart and survive every sync.

## Consequences

- A merge can be undone, because all it changes is one column.
- Reading an edit or a plan has to follow merged ids, in one view that all
  code uses.
- Tolerances and winners can be changed later and applied to the whole
  history by recomputing.
- Two tables where one would do for a single source. With Garmin alone it is
  a little extra work in step 1.2, and expensive to add afterwards.
- Some duplicates will remain as suggestions. That is intended: a wrong merge
  hides a workout, a missed one is visible.

**To reverse:** take each activity's preferred record and drop the others.
Going the other way later would mean importing everything again.
