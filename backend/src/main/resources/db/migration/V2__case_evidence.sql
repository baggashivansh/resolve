CREATE TABLE evidence_attachment (
    id uuid PRIMARY KEY,
    case_id uuid NOT NULL REFERENCES grievance_case(id) ON DELETE CASCADE,
    display_name text NOT NULL CHECK (char_length(display_name) BETWEEN 1 AND 120),
    content bytea NOT NULL,
    size_bytes integer NOT NULL CHECK (size_bytes BETWEEN 1 AND 262144 AND size_bytes = octet_length(content)),
    sha256 bytea NOT NULL CHECK (octet_length(sha256) = 32),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    extraction_warning text,
    UNIQUE (case_id, id),
    UNIQUE (case_id, sha256)
);

CREATE TABLE case_fact (
    id uuid PRIMARY KEY,
    case_id uuid NOT NULL REFERENCES grievance_case(id) ON DELETE CASCADE,
    attachment_id uuid,
    origin text NOT NULL CHECK (origin IN ('DETERMINISTIC', 'MANUAL')),
    state text NOT NULL CHECK (state IN ('PENDING', 'CONFIRMED', 'REJECTED')),
    kind text NOT NULL CHECK (kind IN ('ORDER_REFERENCE', 'REFUND_REFERENCE', 'PURCHASE', 'CANCELLATION',
        'RETURN', 'REFUND_PROMISE', 'MERCHANT_RESPONSE', 'REFUND_ISSUED', 'PAYMENT', 'DISPUTED_AMOUNT',
        'REFUND_AMOUNT', 'EXPECTED_CHARGE', 'PAYMENT_CREDIT', 'SUPPORTING_RECORD', 'NOTE')),
    text_value text CHECK (char_length(text_value) BETWEEN 1 AND 1000),
    amount numeric(12,2) CHECK (amount >= 0),
    date_value date,
    date_precision text CHECK (date_precision IN ('DAY', 'MONTH', 'YEAR')),
    source_start integer,
    source_end integer,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at timestamptz,
    FOREIGN KEY (case_id, attachment_id) REFERENCES evidence_attachment(case_id, id) ON DELETE CASCADE,
    CHECK ((state = 'PENDING') = (decided_at IS NULL)),
    CHECK ((date_value IS NULL) = (date_precision IS NULL)),
    CHECK (date_precision NOT IN ('MONTH', 'YEAR') OR extract(day FROM date_value) = 1),
    CHECK (date_precision <> 'YEAR' OR extract(month FROM date_value) = 1),
    CHECK (kind NOT IN ('PURCHASE', 'CANCELLATION', 'RETURN') OR date_value IS NOT NULL),
    CHECK (num_nonnulls(text_value, amount, date_value) > 0),
    CHECK (kind NOT IN ('PAYMENT', 'DISPUTED_AMOUNT', 'REFUND_AMOUNT', 'EXPECTED_CHARGE', 'PAYMENT_CREDIT')
           OR amount IS NOT NULL),
    CHECK (amount IS NULL OR kind IN ('PAYMENT', 'DISPUTED_AMOUNT', 'REFUND_AMOUNT', 'EXPECTED_CHARGE',
           'PAYMENT_CREDIT', 'REFUND_PROMISE')),
    CHECK (kind NOT IN ('ORDER_REFERENCE', 'REFUND_REFERENCE', 'SUPPORTING_RECORD', 'NOTE') OR text_value IS NOT NULL),
    CHECK ((origin = 'DETERMINISTIC' AND attachment_id IS NOT NULL AND source_start IS NOT NULL
            AND source_end IS NOT NULL AND source_start >= 0 AND source_end > source_start
            AND source_end - source_start <= 200 AND source_end <= 262144)
        OR (origin = 'MANUAL' AND attachment_id IS NULL AND source_start IS NULL AND source_end IS NULL
            AND state = 'CONFIRMED'))
);
CREATE INDEX case_fact_timeline_idx ON case_fact(case_id, state, date_value, id);
CREATE INDEX case_fact_attachment_idx ON case_fact(case_id, attachment_id);
