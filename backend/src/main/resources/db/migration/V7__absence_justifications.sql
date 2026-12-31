-- Justification d'une absence par l'employé, puis examen par le service RH.
ALTER TABLE absences
    ADD COLUMN justification_status       VARCHAR(20),
    ADD COLUMN justification_reason       VARCHAR(500),
    ADD COLUMN justification_submitted_at TIMESTAMPTZ,
    ADD COLUMN justification_reviewed_by  BIGINT,
    ADD COLUMN justification_reviewed_at  TIMESTAMPTZ,
    ADD COLUMN justification_review_comment VARCHAR(500);

ALTER TABLE absences
    ADD CONSTRAINT ck_absences_justification_status
        CHECK (justification_status IS NULL OR justification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    ADD CONSTRAINT fk_absences_justification_reviewer
        FOREIGN KEY (justification_reviewed_by) REFERENCES users (id);

CREATE INDEX idx_absences_justification_status ON absences (justification_status)
    WHERE justification_status IS NOT NULL;
