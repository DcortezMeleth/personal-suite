# 0006 — Strava by API, the archive for old history

**Status:** Accepted by the owner (2027-01-01), except for the terms, which
the owner confirms before phase 4. Supersedes
[0002](0002-strava-by-archive-not-by-api.md).

## Context

0002 chose the account archive because Strava's API needs a paid subscription
and its terms do not fit what cHART does. The owner already pays for Strava
and chose the API (Q6).

That removes the cost. It does not change the
[API policy](https://www.strava.com/legal/api_policy) of 1 June 2026:

- Strava data may not be kept for longer than **seven days** (6.2);
- it may not be **combined** with other data, or processed for analytics
  (5.4);
- it may not be used with any "AI Application" (5.3).

cHART keeps history for years, merges Strava with Garmin, and computes fitness
from the result. The policy has no exception for a developer's own data. This
is a plain reading, not legal advice.

The API also gives no original files. The archive has them, and the policy
leaves the right to export it untouched (6.6).

## Decision

**New activities, titles and descriptions come from the Strava API, by
polling. The account archive, loaded by hand, fills the old history.** Both
are the one source `strava`, with Strava's activity id as the key, so an
activity that came both ways is one record.

**Open risk, the owner's to confirm before phase 4:** using the API this way
goes against the terms as written. Choosing the API did not settle that; it is
Q22 in [OPEN_ITEMS](../OPEN_ITEMS.md). Without a yes, step 4.4 is not built and
Strava comes from the archive alone. The answer is recorded in an ADR.

## Consequences

- New titles and activities arrive by themselves.
- A Strava application, OAuth, and a refresh token that changes on renewal, so
  it is stored in the database, encrypted
  ([ARCHITECTURE §8](../ARCHITECTURE.md#8-privacy-and-secrets)).
- **Strava can end the access.** The policy names that as the consequence of a
  breach; whether the account itself could suffer was not checked. cHART must
  stay complete without the API: Garmin has the numbers, and the archive
  remains.
- Activities from the API have no original file, so they match Garmin's by
  start, sport, duration and distance
  ([0003](0003-one-activity-many-source-records.md)).
- Strava's data must not reach a language model, should the assistant get one
  (Q19). A local one may count as well (5.3). Rules are not affected.
- The archive importer is still needed, with its undocumented format.

**To reverse:** switch the API off and import archives instead. The records
keep their ids. To remove what the API brought, delete the source (UC-23) and
load the archive again.
