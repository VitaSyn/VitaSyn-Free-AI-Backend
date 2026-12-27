CREATE TABLE app_users (
    user_id VARCHAR(13) PRIMARY KEY,
    name VARCHAR(80) NOT NULL,
    email VARCHAR(254) NOT NULL UNIQUE,
    phone VARCHAR(32) NOT NULL DEFAULT '',
    age SMALLINT NOT NULL DEFAULT 0 CHECK (age BETWEEN 0 AND 120),
    sex VARCHAR(16) NOT NULL DEFAULT 'other' CHECK (sex IN ('male', 'female', 'other')),
    profile_complete BOOLEAN NOT NULL DEFAULT FALSE,
    password_hash VARCHAR(100),
    clerk_id VARCHAR(128) UNIQUE,
    results JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE auth_challenges (
    challenge_id UUID PRIMARY KEY,
    identifier VARCHAR(254) NOT NULL,
    purpose VARCHAR(24) NOT NULL CHECK (purpose IN ('login', 'password_reset')),
    code_hash BYTEA NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts SMALLINT NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (identifier, purpose)
);

CREATE INDEX auth_challenges_expires_at_idx ON auth_challenges (expires_at);

CREATE TABLE auth_rate_limits (
    rate_key VARCHAR(128) PRIMARY KEY,
    window_started_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL CHECK (attempts >= 0)
);
CREATE INDEX auth_rate_limits_window_idx ON auth_rate_limits (window_started_at);

CREATE TABLE assessments (
    assessment_id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(13) REFERENCES app_users (user_id) ON DELETE SET NULL,
    assessment_type VARCHAR(16) NOT NULL CHECK (assessment_type IN ('hair', 'eye')),
    hair_data JSONB,
    eye_data JSONB,
    scores JSONB NOT NULL DEFAULT '{}'::jsonb,
    generated_report JSONB NOT NULL,
    language VARCHAR(2) NOT NULL DEFAULT 'en' CHECK (language IN ('en', 'ta')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX assessments_user_created_idx ON assessments (user_id, created_at DESC);
