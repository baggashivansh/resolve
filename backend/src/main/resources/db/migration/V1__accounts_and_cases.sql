CREATE TABLE account (
    id uuid PRIMARY KEY,
    issuer text NOT NULL CHECK (char_length(issuer) BETWEEN 1 AND 512),
    subject text NOT NULL CHECK (char_length(subject) BETWEEN 1 AND 255),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (issuer, subject)
);

CREATE TABLE grievance_case (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    kind text NOT NULL CHECK (kind IN ('DELAYED_REFUND', 'INCORRECT_CHARGE')),
    title text NOT NULL CHECK (char_length(btrim(title)) BETWEEN 1 AND 120),
    merchant text NOT NULL CHECK (char_length(btrim(merchant)) BETWEEN 1 AND 120),
    status text NOT NULL CHECK (status IN ('OPEN', 'WAITING_FOR_MERCHANT', 'CLOSED')),
    follow_up_on date,
    version bigint NOT NULL CHECK (version > 0),
    create_key uuid NOT NULL,
    create_fingerprint bytea NOT NULL CHECK (octet_length(create_fingerprint) = 32),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (owner_id, create_key)
);

CREATE INDEX grievance_case_owner_updated_idx
    ON grievance_case (owner_id, updated_at DESC, id DESC);
