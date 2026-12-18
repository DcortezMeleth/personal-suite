-- The version a plan was re-planned from (REPLAN.md), so the screen can say
-- what moved. Kept when the base is deleted, as nothing: the plan stands on
-- its own, only the comparison is lost.
ALTER TABLE plan ADD COLUMN based_on UUID REFERENCES plan (id) ON DELETE SET NULL;
