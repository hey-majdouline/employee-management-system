# Feuille de route et TODO list — EMS

> **Objet :** trier les fonctionnalités du cahier des charges et du premier prompt entre :
> 1. **Socle — à faire dès maintenant** : ce sans quoi l'application ne peut pas fonctionner ou ne serait pas professionnelle ;
> 2. **Backlog — à faire plus tard** : fonctionnalités utiles, logiques et valorisantes pour le projet, mais non bloquantes pour la V1.
>
> Décisions par défaut de la Phase 1 appliquées (Q01–Q18) : rôle unique avec héritage, jours ouvrés, débit du solde à l'approbation RH finale, une session de pointage par jour, salaire visible RH uniquement, etc. Localisation : paramètres modifiables (`MAD`, `Africa/Casablanca`, fériés configurables).

---

## 1. Socle — réalisé dès maintenant (dans l'ordre)

| # | Chantier | Contenu | Pourquoi c'est indispensable dès le début | Statut |
|---|---|---|---|---|
| S1 | **Fondations du monorepo** | Backend Spring Boot, frontend React/Vite/TS, PostgreSQL, Flyway, Docker Compose, scripts, README, `.env.example` | Rien ne se teste ni ne se lance sans socle | ✅ Fait — monorepo complet, `.env.example`, `.editorconfig`, `.gitignore`, Dockerfiles, `docker-compose.yml`/`.prod.yml`, CI, collection Postman, README (Docker/CI non exécutés localement : Docker indisponible sans droits admin) |
| S2 | **Schéma & seed** | 22 tables (migrations Flyway), contraintes (UNIQUE, CHECK, exclusion anti-chevauchement), rôles, 37 permissions, types de congés/documents, paramètres | Toutes les fonctionnalités reposent sur le schéma | ✅ Fait — `V1`/`V2` appliquées par Flyway sur PostgreSQL 18, `ddl-auto=validate` OK, seed vérifié (4 rôles, 37 permissions, 6 types de congés, 4 types de documents, 14 paramètres) |
| S3 | **Auth & sécurité** | Login JWT, refresh token en cookie `HttpOnly` avec rotation, logout, changement de mot de passe, verrouillage après échecs, RBAC + scoping, gestion des comptes, rôles et permissions, audit | Porte d'entrée unique de l'application ; tout le reste dépend de l'identité et des droits | ✅ Fait — vérifié par tests unitaires (`JwtServiceTest`, `PasswordPolicyTest`) et scénarios de fumée (login 4 rôles, cookie `HttpOnly`/`SameSite=Strict`, rotation refresh, RBAC 403, `mustChangePassword`, verrouillage après 5 échecs, utilisateurs/rôles/permissions, audit, logout) |
| S4 | **Organisation & employés** | Départements, postes, jours fériés, employés (création compte + profil + soldes), équipe manager, archivage/réactivation, recherche et pagination | Cœur du domaine RH, prérequis aux congés, au pointage et aux documents | ✅ Fait — création employé + compte + premier login + pointage, auto-modification, RBAC dossier d'autrui, archivage/réactivation vérifiés par scénario de fumée. Démo multi-équipes : 3 managers (IT, Finance, Commercial) avec 3 collaborateurs chacun ; chaque manager ne voit que son équipe (test d'intégration `eachManagerOnlySeesOwnTeam`). Règles d'organigramme R1–R5 vérifiées par `TeamManagementIntegrationTest` : rôle `MANAGER` obligatoire pour encadrer, anti-cycle, protection archivage/rétrogradation/désactivation d'un manager avec équipe ou validation en attente, réaffectation des congés en attente au changement de manager (événement `REASSIGNED`, migration V6), liste des managers filtrée (`GET /employees/managers`). |
| S5 | **Congés** | Types, soldes, soumission, workflow manager → RH, annulation, historique, notifications de congé | Module central du cahier des charges | ✅ Fait — `WorkingDayCalculatorTest` + `LeaveWorkflowIntegrationTest` (PostgreSQL réel) + fumée (workflow complet, débit/remboursement, chevauchement 409, solde insuffisant 422, date passée 422, auto-validation 403, historique). Demandes des responsables RH routées directement à l'administrateur (migration V5). |
| S6 | **Pointage, absences, paramètres** | Check-in/check-out, calculs retard / départ anticipé / temps travaillé, clôture de journée, job de détection des absences, corrections RH justifiées, paramètres, jours fériés | Deuxième module central ; alimente les statistiques de présence | ✅ Fait — check-in/check-out/409 vérifiés, corrections RH + historique, absences CRUD + RBAC, paramètres PUT + RBAC + restauration vérifiés par fumée (jobs planifiés non déclenchés manuellement) |
| S7 | **Documents administratifs** | Demandes (4 types), validation/refus RH, génération PDF (OpenPDF), stockage fichiers, référence unique, téléchargement sécurisé | Module différenciant du cahier des charges | ✅ Fait — `PdfServiceTest` (4 types + cas limites) + fumée (création, doublon 409, refus, annulation, approbation, référence `DOC-WORK_CERTIFICATE-2026-0001`, téléchargement PDF `%PDF`, certificat réservé aux archivés 422, RBAC 403) |
| S8 | **Notifications & dashboards** | Notifications in-app (liste, badge non lus, lecture), dashboards `self` / `team` / `hr` / `global`, statistiques | Rend l'application vivante et exploitable par les décideurs | ✅ Fait — notifications (compteur, lecture individuelle, tout lire, RBAC) et dashboards `me`/`team`/`hr`/`global` vérifiés par fumée |
| S9 | **Frontend complet** | Login, layout par rôle, guards de permissions, toutes les pages métier, formulaires validés, erreurs, états vides, responsive, mode clair / sombre | L'utilisateur final ne voit que l'interface | ✅ Fait — 26 fichiers d'écrans/composants, `tsc --noEmit` + build Vite OK, 27 tests Vitest (dont 3 thème clair/sombre), parcours navigateur vérifié pour les 4 rôles (RH, manager, employé, admin : dashboard, pages métier, garde RBAC « Accès refusé », création de demande de congé, déconnexion). Ajouts : localisation Maroc (`MAD`, `Africa/Casablanca`), jours fériés marocains, mode sombre/clair (bascule barre supérieure, menu utilisateur, connexion ; préférence `localStorage`), refonte UI anti-slop (palette teal profond + neutres, icônes SVG inline à la place des emojis-icônes, hero de connexion à trame animée discrète, compteur KPI animé, respect de `prefers-reduced-motion`, 30 tests Vitest), justification d'absence par l'employé (bouton « Justifier » dans « Mon pointage », pièce jointe facultative PDF/image/Word/ODT 10 Mo max, validation/refus RH dans l'onglet Absences, téléchargement sécurisé, notifications et audit) |
| S10 | **Qualité, tests, livraison** | Tests unitaires + intégration (PostgreSQL réel ; Testcontainers impossible sans Docker), tests de sécurité, Swagger, collection Postman, Dockerfiles + compose prod, CI GitHub Actions, documentation | Preuve que le système fonctionne et base de soutenance | ✅ Fait — 17 tests unitaires + 3 tests d'intégration (`mvn test`), 24 tests frontend, 141 vérifications de fumée API, Swagger, collection Postman, Dockerfiles, compose, CI GitHub Actions, README. **Publié sur GitHub** (`hey-majdouline/employee-management-system`, commit `1a1447b`) avec **CI verte au 1er run** (3/3 jobs : backend 20 tests sur PostgreSQL 18, frontend build + 24 tests, images Docker). Restent : `docker compose` local, déploiement cloud (guide `docs/deployment.md`), Playwright (T59) |

> **Légende :** ✅ Fait = écrit **et vérifié** (compile, démarre, testé) · 🔄 En cours = écrit, en attente de compilation/validation · ⏳ À faire.
> **À date (23/12/2026)** : socle S1–S10 vérifié localement sur le poste (JDK 25, Maven 3.9.16, Node 26, PostgreSQL 18 portable) puis publié sur GitHub (`hey-majdouline/employee-management-system`, branche `main`, commit `1a1447b`). La CI GitHub Actions a tourné avec succès au 1er push : backend `mvn verify` sur PostgreSQL 18 (20 tests), frontend `npm ci` + build + 24 tests, build des images Docker backend et frontend. Restent hors poste : `docker compose up` en local, déploiement cloud (Vercel + Railway + Neon, voir `docs/deployment.md` ; Neon et Railway sont en ligne, Vercel à finaliser), tests E2E Playwright (T59).

### Éléments « pro » intégrés au socle (coût faible, valeur forte)

- **Swagger UI / OpenAPI** + collection **Postman** dès la Phase 2.
- **Flyway** (schéma versionné) + `ddl-auto=validate`.
- **ProblemDetail (RFC 9457)** pour toutes les erreurs.
- **Audit log** des actions sensibles (valeurs sensibles masquées).
- **Données de démonstration** (profil `dev` uniquement) + admin initial par variables d'environnement.
- **Pagination, tri, recherche** sur toutes les listes.
- **Verrouillage optimiste** (`@Version`) sur les entités concurrentes.
- **Tests d'intégration sur PostgreSQL réel** (Testcontainers) et tests de scoping (403 hors équipe).
- **Docker** multi-stage (backend JRE, frontend Nginx) + **CI GitHub Actions**.

---

## 2. Backlog — à faire plus tard (TODO list)

Légende : **Priorité** P2 = juste après le socle, P3 = confort, P4 = évolution / hors périmètre V1. **Effort** S (< 1 j), M (1–3 j), L (> 3 j).

### 2.1 Sécurité & comptes

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T01 | Mot de passe oublié par e-mail (token à usage unique, expiration 30 min) | Autonomie des utilisateurs ; nécessite SMTP | P3 | M |
| T02 | Authentification à deux facteurs (TOTP) pour ADMIN et RH | Sécurité renforcée sur les comptes sensibles | P3 | M |
| T03 | Historique des connexions (succès/échec, IP, user-agent) | Détection d'activité suspecte | P3 | S |
| T04 | Multi-rôles par utilisateur (`user_roles`) | Souplesse d'organisation (ex. RH + manager) | P3 | M |
| T05 | Rate limiting sur `/auth/login` et `/auth/refresh` | Protection contre le brute force distribué | P3 | S |
| T06 | Captcha sur la page de login (après N échecs) | Anti-bot | P4 | S |
| T07 | Politique de mot de passe configurable + historique des 5 derniers mots de passe | Conformité ANSSI / ISO 27001 | P4 | M |
| T08 | Sessions actives : liste et révocation à distance | Contrôle par l'utilisateur de ses appareils | P3 | S |

### 2.2 Organisation & employés

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T09 | Organigramme graphique (arbre hiérarchique) | Vision immédiate de l'organisation | P2 | M |
| T10 | Photo de profil (upload + recadrage) | Interface plus humaine, trombinoscope | P2 | M |
| T11 | Import / export CSV ou Excel des employés | Onboarding en masse, reporting | P2 | M |
| T12 | Onboarding / offboarding : checklist de tâches à la création / archivage | Professionnalise le cycle de vie de l'employé | P3 | M |
| T13 | Historique des affectations (département, poste, manager, salaire) | Traçabilité RH, audits | P3 | M |
| T14 | Contrats de travail (type, début, fin, documents) et alertes de fin de contrat | Base d'une vraie gestion RH | P3 | L |
| T15 | Multi-sites / multi-entreprises (`tenant_id`) | Ouverture à plusieurs entités | P4 | L |
| T16 | Annuaire interne avec recherche avancée (filtres combinés, tri) | Adoption par les collaborateurs | P3 | S |

### 2.3 Congés

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T17 | Calendrier d'équipe (vue mensuelle des congés et absences) | Planification visuelle, évite les chevauchements dans l'équipe | P2 | M |
| T18 | Demi-journées de congé (matin / après-midi) | Précision RH (schéma déjà prêt : `NUMERIC(5,2)`) | P2 | M |
| T19 | Délégation de validation (manager absent → suppléant) | Le workflow ne se bloque pas pendant les vacances | P2 | M |
| T20 | Pièces jointes aux demandes (arrêt maladie, justificatifs) | Conformité légale | P2 | M |
| T21 | Prorata des droits à l'embauche et à la sortie | Exactitude des soldes | P3 | M |
| T22 | Congés récurrents / planifiés à l'avance (ex. fermeture annuelle) | Gestion des périodes collectives | P3 | M |
| T23 | Consultation du solde par l'employé pour l'année suivante + simulation | Transparence | P3 | S |
| T24 | Rappels automatiques (demandes en attente depuis > 48 h) | Réduction des délais de traitement | P3 | S |

### 2.4 Pointage, absences & temps

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T25 | Multi-sessions par jour (pauses déjeuner) via table `attendance_punches` | Exactitude des heures travaillées | P2 | L |
| T26 | Pointage par QR code / NFC / mobile | Modernise le pointage | P3 | L |
| T27 | Télétravail / pointage à distance avec géolocalisation optionnelle | Souplesse, conformité | P4 | L |
| T28 | Restriction par plage IP ou réseau d'entreprise | Sécurité du pointage | P3 | S |
| T29 | Export des feuilles de temps (CSV / Excel / PDF) | Paie et reporting | P2 | M |
| T30 | Heures supplémentaires et récupération | Gestion complète du temps | P3 | L |
| T31 | Correction des absences en masse (plage de dates, sélection multiple) | Gain de temps RH | P2 | S |
| T32 | Statistiques de ponctualité par équipe et tendances mensuelles | Pilotage RH | P3 | M |
| T33 | Jours fériés multi-pays / par site + import d'un calendrier | Multi-localisations | P4 | M |

### 2.5 Documents administratifs

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T34 | Modèles PDF personnalisables (logo, cachet, signature, mise en page) | Image professionnelle de l'entreprise | P2 | M |
| T35 | QR code / code de vérification sur les documents | Authentification des attestations | P3 | M |
| T36 | Signature électronique (image ou certificat) | Dématérialisation complète | P4 | L |
| T37 | Stockage objet S3 / MinIO (remplacement du filesystem) | Scalabilité, sauvegarde | P3 | M |
| T38 | Génération en lot (ex. attestations de présence pour toute une équipe) | Gain de temps RH | P3 | M |
| T39 | Historique des téléchargements de documents | Traçabilité | P3 | S |
| T40 | Modèles multilingues (FR / EN / AR) | Entreprises internationales | P4 | M |

### 2.6 Notifications & communication

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T41 | Notifications temps réel (SSE ou WebSocket) | Expérience moderne | P2 | M |
| T42 | Notifications par e-mail (SMTP + templates HTML) | Informe même hors connexion | P2 | M |
| T43 | Notifications push navigateur (Web Push / PWA) | Engagement | P4 | M |
| T44 | Centre de préférences de notification par utilisateur | Respect du choix des utilisateurs | P3 | S |
| T45 | Rappels planifiés (fin de contrat, congés à venir, soldes) | Proactivité RH | P3 | M |

### 2.7 Dashboards, rapports & pilotage

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T46 | Tableau de bord enrichi : courbes d'évolution (effectifs, absentéisme, congés) sur 12 mois | Pilotage RH | P2 | M |
| T47 | Export des rapports en PDF / Excel | Diffusion aux directions | P2 | M |
| T48 | Rapports planifiés envoyés par e-mail (mensuel, trimestriel) | Automatisation | P3 | M |
| T49 | Rapport d'absentéisme (taux, motifs, coûts estimés) | Indicateur RH clé | P3 | M |
| T50 | Filtres avancés sur les dashboards (période, département, poste) | Analyse fine | P2 | S |
| T51 | Journal d'audit avancé : filtres, recherche, export, purge/rétention | Conformité et enquêtes internes | P3 | M |

### 2.8 Frontend & expérience utilisateur

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T52 | Mode sombre (design tokens déjà prêts) | Confort visuel | P3 | S |
| T53 | Internationalisation FR / EN (et AR avec RTL) | Ouverture internationale | P3 | L |
| T54 | Application installable (PWA) + mode hors-ligne partiel | Usage mobile / réseau instable | P4 | L |
| T55 | Accessibilité avancée (audit RGAA / WCAG AA, navigation clavier complète) | Conformité et inclusion | P3 | M |
| T56 | Tour guidé au premier login + centre d'aide | Adoption rapide | P3 | S |
| T57 | Recherche globale (employés, demandes, documents) | Productivité | P3 | M |
| T58 | Page 404 / 403 / 500 illustrées et journalisation frontend (Sentry) | Finition professionnelle | P3 | S |

### 2.9 Qualité, DevOps & exploitation

| ID | Fonctionnalité | Valeur ajoutée | Priorité | Effort |
|---|---|---|---|---|
| T59 | Tests E2E Playwright (parcours critiques) | Non-régression de bout en bout | P2 | M |
| T60 | Tests de charge (k6 / Gatling) sur les endpoints clés | Tenue à l'échelle | P3 | M |
| T61 | Analyse de qualité : SonarQube / SpotBugs / OWASP Dependency-Check | Dette technique et sécurité | P3 | M |
| T62 | Audit de sécurité (OWASP ZAP, revue des dépendances, pénétration test) | Conformité | P3 | M |
| T63 | Monitoring : Prometheus + Grafana (métriques Actuator), centralisation des logs | Exploitation professionnelle | P3 | L |
| T64 | Déploiement automatisé (CD) : Render / Railway / VPS + HTTPS (Let's Encrypt) | Mise en ligne réelle | P2 | M |
| T65 | Sauvegardes automatiques PostgreSQL (`pg_dump` planifié) + procédure de restauration | Continuité de service | P2 | S |
| T66 | Migrations de données / scripts de maintenance + documentation d'exploitation | Maturité | P3 | S |
| T67 | Environnement de staging (pré-production) | Validation avant production | P3 | M |

---

## 3. Hors périmètre V1 (assumé)

Paie et bulletins de paie, recrutement, formation, évaluation de performance, gestion des immobilisations, comptabilité, application mobile native, biométrie. Ces sujets pourront être étudiés comme extensions séparées.

---

## 4. Règle de travail

- Le **socle (S1 → S10)** est développé, testé et vérifié phase par phase.
- Le backlog est tenu à jour dans ce fichier : une fonctionnalité T-xx passe en « en cours » puis « fait » avec sa PR/commit de référence.
- Aucune fonctionnalité du backlog n'est commencée avant que le socle correspondant soit terminé et testé.
