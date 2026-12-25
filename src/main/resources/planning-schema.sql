CREATE UNIQUE INDEX IF NOT EXISTS expedition_member_account
    ON expedition_members(expedition_id, account_email);
CREATE INDEX IF NOT EXISTS expedition_member_user ON expedition_members(account_email);

CREATE TABLE IF NOT EXISTS routes (
    id TEXT NOT NULL PRIMARY KEY,
    expedition_id TEXT NOT NULL UNIQUE REFERENCES expeditions(id) ON DELETE CASCADE,
    name TEXT NOT NULL CHECK (trim(name) <> '')
);

CREATE TABLE IF NOT EXISTS route_versions (
    id TEXT NOT NULL PRIMARY KEY,
    route_id TEXT NOT NULL REFERENCES routes(id) ON DELETE CASCADE,
    version_number INTEGER NOT NULL CHECK (version_number > 0),
    created_at TEXT NOT NULL,
    path TEXT NOT NULL,
    control_points TEXT NOT NULL,
    distance_m TEXT NOT NULL CHECK (CAST(distance_m AS NUMERIC) >= 0),
    ascent_m TEXT NOT NULL CHECK (CAST(ascent_m AS NUMERIC) >= 0),
    UNIQUE (route_id, version_number),
    UNIQUE (route_id, id)
);

CREATE TABLE IF NOT EXISTS route_current_versions (
    route_id TEXT NOT NULL PRIMARY KEY REFERENCES routes(id) ON DELETE CASCADE,
    version_id TEXT NOT NULL,
    FOREIGN KEY (route_id, version_id) REFERENCES route_versions(route_id, id)
        DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE IF NOT EXISTS daily_stages (
    id TEXT NOT NULL PRIMARY KEY,
    route_version_id TEXT NOT NULL REFERENCES route_versions(id) ON DELETE CASCADE,
    day_number INTEGER NOT NULL CHECK (day_number > 0),
    start_offset_m TEXT NOT NULL CHECK (CAST(start_offset_m AS NUMERIC) >= 0),
    end_offset_m TEXT NOT NULL CHECK (CAST(end_offset_m AS NUMERIC) >= 0),
    status TEXT NOT NULL CHECK (status IN ('PLANNED', 'CONFIRMED', 'NEEDS_REVIEW')),
    campsite_location TEXT,
    campsite_name TEXT,
    UNIQUE (route_version_id, day_number)
);

CREATE TABLE IF NOT EXISTS equipment_items (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL CHECK (trim(name) <> ''),
    category TEXT NOT NULL CHECK (trim(category) <> ''),
    weight_grams BIGINT NOT NULL CHECK (weight_grams >= 0),
    capacity_people INTEGER CHECK (capacity_people > 0),
    volume_ml BIGINT CHECK (volume_ml >= 0),
    owner_email TEXT REFERENCES users(email)
);

CREATE TABLE IF NOT EXISTS expedition_equipment (
    id TEXT NOT NULL PRIMARY KEY,
    expedition_id TEXT NOT NULL REFERENCES expeditions(id) ON DELETE CASCADE,
    equipment_item_id TEXT NOT NULL REFERENCES equipment_items(id),
    scope TEXT NOT NULL CHECK (scope IN ('PERSONAL', 'GROUP')),
    availability TEXT NOT NULL CHECK (availability IN ('UNKNOWN', 'AVAILABLE', 'UNAVAILABLE')),
    personal_member_email TEXT,
    carrier_email TEXT,
    assigned_at TEXT CHECK (assigned_at IS NULL OR carrier_email IS NOT NULL),
    readiness TEXT NOT NULL CHECK (readiness IN ('PENDING', 'READY', 'NEEDS_REVIEW')),
    readiness_comment TEXT,
    ready_at TEXT CHECK (ready_at IS NULL OR readiness = 'READY'),
    CHECK (scope = 'PERSONAL' OR personal_member_email IS NULL),
    UNIQUE (expedition_id, equipment_item_id),
    FOREIGN KEY (expedition_id, personal_member_email)
        REFERENCES expedition_members(expedition_id, account_email) DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY (expedition_id, carrier_email)
        REFERENCES expedition_members(expedition_id, account_email) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX IF NOT EXISTS expedition_equipment_item ON expedition_equipment(equipment_item_id);

CREATE TABLE IF NOT EXISTS preparation_tasks (
    id TEXT NOT NULL PRIMARY KEY,
    expedition_id TEXT NOT NULL REFERENCES expeditions(id) ON DELETE CASCADE,
    title TEXT NOT NULL CHECK (trim(title) <> ''),
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'READY', 'NEEDS_REVIEW')),
    comment TEXT,
    responsible_email TEXT,
    FOREIGN KEY (expedition_id, responsible_email)
        REFERENCES expedition_members(expedition_id, account_email) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX IF NOT EXISTS preparation_tasks_expedition ON preparation_tasks(expedition_id);

CREATE TABLE IF NOT EXISTS change_history (
    id TEXT NOT NULL PRIMARY KEY,
    class_name TEXT NOT NULL,
    created_date TEXT NOT NULL,
    actor TEXT NOT NULL,
    method_name TEXT NOT NULL,
    snapshot TEXT NOT NULL,
    status TEXT NOT NULL
);

