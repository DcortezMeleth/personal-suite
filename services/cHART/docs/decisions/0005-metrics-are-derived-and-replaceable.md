# 0005 — Metrics are derived and replaceable

**Status:** Accepted (2027-01-01, by merging). Proposed 2026-12-31.

## Context

The dashboard's main chart is fitness, fatigue and form, computed from the
training load of each activity. Which formula to use is issue #7's question,
and the answer may change: after a threshold test, with a power meter, or
because a better method turns up.

Garmin offers its own load, but not the formula, and possibly not the value.

## Decision

**Load per activity is computed by a `LoadMethod`, and stored with the
method's name and version. Fitness, fatigue and form are computed on request
by a `FitnessModel` from load per day, and not stored.** Both run in the
backend. A setting says which method is current.

A method answers with a value and its basis (measured or estimated), or that
it cannot tell. It never answers zero for "unknown".

## Consequences

- Changing the method adds rows beside the old ones and switches a setting.
  No migration, and the two can be compared first.
- The curves cannot be out of date. For ten years they are some 3,650 steps,
  which costs less than the query that feeds them.
- A corrected activity or threshold needs only the affected loads recomputed.
- Every number can be explained: which activities, which method, which basis.
- Whoever reads the database directly finds loads but no curves.

**To reverse:** store the curves in a table filled after each recompute; the
`FitnessModel` stays the same.
