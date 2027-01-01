# 0002 — Strava by account archive, not by API

**Status:** Superseded by [0006](0006-strava-by-api-archive-for-old-history.md)
(2027-01-01). Proposed 2026-12-31.

## Context

The first idea was to poll the Strava API and merge its activities with
Garmin's. Technically that is easy: OAuth works with a LAN-only address, and
the limits are far above one athlete's needs.

Strava's [API policy](https://www.strava.com/legal/api_policy) of 1 June 2026
does not allow it. Data may be kept for at most seven days (6.2), may not be
combined with other data or processed for analytics (5.4), and small
applications are subject to a subscription requirement (3.3). There is no
exception for one's own data. Section 6.6, however, leaves the user's right to
the bulk export of their own data untouched.

Garmin sends the watch's activities to Strava, so for those Strava holds a
copy. Only titles, descriptions and workouts recorded without the watch can
exist there alone.

## Decision

**cHART does not use the Strava API. It imports the account archive the owner
downloads**, once or whenever they like. Importing it again adds only what is
new.

## Consequences

- No Strava application, subscription, token or OAuth flow.
- The archive contains the original files, which the API does not give, so
  matching with Garmin can compare the files themselves
  ([0003](0003-one-activity-many-source-records.md)).
- **A title changed on Strava does not arrive by itself.** The next archive
  brings it.
- The archive is made for people, not programs: its format is undocumented
  and its headers depend on the account's language. The importer must refuse
  what it does not recognise.

**To reverse:** add a Strava `Source` with OAuth and polling
([ARCHITECTURE §3](../ARCHITECTURE.md#3-strava)). The owner would accept the
conflict with the terms, and that acceptance belongs in a new entry here.
