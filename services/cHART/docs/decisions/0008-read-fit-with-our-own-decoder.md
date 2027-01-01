# 0008 — Read FIT files with our own decoder

**Status:** Proposed 2027-01-02 (issue #35); accepted by merging. Replaces one
detail of [0001](0001-garmin-personal-api-from-the-backend.md), which named
Garmin's Java SDK for this.

## Context

Every activity's original is a FIT file, a binary format Garmin defines and
extends several times a year. cHART needs the summary, laps and samples out of
it, in the Scala backend (0001). A reader comes from Garmin's Java SDK
(`com.garmin:fit`, on Maven Central) or from us.

This repository is public, and so is what its CI leaves behind: pull requests
can restore the build caches `main` saves, which hold every downloaded library
and the backend images. The SDK has
[its own licence](https://github.com/garmin/fit-java-sdk/blob/main/LICENSE.txt),
not an open-source one. As we read it, which is not legal advice, it may not be
distributed or "otherwise made available" to anyone (2c), is confidential (4),
and may be withdrawn with 30 days' notice (9).

## Decision

**The backend reads FIT with a decoder of our own**, in `hart.fit`, with no
library:

- `FitDecoder` takes the format apart: header, definitions, data, checksum. It
  knows no message by name, so it steps over any it is not asked for.
- `FitProfile` holds the few message, field and sport numbers we use.
- `FitStrap` places the heart rate a chest strap kept during a swim.
- `FitReader` turns messages into `FitActivity`, plain values of our own.

It was written from the MIT-licensed readers
[python-fitparse](https://github.com/dtcooper/python-fitparse) (the format) and
[fitdecode](https://github.com/polyvertex/fitdecode) (newer sport numbers),
not from the SDK. No code was copied.

The tests build their invented files byte by byte, with a writer of their own.

## Consequences

- No licence to keep to: images and caches may be shared like the rest.
- Garmin's additions reach us only when we add their numbers. Unknown messages
  and fields are skipped, and an unknown sport reads as `generic`.
- Not read: the packed speed-and-distance field some early devices wrote
  instead of the usual two. Their summaries and laps are read.
- Checked once, outside the repository, against the sample files in
  python-fitparse's tests, which come from real devices (fenix 2 and 5 among
  them): every sample and lap agreed with that library, but for the packed
  field above and zero heart rates, which we count as missing. Those files are
  other people's recordings, so they are not committed either. The owner's own
  watch is still to be checked
  ([ARCHITECTURE §10](../ARCHITECTURE.md#10-to-check-with-real-data)).

*Considered:* **Garmin's SDK**, which the first version of this used. It keeps
up with the format by itself, but would have to be kept out of CI's caches and
every published image, for as long as the repository is public.

**To reverse:** rewrite `FitReader` behind the same types, and read the stored
originals again ([0004](0004-keep-the-originals-in-postgres.md)).
