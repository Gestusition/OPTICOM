-- Access can be taken away. Tokens with an older version stop working.
ALTER TABLE users ADD COLUMN disabled BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;

-- A space behind the number kept an apartment from ever ringing.
UPDATE users SET apartment_number = btrim(apartment_number) WHERE apartment_number <> btrim(apartment_number);
UPDATE users SET role = 'RESIDENT' WHERE role IS NULL;
UPDATE calls SET started_at = coalesce(ended_at, now()) WHERE started_at IS NULL;
UPDATE calls SET status = 'MISSED' WHERE status IS NULL;

-- Nobody knows any more what became of these.
UPDATE access_logs SET result = 'UNKNOWN' WHERE result = 'SENT';

-- Times had no time zone, and browsers took them for local time. The server runs in UTC.
ALTER TABLE buildings ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';
ALTER TABLE devices ALTER COLUMN last_seen TYPE TIMESTAMPTZ USING last_seen AT TIME ZONE 'UTC';
ALTER TABLE devices ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';
ALTER TABLE users ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';
ALTER TABLE building_contacts ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';
ALTER TABLE calls ALTER COLUMN started_at TYPE TIMESTAMPTZ USING started_at AT TIME ZONE 'UTC';
ALTER TABLE calls ALTER COLUMN ended_at TYPE TIMESTAMPTZ USING ended_at AT TIME ZONE 'UTC';
ALTER TABLE access_logs ALTER COLUMN timestamp TYPE TIMESTAMPTZ USING timestamp AT TIME ZONE 'UTC';
ALTER TABLE plates ALTER COLUMN timestamp TYPE TIMESTAMPTZ USING timestamp AT TIME ZONE 'UTC';
ALTER TABLE announcements ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';
ALTER TABLE incidents ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC';

CREATE INDEX idx_access_logs_result ON access_logs (result) WHERE result = 'SENT';
