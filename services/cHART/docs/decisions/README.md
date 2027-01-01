# Architecture decision log — cHART

One file per decision that is expensive to reverse, numbered in the order
taken. The shape and the rules are those of
[belFER's log](../../../belFER/docs/decisions/README.md): status, context,
decision, consequences; an accepted entry is not edited, only superseded.

0001–0005 were proposed in issue #6 and accepted by merging it. One detail of
each of 0003 and 0004 is still asked in [OPEN_ITEMS](../OPEN_ITEMS.md) (Q20,
Q21). The whole design, with diagrams and sources, is in
[ARCHITECTURE.md](../ARCHITECTURE.md).

| | Decision | Status |
|---|---|---|
| [0001](0001-garmin-personal-api-from-the-backend.md) | Garmin through its Personal API, called by the backend | Accepted |
| [0002](0002-strava-by-archive-not-by-api.md) | Strava by account archive, not by API | Superseded by 0006 |
| [0003](0003-one-activity-many-source-records.md) | One activity, many source records | Accepted |
| [0004](0004-keep-the-originals-in-postgres.md) | Keep the originals, in Postgres | Accepted |
| [0005](0005-metrics-are-derived-and-replaceable.md) | Metrics are derived and replaceable | Accepted |
| [0006](0006-strava-by-api-archive-for-old-history.md) | Strava by API, the archive for old history | Accepted; its terms to confirm (Q22) |
| [0007](0007-assistant-is-rules-behind-an-interface.md) | The assistant is rules behind an interface | Proposed |
| [0008](0008-read-fit-with-our-own-decoder.md) | Read FIT files with our own decoder | Proposed; accepted by merging |
