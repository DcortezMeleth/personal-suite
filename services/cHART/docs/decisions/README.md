# Architecture decision log — cHART

One file per decision that is expensive to reverse, numbered in the order
taken. The shape and the rules are those of
[belFER's log](../../../belFER/docs/decisions/README.md): status, context,
decision, consequences; an accepted entry is not edited, only superseded.

0001–0005 are **proposals from issue #6. Merging them accepts them.** The
whole design, with diagrams and sources, is in
[ARCHITECTURE.md](../ARCHITECTURE.md).

| | Decision | Status |
|---|---|---|
| [0001](0001-garmin-personal-api-from-the-backend.md) | Garmin through its Personal API, called by the backend | Proposed |
| [0002](0002-strava-by-archive-not-by-api.md) | Strava by account archive, not by API | Proposed |
| [0003](0003-one-activity-many-source-records.md) | One activity, many source records | Proposed |
| [0004](0004-keep-the-originals-in-postgres.md) | Keep the originals, in Postgres | Proposed |
| [0005](0005-metrics-are-derived-and-replaceable.md) | Metrics are derived and replaceable | Proposed |
