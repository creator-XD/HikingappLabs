CREATE TABLE IF NOT EXISTS users (
    email TEXT NOT NULL PRIMARY KEY CHECK (trim(email) <> ''),
    display_name TEXT
);

CREATE TABLE IF NOT EXISTS expeditions (
    id TEXT NOT NULL PRIMARY KEY,
    title TEXT NOT NULL,
    status TEXT NOT NULL,
    start_date TEXT NOT NULL,
    end_date TEXT NOT NULL,
    approval_status TEXT NOT NULL,
    approved_at TEXT,
    approval_comment TEXT,
    max_daily_distance_m BIGINT,
    max_daily_ascent_m BIGINT,
    max_load_per_member_grams BIGINT,
    invite_token_hash TEXT,
    invite_expires_at TEXT,
    approved_by_email TEXT REFERENCES users(email)
);

CREATE TABLE IF NOT EXISTS expedition_members (
    expedition_id TEXT NOT NULL,
    member_order INTEGER NOT NULL CHECK (member_order >= 0),
    display_name TEXT,
    email TEXT,
    role TEXT NOT NULL,
    status TEXT NOT NULL,
    status_changed_at TEXT NOT NULL,
    max_load_grams BIGINT,
    max_daily_distance_m BIGINT,
    max_daily_ascent_m BIGINT,
    personal_load_mode TEXT,
    personal_weight_grams BIGINT,
    account_email TEXT REFERENCES users(email),

    PRIMARY KEY (expedition_id, member_order),
    FOREIGN KEY (expedition_id) REFERENCES expeditions(id) ON DELETE CASCADE
);
