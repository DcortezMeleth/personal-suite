-- The town the weather is asked for, entered in Settings: at most one row.
-- The coordinates are only ever the rounded ones that Open-Meteo may be sent
-- (REQUIREMENTS §5.3); the type would round an exact place too.
CREATE TABLE weather_town (
    only_row  BOOLEAN      PRIMARY KEY DEFAULT true CHECK (only_row),
    name      TEXT         NOT NULL CHECK (name <> ''),
    region    TEXT,
    country   TEXT,
    latitude  NUMERIC(3,1) NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude NUMERIC(4,1) NOT NULL CHECK (longitude BETWEEN -180 AND 180)
);
