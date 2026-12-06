CREATE TABLE startup (
    id text PRIMARY KEY,
    name text NOT NULL,
    india_base text NOT NULL,
    sector text NOT NULL,
    focus text NOT NULL,
    website text NOT NULL,
    source_url text NOT NULL,
    tags text[] NOT NULL
);

CREATE TABLE founder (
    id text PRIMARY KEY,
    startup_id text NOT NULL REFERENCES startup(id),
    name text NOT NULL,
    role text NOT NULL,
    education text NOT NULL,
    experience text NOT NULL,
    source_url text NOT NULL,
    tags text[] NOT NULL
);

CREATE TABLE outreach (
    owner_id uuid NOT NULL,
    founder_id text NOT NULL REFERENCES founder(id),
    subject text NOT NULL,
    body text NOT NULL,
    delivery_status text NOT NULL DEFAULT 'DRAFT'
        CHECK (delivery_status IN ('DRAFT', 'SENDING', 'TEST_SENT', 'CHECK_INBOX')),
    outcome text NOT NULL DEFAULT 'NONE'
        CHECK (outcome IN ('NONE', 'REPLIED', 'CALL_BOOKED', 'CLOSED')),
    note text NOT NULL DEFAULT '',
    attempt_id uuid UNIQUE,
    updated_at timestamptz NOT NULL DEFAULT now(),
    sent_at timestamptz,
    PRIMARY KEY (owner_id, founder_id)
);
CREATE INDEX outreach_owner_updated ON outreach(owner_id, updated_at DESC);

CREATE TABLE candidate_profile (
    owner_id uuid PRIMARY KEY,
    profile jsonb NOT NULL
);
