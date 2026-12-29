-- =====================================================================
-- Réaffectation des demandes de congé en attente lorsqu'un employé change
-- de manager : nouvel événement d'historique REASSIGNED.
-- =====================================================================

ALTER TABLE leave_request_history DROP CONSTRAINT ck_leave_request_history_action;

ALTER TABLE leave_request_history
    ADD CONSTRAINT ck_leave_request_history_action
        CHECK (action IN ('SUBMITTED', 'MANAGER_APPROVED', 'MANAGER_REJECTED', 'HR_APPROVED', 'HR_REJECTED', 'CANCELLED', 'REASSIGNED'));
