-- ---------------------------------------------------------------------
-- Jours fériés Maroc (2026 et 2027)
-- Remplace le calendrier tunisien initialisé par erreur dans les bases
-- existantes (données de démonstration) par le calendrier marocain.
-- Les fêtes religieuses suivent le calendrier hégirien : les dates 2026
-- sont officielles, les dates 2027 sont prévisionnelles (sous réserve de
-- l'annonce du ministère des Habous) et restent modifiables dans
-- l'application : Administration > Organisation > Jours fériés.
-- ---------------------------------------------------------------------

-- 1. Retirer uniquement les jours fériés propres à la Tunisie
--    (libellé + date exacts, pour ne pas toucher aux fêtes marocaines)
DELETE FROM public_holidays
WHERE (name, holiday_date) IN (
    ('Fête de l''Indépendance', DATE '2026-03-20'),
    ('Fête de l''Indépendance', DATE '2027-03-20'),
    ('Journée des Martyrs', DATE '2026-04-09'),
    ('Journée des Martyrs', DATE '2027-04-09'),
    ('Fête de la République', DATE '2026-07-25'),
    ('Fête de la République', DATE '2027-07-25'),
    ('Fête de la Femme', DATE '2026-08-13'),
    ('Fête de la Femme', DATE '2027-08-13'),
    ('Fête de l''Évacuation', DATE '2026-10-15'),
    ('Fête de l''Évacuation', DATE '2027-10-15')
);

-- 2. Insérer le calendrier marocain (sans doublon si la date existe déjà)
INSERT INTO public_holidays (holiday_date, name) VALUES
    -- ----- 2026 : fêtes nationales à date fixe -----
    (DATE '2026-01-01', 'Nouvel An'),
    (DATE '2026-01-11', 'Manifeste de l''Indépendance'),
    (DATE '2026-01-14', 'Nouvel An amazigh (Yennayer)'),
    (DATE '2026-05-01', 'Fête du Travail'),
    (DATE '2026-07-30', 'Fête du Trône'),
    (DATE '2026-08-14', 'Oued Eddahab'),
    (DATE '2026-08-20', 'Révolution du Roi et du Peuple'),
    (DATE '2026-08-21', 'Fête de la Jeunesse'),
    (DATE '2026-10-31', 'Aïd Al Wahda (Fête de l''Unité)'),
    (DATE '2026-11-06', 'Marche Verte'),
    (DATE '2026-11-18', 'Fête de l''Indépendance'),
    -- ----- 2026 : fêtes religieuses (dates officielles) -----
    (DATE '2026-03-20', 'Aïd Al-Fitr (1er jour)'),
    (DATE '2026-03-21', 'Aïd Al-Fitr (2e jour)'),
    (DATE '2026-05-27', 'Aïd Al-Adha (1er jour)'),
    (DATE '2026-05-28', 'Aïd Al-Adha (2e jour)'),
    (DATE '2026-06-17', '1er Moharram (Nouvel An hégirien)'),
    (DATE '2026-08-25', 'Aïd Al-Mawlid (1er jour)'),
    (DATE '2026-08-26', 'Aïd Al-Mawlid (2e jour)'),

    -- ----- 2027 : fêtes nationales à date fixe -----
    (DATE '2027-01-01', 'Nouvel An'),
    (DATE '2027-01-11', 'Manifeste de l''Indépendance'),
    (DATE '2027-01-14', 'Nouvel An amazigh (Yennayer)'),
    (DATE '2027-05-01', 'Fête du Travail'),
    (DATE '2027-07-30', 'Fête du Trône'),
    (DATE '2027-08-14', 'Oued Eddahab'),
    (DATE '2027-08-20', 'Révolution du Roi et du Peuple'),
    (DATE '2027-08-21', 'Fête de la Jeunesse'),
    (DATE '2027-10-31', 'Aïd Al Wahda (Fête de l''Unité)'),
    (DATE '2027-11-06', 'Marche Verte'),
    (DATE '2027-11-18', 'Fête de l''Indépendance'),
    -- ----- 2027 : fêtes religieuses (dates prévisionnelles) -----
    (DATE '2027-03-10', 'Aïd Al-Fitr (1er jour)'),
    (DATE '2027-03-11', 'Aïd Al-Fitr (2e jour)'),
    (DATE '2027-05-17', 'Aïd Al-Adha (1er jour)'),
    (DATE '2027-05-18', 'Aïd Al-Adha (2e jour)'),
    (DATE '2027-06-06', '1er Moharram (Nouvel An hégirien)'),
    (DATE '2027-08-15', 'Aïd Al-Mawlid (1er jour)'),
    (DATE '2027-08-16', 'Aïd Al-Mawlid (2e jour)')
ON CONFLICT (holiday_date) DO NOTHING;
