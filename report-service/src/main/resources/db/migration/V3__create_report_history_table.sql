-- V3: Create report history table

CREATE TABLE report_history (
    id UUID PRIMARY KEY,
    report_id UUID NOT NULL,
    old_status VARCHAR(30),
    new_status VARCHAR(30) NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    changed_by VARCHAR(50) NOT NULL DEFAULT 'SYSTEM',
    comment TEXT,

    CONSTRAINT fk_report_history_report
        FOREIGN KEY (report_id)
        REFERENCES reports(id)
        ON DELETE CASCADE,

    CONSTRAINT chk_report_history_old_status
        CHECK (
            old_status IS NULL OR old_status IN (
                'SUBMITTED',
                'PENDING_PLANNING',
                'PLANNED',
                'IN_PROGRESS',
                'RESOLVED',
                'REJECTED'
            )
        ),

    CONSTRAINT chk_report_history_new_status
        CHECK (new_status IN (
            'SUBMITTED',
            'PENDING_PLANNING',
            'PLANNED',
            'IN_PROGRESS',
            'RESOLVED',
            'REJECTED'
        ))
);

CREATE INDEX idx_report_history_report_id
    ON report_history(report_id);

CREATE INDEX idx_report_history_changed_at
    ON report_history(changed_at DESC);

-- Initialize history for reports that already exist.
INSERT INTO report_history (
    id,
    report_id,
    old_status,
    new_status,
    changed_at,
    changed_by,
    comment
)
SELECT
    gen_random_uuid(),
    id,
    NULL,
    status,
    created_at,
    'SYSTEM',
    'Initial status recorded during history activation'
FROM reports;