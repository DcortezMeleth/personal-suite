# 0004 — Keep the originals, in Postgres

**Status:** Accepted (2027-01-01, by merging). Proposed 2026-12-31.

## Context

Access to the sources can end: a key expires, terms change, Garmin alters an
answer. How far back the API reaches is unknown. Our reading of the data will
also be wrong at times, and new metrics will need fields nobody read at first.

Original FIT files are a few hundred kilobytes each. The nightly backup dumps
the whole database (docs/CONVENTIONS.md); a folder would need its own.

## Decision

**Every answer and every original file is stored as received, before it is
interpreted, in the `chart` schema**: answers as `jsonb`, files as `bytea`.
Activity summaries, streams, daily health and load are derived from them and
can be rebuilt without asking the source again. Activity ids and the owner's
own entries are not derived, and a rebuild keeps them
([0003](0003-one-activity-many-source-records.md)).

A file is stored once under its hash, however many records came with it, and
deleted with the last of them.

Streams are one row per activity with an array per channel.

## Consequences

- A bug in reading is fixed by reading again. History survives the loss of a
  source.
- One thing to back up, already backed up; a restore cannot leave files and
  rows disagreeing.
- **The database grows** by roughly 100 MB a year at 300 activities, and each
  nightly dump with it. That estimate is to be checked after the first import.
- SQL cannot easily query a single second of a workout. Nothing planned needs
  to.
- The originals contain routes, so the dump is as sensitive as the app.

*Considered:* files in a folder (smaller dumps, but a volume and a backup of
its own); a row per second (about a million rows a year for 300 hours, with
no query that wants them); a time-series extension (a new dependency for the
suite's shared Postgres).

**To reverse:** a script that writes the files to a folder and replaces the
content with a path.
