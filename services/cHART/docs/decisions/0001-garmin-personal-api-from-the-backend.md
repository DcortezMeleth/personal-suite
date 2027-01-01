# 0001 — Garmin through its Personal API, called by the backend

**Status:** Accepted by the owner (2027-01-01, Q5). Proposed 2026-12-31.

## Context

Garmin holds everything the watch records: activities, sleep, steps, resting
heart rate, HRV. Issue #6 was written on the belief that individuals have no
official access. That changed in October 2026: any Garmin Connect user can
create a key for the
[Personal API](https://developer.garmin.com/gc-developer-program/personal/personal-faq/),
which reads their own data.

The alternatives are the business programme (approval, a public address for
Garmin to call, no history), the unofficial API behind Garmin's phone app
(the owner's password; its main login library was
[abandoned in March 2026](https://github.com/matin/garth/discussions/222)
after a change at Garmin), and files, from the account export or
the watch. They are compared in
[ARCHITECTURE §2](../ARCHITECTURE.md#2-garmin).

## Decision

**cHART reads Garmin through the Personal API, by polling, from the Scala
backend.** There is no sidecar: the API is plain HTTPS, and FIT files are read
with Garmin's Java SDK (`com.garmin:fit`).

The rest of the app sees a `Source` interface, not Garmin. Importing files by
hand is a second implementation of it and the fallback.

## Consequences

- No password is stored, and the use is one Garmin describes as intended.
- **The key expires after at most a year** and only the owner can renew it.
  Settings must warn in time.
- **No training readiness or training status**, and no sending workouts to
  the watch. The unofficial API has them.
- Rate limits and the reach into the past are not published. One project got
  365 days; older years may need Garmin's account export.
- The API is about two months old and may change. Storing raw answers
  ([0004](0004-keep-the-originals-in-postgres.md)) limits the damage.

**To reverse:** write another `Source`. Stored data stays, as long as the new
source reports the same Garmin activity ids, which the unofficial API does.
