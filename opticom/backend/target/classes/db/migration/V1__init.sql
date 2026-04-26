-- Opticom Smart Building Intercom System — Initial Schema
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE buildings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    name VARCHAR(100) NOT NULL,
    address TEXT,
    created_at TIMESTAMP DEFAULT now()
);

CREATE TABLE devices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    device_id VARCHAR(64) UNIQUE NOT NULL,
    name VARCHAR(100),
    building_id UUID REFERENCES buildings (id),
    status VARCHAR(20) DEFAULT 'OFFLINE',
    ip_address VARCHAR(100),
    last_seen TIMESTAMP,
    created_at TIMESTAMP DEFAULT now()
);

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    username VARCHAR(100) UNIQUE NOT NULL,
    password_hash TEXT NOT NULL,
    full_name VARCHAR(200),
    role VARCHAR(20) DEFAULT 'RESIDENT',
    building_id UUID REFERENCES buildings (id),
    block VARCHAR(50),
    apartment_number VARCHAR(20),
    extension VARCHAR(20),
    push_token TEXT,
    created_at TIMESTAMP DEFAULT now()
);

CREATE TABLE building_contacts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    building_id UUID REFERENCES buildings (id),
    role VARCHAR(50) NOT NULL,
    display_name VARCHAR(100),
    phone_number VARCHAR(32),
    voip_extension VARCHAR(32),
    created_at TIMESTAMP DEFAULT now()
);

CREATE TABLE calls (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    device_id UUID REFERENCES devices (id),
    caller_user_id UUID REFERENCES users (id),
    callee_extension VARCHAR(20),
    apartment_number VARCHAR(20),
    status VARCHAR(20) DEFAULT 'INITIATED',
    started_at TIMESTAMP DEFAULT now(),
    ended_at TIMESTAMP
);

CREATE TABLE access_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    device_id UUID REFERENCES devices (id),
    user_id UUID REFERENCES users (id),
    timestamp TIMESTAMP DEFAULT now(),
    action VARCHAR(50) NOT NULL,
    source VARCHAR(50) NOT NULL
);

CREATE TABLE plates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    device_id UUID REFERENCES devices (id),
    plate_text VARCHAR(32),
    image_url TEXT,
    timestamp TIMESTAMP DEFAULT now(),
    recognized_by VARCHAR(20)
);

CREATE TABLE announcements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid (),
    building_id UUID REFERENCES buildings (id),
    title VARCHAR(200) NOT NULL,
    body TEXT,
    pinned BOOLEAN DEFAULT false,
    created_by UUID REFERENCES users (id),
    created_at TIMESTAMP DEFAULT now()
);

-- Indexes for common queries
CREATE INDEX idx_devices_building ON devices (building_id);

CREATE INDEX idx_devices_device_id ON devices (device_id);

CREATE INDEX idx_users_building ON users (building_id);

CREATE INDEX idx_users_apartment ON users (building_id, apartment_number);

CREATE INDEX idx_calls_device ON calls (device_id);

CREATE INDEX idx_calls_status ON calls (status);

CREATE INDEX idx_access_logs_device ON access_logs (device_id);

CREATE INDEX idx_access_logs_timestamp ON access_logs (timestamp);

CREATE INDEX idx_plates_device ON plates (device_id);

CREATE INDEX idx_plates_text ON plates (plate_text);

CREATE INDEX idx_announcements_building ON announcements (building_id);