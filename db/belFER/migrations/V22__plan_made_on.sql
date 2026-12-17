-- Where a plan was found: "serwer" for this server's own searches, or the
-- name of the remote worker whose search won the race (ADR 0007). Null for
-- plans made before it was recorded. RUNLOG compares runs, and a week found
-- on the laptop's cores says nothing about how fast the home lab is.
ALTER TABLE plan ADD COLUMN made_on TEXT;
