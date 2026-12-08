-- V5: separate citizen and agent accounts, login sessions, and report ownership.
-- Citizens and agents live in different tables: an account of one kind can never sign in to the other space.

CREATE TABLE citizen_accounts (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_citizen_accounts_email UNIQUE (email)
);

CREATE TABLE agent_accounts (
    id UUID PRIMARY KEY,
    username VARCHAR(80) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_agent_accounts_username UNIQUE (username)
);

-- Only the SHA-256 of the session token is stored; the token itself lives in an HttpOnly cookie.
CREATE TABLE auth_sessions (
    token_hash VARCHAR(64) PRIMARY KEY,
    role VARCHAR(20) NOT NULL CHECK (role IN ('CITIZEN', 'AGENT')),
    account_id UUID NOT NULL,
    display_name VARCHAR(150) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_auth_sessions_expires_at ON auth_sessions(expires_at);

-- Reports created before this migration have no owner: they stay visible to agents only.
ALTER TABLE reports
    ADD COLUMN citizen_id UUID,
    ADD CONSTRAINT fk_reports_citizen
        FOREIGN KEY (citizen_id) REFERENCES citizen_accounts(id) ON DELETE SET NULL;

CREATE INDEX idx_reports_citizen_id ON reports(citizen_id);
