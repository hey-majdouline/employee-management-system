-- ---------------------------------------------------------------------
-- Localisation Maroc : devise MAD, fuseau Africa/Casablanca, coordonnées
-- et données de démonstration adaptées (migration séparée pour ne pas
-- modifier la somme de contrôle de V2 déjà appliquée sur les bases existantes)
-- ---------------------------------------------------------------------
UPDATE app_settings SET setting_value = 'MAD' WHERE setting_key = 'company.currency';
UPDATE app_settings SET setting_value = 'Africa/Casablanca' WHERE setting_key = 'app.timezone';
UPDATE app_settings SET setting_value = 'Casablanca' WHERE setting_key = 'company.city';
UPDATE app_settings SET setting_value = '+212 5 00 00 00 00' WHERE setting_key = 'company.phone';
UPDATE app_settings SET setting_value = 'contact@monentreprise.ma' WHERE setting_key = 'company.email';

UPDATE employees
SET city = 'Casablanca', nationality = 'Marocaine'
WHERE city = 'Tunis' AND nationality = 'Tunisienne';
