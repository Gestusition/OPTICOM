-- Panels prove who they are. Panels without a token cannot connect.
ALTER TABLE devices ADD COLUMN token_hash VARCHAR(64);

-- What became of an opening: SENT, OPENED, FAILED or OFFLINE.
ALTER TABLE access_logs ADD COLUMN result VARCHAR(20) NOT NULL DEFAULT 'SENT';
ALTER TABLE access_logs ADD COLUMN reason VARCHAR(200);

CREATE TABLE incidents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    building_id UUID NOT NULL REFERENCES buildings (id),
    user_id UUID NOT NULL REFERENCES users (id),
    location VARCHAR(200),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_incidents_building ON incidents (building_id, created_at);
