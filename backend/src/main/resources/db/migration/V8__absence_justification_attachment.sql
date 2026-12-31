-- Pièce jointe facultative à une justification d'absence (PDF, image, Word, ODT).
ALTER TABLE absences
    ADD COLUMN justification_attachment_key  VARCHAR(500),
    ADD COLUMN justification_attachment_name VARCHAR(255),
    ADD COLUMN justification_attachment_type VARCHAR(100),
    ADD COLUMN justification_attachment_size BIGINT;
