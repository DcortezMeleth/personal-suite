-- What the app knows about itself, in exactly one row: the primary key can
-- only ever be true. For now that is when this database was set up, which is
-- enough to show that the schema exists and the backend reads it.
CREATE TABLE app_state (
    only_row   BOOLEAN     PRIMARY KEY DEFAULT true CHECK (only_row),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO app_state DEFAULT VALUES;
