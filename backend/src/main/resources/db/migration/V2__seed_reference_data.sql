-- =====================================================================
-- EMS - Données de référence (rôles, permissions, types, paramètres)
-- =====================================================================

-- ---------------------------------------------------------------------
-- Rôles
-- ---------------------------------------------------------------------
INSERT INTO roles (code, name, description) VALUES
    ('ADMIN', 'Administrateur', 'Gestion des comptes, des rôles, des paramètres, audit et statistiques globales'),
    ('HR_MANAGER', 'Responsable RH', 'Gestion des employés, des congés, du pointage, des absences et des documents'),
    ('MANAGER', 'Manager', 'Encadrement d''une équipe : avis sur les congés, suivi des présences'),
    ('EMPLOYEE', 'Employé', 'Espace personnel : congés, pointage, documents, notifications');

-- ---------------------------------------------------------------------
-- Permissions (37)
-- ---------------------------------------------------------------------
INSERT INTO permissions (code, description) VALUES
    -- Comptes, rôles, système
    ('user:read', 'Consulter les comptes utilisateurs'),
    ('user:manage', 'Créer, modifier, activer/désactiver les comptes et réinitialiser les mots de passe'),
    ('role:read', 'Consulter les rôles et les permissions'),
    ('role:manage', 'Attribuer les permissions aux rôles'),
    ('setting:manage', 'Modifier les paramètres de l''application'),
    ('audit:read', 'Consulter le journal d''audit'),
    -- Organisation
    ('organization:read', 'Consulter les départements et les postes'),
    ('organization:manage', 'Gérer les départements et les postes'),
    ('holiday:manage', 'Gérer les jours fériés'),
    -- Employés
    ('employee:read:self', 'Consulter son propre profil'),
    ('employee:update:self', 'Modifier ses informations personnelles autorisées'),
    ('employee:read:team', 'Consulter les employés de son équipe'),
    ('employee:read:all', 'Consulter tous les employés (champs non sensibles selon le rôle)'),
    ('employee:manage', 'Créer, modifier, archiver et réactiver les employés'),
    -- Congés
    ('leave:submit', 'Soumettre une demande de congé'),
    ('leave:read:self', 'Consulter ses demandes et ses soldes de congé'),
    ('leave:cancel:self', 'Annuler ses propres demandes de congé'),
    ('leave:read:team', 'Consulter les demandes de congé de son équipe'),
    ('leave:review:manager', 'Donner l''avis du manager sur une demande de congé'),
    ('leave:read:all', 'Consulter toutes les demandes de congé'),
    ('leave:review:hr', 'Valider ou refuser une demande de congé (validation finale RH)'),
    ('leave:manage', 'Gérer les types de congés et les soldes'),
    -- Pointage et absences
    ('attendance:check', 'Effectuer son pointage d''arrivée et de départ'),
    ('attendance:read:self', 'Consulter ses pointages et ses absences'),
    ('attendance:read:team', 'Consulter les pointages et absences de son équipe'),
    ('attendance:read:all', 'Consulter tous les pointages et absences'),
    ('attendance:correct', 'Corriger un pointage avec justification'),
    ('absence:manage', 'Enregistrer et régulariser les absences'),
    -- Documents
    ('document:request', 'Demander un document administratif'),
    ('document:read:self', 'Consulter ses demandes de documents'),
    ('document:download:self', 'Télécharger ses documents approuvés'),
    ('document:read:all', 'Consulter toutes les demandes de documents'),
    ('document:process', 'Traiter les demandes de documents et générer les PDF'),
    -- Tableaux de bord
    ('dashboard:self', 'Consulter son tableau de bord personnel'),
    ('dashboard:team', 'Consulter le tableau de bord de son équipe'),
    ('dashboard:hr', 'Consulter le tableau de bord RH'),
    ('dashboard:global', 'Consulter le tableau de bord global');

-- ---------------------------------------------------------------------
-- EMPLOYEE : 12 permissions
-- ---------------------------------------------------------------------
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN (
             'organization:read',
             'employee:read:self', 'employee:update:self',
             'leave:submit', 'leave:read:self', 'leave:cancel:self',
             'attendance:check', 'attendance:read:self',
             'document:request', 'document:read:self', 'document:download:self',
             'dashboard:self'
         )
WHERE r.code = 'EMPLOYEE';

-- MANAGER et HR_MANAGER héritent des permissions EMPLOYEE
INSERT INTO role_permissions (role_id, permission_id)
SELECT r2.id, rp.permission_id
FROM role_permissions rp
         JOIN roles r1 ON r1.id = rp.role_id AND r1.code = 'EMPLOYEE'
         JOIN roles r2 ON r2.code IN ('MANAGER', 'HR_MANAGER');

-- MANAGER : + 5 permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN (
             'employee:read:team',
             'leave:read:team', 'leave:review:manager',
             'attendance:read:team',
             'dashboard:team'
         )
WHERE r.code = 'MANAGER';

-- HR_MANAGER : + 13 permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN (
             'organization:manage', 'holiday:manage',
             'employee:read:all', 'employee:manage',
             'leave:read:all', 'leave:review:hr', 'leave:manage',
             'attendance:read:all', 'attendance:correct', 'absence:manage',
             'document:read:all', 'document:process',
             'dashboard:hr'
         )
WHERE r.code = 'HR_MANAGER';

-- ADMIN : 12 permissions (dont leave:review:hr utilisée uniquement en secours pour une demande RH)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN (
             'organization:read', 'organization:manage', 'holiday:manage',
             'user:read', 'user:manage', 'role:read', 'role:manage',
             'setting:manage', 'audit:read',
             'employee:read:all',
             'dashboard:global',
             'leave:review:hr'
         )
WHERE r.code = 'ADMIN';

-- ---------------------------------------------------------------------
-- Types de congés (exemples à adapter à la législation locale)
-- ---------------------------------------------------------------------
INSERT INTO leave_types (code, name, description, paid, deducts_balance, requires_justification, default_annual_entitlement) VALUES
    ('ANNUAL', 'Congé annuel', 'Congé payé annuel', TRUE, TRUE, FALSE, 30.00),
    ('SICK', 'Congé maladie', 'Absence pour raison médicale, justificatif obligatoire', TRUE, FALSE, TRUE, 0),
    ('UNPAID', 'Congé sans solde', 'Congé non rémunéré', FALSE, FALSE, FALSE, 0),
    ('MATERNITY', 'Congé de maternité', 'Congé légal de maternité', TRUE, FALSE, TRUE, 0),
    ('PATERNITY', 'Congé de paternité', 'Congé légal de paternité', TRUE, FALSE, TRUE, 0),
    ('EXCEPTIONAL', 'Congé exceptionnel', 'Événement familial ou exceptionnel, justificatif obligatoire', TRUE, FALSE, TRUE, 0);

-- ---------------------------------------------------------------------
-- Types de documents administratifs
-- ---------------------------------------------------------------------
INSERT INTO document_types (code, name, description, requires_archived_employee) VALUES
    ('WORK_CERTIFICATE', 'Attestation de travail', 'Atteste que l''employé travaille dans l''entreprise', FALSE),
    ('SALARY_CERTIFICATE', 'Attestation de salaire', 'Atteste du salaire de base de l''employé', FALSE),
    ('ATTENDANCE_CERTIFICATE', 'Attestation de présence', 'Atteste de la présence de l''employé sur une période', FALSE),
    ('EMPLOYMENT_CERTIFICATE', 'Certificat de travail', 'Délivré à la fin du contrat de travail (employé archivé)', TRUE);

-- ---------------------------------------------------------------------
-- Paramètres de l'application
-- ---------------------------------------------------------------------
INSERT INTO app_settings (setting_key, setting_value, value_type, description) VALUES
    ('company.name', 'Mon Entreprise', 'STRING', 'Nom de l''entreprise (en-tête des documents)'),
    ('company.address', '12 rue de l''Innovation', 'STRING', 'Adresse de l''entreprise'),
    ('company.city', 'Tunis', 'STRING', 'Ville de l''entreprise'),
    ('company.phone', '+216 00 000 000', 'STRING', 'Téléphone de l''entreprise'),
    ('company.email', 'contact@monentreprise.tn', 'STRING', 'E-mail de l''entreprise'),
    ('company.currency', 'TND', 'STRING', 'Devise utilisée dans les documents'),
    ('app.timezone', 'Africa/Tunis', 'STRING', 'Fuseau horaire de référence (pointage, jobs, congés)'),
    ('work.start_time', '08:30', 'TIME', 'Heure de début de journée de travail'),
    ('work.end_time', '17:00', 'TIME', 'Heure de fin de journée de travail'),
    ('work.late_tolerance_minutes', '10', 'INTEGER', 'Tolérance en minutes avant de considérer un retard'),
    ('work.working_days', 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY', 'STRING', 'Jours travaillés de la semaine'),
    ('leave.max_carry_over_days', '0', 'DECIMAL', 'Report maximal des congés d''une année sur l''autre'),
    ('attendance.auto_absence_enabled', 'true', 'BOOLEAN', 'Active la détection automatique des absences en fin de journée'),
    ('attendance.day_close_time', '23:30', 'TIME', 'Heure de clôture des pointages restés ouverts');
