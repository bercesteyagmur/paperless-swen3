CREATE TABLE IF NOT EXISTS external_access_logs (
    source_system TEXT NOT NULL,
    event_id TEXT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    document_ref TEXT NOT NULL,
    action TEXT NOT NULL,
    PRIMARY KEY (source_system, event_id)
);
