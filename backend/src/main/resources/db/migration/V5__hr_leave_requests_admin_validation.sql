-- =====================================================================
-- Demandes de congé des responsables RH : validation par l'administrateur
-- Les demandes d'un responsable RH ne passent plus par l'avis du manager :
-- elles sont routées directement en PENDING_HR (admin = validateur).
-- =====================================================================

-- Réacheminer les demandes RH encore en attente de validation manager
WITH moved AS (
    UPDATE leave_requests lr
    SET status = 'PENDING_HR',
        manager_id = NULL,
        updated_at = now()
    FROM employees e, users u, roles r
    WHERE lr.employee_id = e.id
      AND u.id = e.user_id
      AND r.id = u.role_id
      AND r.code = 'HR_MANAGER'
      AND lr.status = 'PENDING_MANAGER'
    RETURNING lr.id, lr.employee_id
)
INSERT INTO leave_request_history (leave_request_id, action, from_status, to_status, actor_user_id, comment)
SELECT m.id,
       'SUBMITTED',
       'PENDING_MANAGER',
       'PENDING_HR',
       e.user_id,
       'Demande réacheminée automatiquement vers la validation administrateur (demande d''un responsable RH)'
FROM moved m
         JOIN employees e ON e.id = m.employee_id;
