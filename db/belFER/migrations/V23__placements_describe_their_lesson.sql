-- A placement says what its lesson is, not only which id it had (REPLAN.md §3).
--
-- Ids are exact while the planner edits in the app and mean nothing after a
-- fresh arkusz import, which recreates every lesson. Re-planning from an older
-- version has to find its lessons again either way, so each placement keeps
-- the class, subject and teacher by code, the part of the class and the
-- block's length. Filled in by the application: when a plan is saved, and once
-- for older plans wherever their ids still resolve.
ALTER TABLE plan_placement ADD COLUMN lesson JSONB;
