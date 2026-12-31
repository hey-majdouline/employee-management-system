# Employee Management System (EMS)

Application web de gestion des ressources humaines : employés, départements et postes, congés, pointage, absences, documents administratifs, notifications, tableaux de bord et statistiques.

> **État actuel (23/12/2026) — Phase 2 (implémentation du socle) : fonctionnelle et vérifiée localement.**
> Backend Spring Boot + PostgreSQL, frontend React/TypeScript, sécurité JWT/RBAC, tests unitaires + intégration + scénarios de fumée API exécutés avec succès. Docker/CI/Postman fournis (non exécutés sur le poste de développement, faute de droits administrateur pour Docker).

## Documentation

| Document | Contenu |
|---|---|
| [Analyse fonctionnelle](docs/phase-1/01-analyse-fonctionnelle.md) | Acteurs, matrice de permissions, workflows, périmètre V1, exigences non fonctionnelles |
| [Architecture technique](docs/phase-1/02-architecture-technique.md) | Vue d'ensemble, stack, sécurité, API, frontend, tests, Docker, arborescence, ADR, roadmap |
| [Modèle de données](docs/phase-1/03-modele-de-donnees.md) | ERD, dictionnaire des 22 tables, contraintes, index, règles de calcul, seed |
| [Questions ouvertes](docs/phase-1/04-questions-ouvertes.md) | Ambiguïtés du cahier des charges et propositions par défaut (Q01–Q18) |
| [Feuille de route & TODO list](docs/roadmap-todo.md) | Socle (S1–S10) et backlog priorisé (T01–T67) |
| [Guide de déploiement gratuit](docs/deployment.md) | Vercel (frontend) + Railway (backend Docker) + Neon (PostgreSQL) : étapes, variables, checklist, dépannage |
| [Collection Postman](docs/postman/EMS.postman_collection.json) | Tous les endpoints clés (Auth, Employés, Congés, Pointage, Documents, Admin) |

## Stack

| Couche | Technologies |
|---|---|
| Frontend | React 19, TypeScript (strict), Vite 8, React Router 7, Axios, CSS design tokens (aucune librairie UI lourde), Recharts, Vitest + React Testing Library |
| Backend | Java 25, Spring Boot 4.2.1 (Web MVC, Security 7, OAuth2 Resource Server / Nimbus JWT, Data JPA / Hibernate 7, Validation, Flyway, Actuator), springdoc-openapi 3.3, OpenPDF 3.0.8, Lombok |
| Base de données | PostgreSQL 18 (migrations Flyway `V1` schéma + `V2` seed, `ddl-auto=validate`) |
| Tests | JUnit 5, Mockito, AssertJ, test d'intégration Spring Boot sur PostgreSQL réel ; Vitest + Testing Library ; scripts PowerShell de fumée API (69 + 72 vérifications) |
| Outils | Maven 3.9, npm, Docker / Docker Compose, GitHub Actions, Postman, Swagger UI |

## Fonctionnalités livrées (socle S1–S10)

- **Authentification & sécurité** : login JWT HS256 (15 min) avec claims `email`, `role`, `perms`, `mustChange`, `employeeId` ; refresh token opaque (48 octets, hash SHA-256 en base, rotation à chaque usage, réutilisation → révocation de toutes les sessions) dans un cookie `HttpOnly; SameSite=Strict` limité à `/api/v1/auth` ; logout ; changement de mot de passe obligatoire au premier login (`MustChangePasswordFilter`) ; politique de mot de passe (12 caractères, 3 catégories) ; verrouillage 15 min après 5 échecs ; audit des connexions.
- **RBAC** : 4 rôles (`ADMIN`, `HR_MANAGER`, `MANAGER`, `EMPLOYEE`), 37 permissions `PERM_<code>` via `@PreAuthorize`, contrôle de périmètre côté service (403 hors équipe), menus filtrés côté frontend.
- **Utilisateurs & rôles** : création avec mot de passe temporaire à usage unique, mise à jour e-mail/rôle, activation/désactivation (révocation des sessions), réinitialisation de mot de passe, protection du dernier administrateur, édition des permissions d'un rôle.
- **Organisation & employés** : départements, postes, jours fériés configurables, employés (création compte + dossier + soldes de congés + numéro `EMP-xxxx`), recherche/pagination/filtres, équipe du manager, archivage/réactivation (désactive/réactive le compte), auto-modification de ses coordonnées, salaire visible RH uniquement.
- **Congés** : types configurables, soldes annuels (30 jours par défaut, report paramétrable), décompte en jours ouvrés hors week-end et jours fériés, anti-chevauchement, contrôle du solde à la soumission, workflow sans validation par soi-même : `PENDING_MANAGER` → `PENDING_HR` → `APPROVED`/`REJECTED_*` (sans manager : `PENDING_HR`), **les demandes d'un responsable RH sont routées directement à l'administrateur** (`PENDING_HR`, validateur = `ADMIN`, sans avis manager ni auto-validation ; l'admin ne voit et ne valide que les demandes RH), débit du solde à l'approbation RH (verrou pessimiste), annulation (remboursement uniquement si `APPROVED` avant le début), historique complet des décisions, notifications à chaque étape.
- **Pointage, absences, paramètres** : un pointage par employé et par jour (`OPEN` → `PRESENT`/`INCOMPLETE`), heure de début/fin/tolérance issues des paramètres, calcul retard / départ anticipé / minutes travaillées, clôture de journée planifiée et détection automatique des absences injustifiées, corrections RH justifiées avec journal ancien/nouvelle valeur, absences manuelles (justifiées / injustifiées / congé), **justification d'absence par l'employé** depuis « Mon pointage » (motif obligatoire + **pièce jointe facultative** : PDF, image JPG/PNG/WEBP, Word DOC/DOCX ou ODT, 10 Mo max, type contrôlé par extension et signature binaire ; absence laissée injustifiée tant que le service RH n'a pas validé) puis **acceptation ou refus motivé par les RH** (notification à l'employé, nouvelle soumission possible après refus, journal d'audit), **téléchargement sécurisé du justificatif** par son propriétaire, son manager et les RH, paramètres applicatifs modifiables (entreprise, horaires, jours travaillés, devise, fuseau).
- **Documents administratifs** : 4 types (attestation de travail, de salaire, de présence, certificat de travail), demande avec motif et destinataire, unicité d'une demande en attente par type, validation/refus/annulation, génération PDF OpenPDF (référence `DOC-{TYPE}-{YYYY}-{SEQ}`), stockage fichiers, téléchargement sécurisé (propriétaire ou RH), certificat de travail réservé aux employés archivés.
- **Notifications** : in-app, badge non lus (polling 30 s), lecture individuelle et globale.
- **Interface & thème** : design tokens CSS, **mode clair / mode sombre** au choix de l'utilisateur (bouton dans la barre supérieure, menu utilisateur et écran de connexion), préférence mémorisée dans le navigateur (`localStorage`), thème appliqué avant le premier rendu (pas de flash), graphiques Recharts adaptés aux deux thèmes.
- **Tableaux de bord** : `self` (soldes, pointage du jour, demandes, documents), `team` (manager), `hr`, `global` (admin).
- **Audit** : journal append-only des actions sensibles (valeurs sensibles masquées récursivement : mots de passe, tokens, salaire), consultation paginée et filtrable.

## Démarrage rapide

### Option A — Développement local (sans Docker)

Prérequis : **JDK 25**, **Maven 3.9+**, **Node.js 26**, **PostgreSQL 18** (base `ems`, utilisateur `ems`/`ems`). Par défaut le backend attend PostgreSQL sur `localhost:55432` (base locale portable) — adaptez `DB_URL` si votre PostgreSQL écoute sur `5432`.

```powershell
# Terminal 1 — backend (http://localhost:8080)
cd backend
$env:JAVA_HOME = "C:\Program Files\JetBrains\IntelliJ IDEA 2026.3.1\jbr"   # ou votre JDK 25
$env:EMS_DEMO_DATA = "true"                                              # données de démonstration (dev)
mvn spring-boot:run                       # ou : java -jar target/ems-backend-1.0.0.jar

# Terminal 2 — frontend (http://localhost:5173, proxy /api → 8080)
cd frontend
npm install
npm run dev
```

Au premier démarrage, Flyway applique `V1` et `V2`, un compte administrateur est créé depuis `EMS_ADMIN_EMAIL` / `EMS_ADMIN_PASSWORD` (changement de mot de passe obligatoire à la première connexion) et, si `EMS_DEMO_DATA=true`, un jeu de démonstration est inséré (ne jamais activer en production).

- Application : <http://localhost:5173>
- Swagger UI : <http://localhost:8080/swagger-ui.html> — OpenAPI : <http://localhost:8080/v3/api-docs>
- Santé : <http://localhost:8080/actuator/health>

### Option B — Docker Compose

> `docker compose up` n'a pas pu être lancé sur le poste de développement (Docker Desktop indisponible sans droits administrateur) ; en revanche, la **CI GitHub Actions construit les deux images Docker avec succès** (job « Build des images Docker »).

```bash
# Développement complet (db + backend + frontend Nginx) → http://localhost:5173
docker compose up --build

# Production (seul Nginx est exposé ; secrets obligatoires via .env)
cp .env.example .env    # renseigner POSTGRES_PASSWORD, JWT_SECRET, EMS_ADMIN_*…
docker compose -f docker-compose.prod.yml up -d --build
```

### Comptes de démonstration (`EMS_DEMO_DATA=true`)

Chaque rôle a son propre espace (menus et données filtrés par permissions et par périmètre) : l'employé voit uniquement ses congés, pointages, documents et son profil ; le manager voit son tableau de bord d'équipe, **son équipe** (et uniquement elle), les demandes de congé et présences de son équipe.

| Rôle | E-mail | Mot de passe |
|---|---|---|
| ADMIN | `admin@ems.local` | `Admin@123456` (changement forcé au 1er login) |
| HR_MANAGER | `rh@ems.local` | `Demo@123456` |
| MANAGER (DG) | `dg@ems.local` — Nadia Khelifi | `Demo@123456` |
| MANAGER IT | `manager@ems.local` — Karim Trabelsi | `Demo@123456` |
| MANAGER Finance | `manager2@ems.local` — Salma Idrissi | `Demo@123456` |
| MANAGER Commercial | `manager3@ems.local` — Yassine El Fassi | `Demo@123456` |
| EMPLOYEE | `employe@ems.local`, `employe2@ems.local`, `employe4@ems.local` (IT) ; `employe3@ems.local`, `employe5@ems.local`, `employe6@ems.local` (Finance) ; `employe7@ems.local`, `employe8@ems.local`, `employe9@ems.local` (Commercial) | `Demo@123456` |

**Équipes de démonstration (plusieurs managers, chacun avec son équipe) :**

| Équipe | Manager | Membres |
|---|---|---|
| IT | Karim Trabelsi (`manager@ems.local`) | Leila Gharbi (`employe@ems.local`), Youssef Ayari (`employe2@ems.local`), Mehdi Alaoui (`employe4@ems.local`) |
| Finance | Salma Idrissi (`manager2@ems.local`) | Sarra Mejri (`employe3@ems.local`), Omar Bennani (`employe5@ems.local`), Nada Chraibi (`employe6@ems.local`) |
| Commercial | Yassine El Fassi (`manager3@ems.local`) | Imane Lahlou (`employe7@ems.local`), Anas Berrada (`employe8@ems.local`), Rania Tazi (`employe9@ems.local`) |

La DG (Nadia Khelifi) et la responsable RH (Amina Ben Salah) chapeautent les trois équipes.

**Règles de gestion des équipes (garanties côté backend, testées par `TeamManagementIntegrationTest`) :**

- **R1 — Manager = rôle `MANAGER`** : un employé ne peut être choisi comme manager que si son compte a le rôle `MANAGER` et qu'il est actif (un simple employé ou un RH ne peut pas encadrer une équipe).
- **R2 — Organigramme sans cycle** : impossible de créer une relation circulaire (A manager de B et B manager de A) ou d'être son propre manager.
- **R3 — Manager avec équipe protégé** : impossible d'archiver un manager qui a encore des membres actifs dans son équipe ou des demandes de congé en attente de sa validation ; impossible aussi de lui retirer son rôle `MANAGER` ou de désactiver son compte via Administration → Utilisateurs tant que son équipe n'est pas réaffectée.
- **R4 — Changement de manager** : les demandes de congé en `PENDING_MANAGER` de l'employé sont automatiquement **réaffectées au nouveau manager** (notification + ligne d'historique `REASSIGNED`), ou **routées vers le service RH** (`PENDING_HR`) s'il n'a plus de manager.
- **R5 — Formulaire employé** : le champ « Manager » ne propose que les employés actifs ayant le rôle `MANAGER` (`GET /api/v1/employees/managers`), avec le libellé « Nom Prénom — Poste ».

## Dépôt GitHub

Le projet est publié sur **<https://github.com/hey-majdouline/employee-management-system>** (branche `main`, commit initial `1a1447b`, 180 fichiers, CI verte).

```powershell
# Récupérer le projet sur une autre machine
git clone https://github.com/hey-majdouline/employee-management-system.git

# Publier une modification (Git Credential Manager s'authentifie une seule fois)
git add -A
git commit -m "feat: description de la modification"
git push
```

Pense à renseigner la description du dépôt et les *topics* sur GitHub (`spring-boot`, `react`, `typescript`, `postgresql`, `docker`, `rbac`, `jwt`, `full-stack`) et à l'épingler sur ton profil pour ton portfolio.

## Déploiement gratuit (portfolio en ligne)

Voir [docs/deployment.md](docs/deployment.md) — architecture **Vercel (frontend) + Railway (backend Docker) + Neon (PostgreSQL)**, 100 % gratuite, sans carte bancaire et sans expiration de la base :

1. **Neon** : base PostgreSQL (plan Free permanent) → récupérer l'URL JDBC. ✅ en ligne.
2. **Railway** : service Docker (dossier `backend`, plan Free : 5 $ de crédit d'usage offert par mois, sans carte) + variables d'environnement (`DB_URL`, `JWT_SECRET`, `EMS_DEMO_DATA=true`, `APP_COOKIE_SECURE=true`…). ✅ en ligne : `https://employee-management-system-production-6e5df4e1.up.railway.app/actuator/health` → `UP`.
3. **Vercel** : importer le dépôt (dossier `frontend`) ; `frontend/vercel.json` pointe déjà vers Railway → le rewrite `/api/*` garde un cookie `SameSite=Strict` same-origin. ✅ en ligne : **<https://employee-management-system-omega-tan.vercel.app>**.

**Démo en ligne :** <https://employee-management-system-omega-tan.vercel.app> — connexion `rh@ems.local` / `Demo@123456` (données de démonstration, `EMS_DEMO_DATA=true`). Le service Railway s'endort après 5–10 min sans visite : le premier appel peut prendre quelques dizaines de secondes.

Le guide détaille les variables, la checklist post-déploiement (session au rechargement, PDF, admin) et le dépannage (dont les erreurs réelles rencontrées : Root Directory, `DB_URL`, port du domaine). Vérifications en ligne effectuées : `/actuator/health` 200 (`UP`), `/v3/api-docs` 200, page Vercel 200, rewrite SPA `/dashboard` 200, `/api/v1/auth/me` sans token → 401 `ProblemDetail` JSON, connexion `rh@ems.local` → 200 + cookie `HttpOnly; SameSite=Strict`, `/api/v1/auth/refresh` → 200.

## Tests et vérifications

| Vérification | Commande | Résultat (31/12/2026) |
|---|---|---|
| Compilation + tests frontend | `cd frontend && npm run build` | ✅ `tsc --noEmit` + build Vite OK (710 modules) |
| Tests frontend (Vitest) | `cd frontend && npm test` | ✅ 5 fichiers, 30 tests (dont 3 sur le thème clair/sombre, 1 sur les icônes SVG et 2 sur la redirection après connexion) |
| Tests backend (JUnit 5 + Mockito + intégration PostgreSQL) | `cd backend && mvn test` | ✅ 34 tests, 0 échec (4 classes unitaires + 3 classes d'intégration : 7 scénarios de workflow de congé dont demandes RH validées par l'admin et isolation des équipes, 6 scénarios de gestion d'organigramme R1–R5 et 4 scénarios de justification d'absence employé → validation/refus RH avec ou sans pièce jointe) |
| Scénarios de fumée API (PowerShell, sur le jar réel + PostgreSQL 18) | `ems-smoke1.ps1` puis `ems-smoke2.ps1` | ✅ 69 + 72 vérifications, 0 échec |
| CI GitHub Actions ([premier run](https://github.com/hey-majdouline/employee-management-system/actions/runs/51553467750), 24/12/2026) | `push` sur `main` | ✅ 3/3 jobs verts : backend `mvn verify` sur PostgreSQL 18 (20 tests), frontend `npm ci` + build + 24 tests, build des images Docker backend + frontend |

> Les tests backend (`mvn test` / `mvn verify`) incluent les tests d'intégration `@SpringBootTest` : ils nécessitent un PostgreSQL 18 accessible via `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` (par défaut `jdbc:postgresql://localhost:55432/ems`, base vide ou non — Flyway applique les migrations ; chaque test est annulé par rollback). En CI, un service `postgres:18-alpine` est fourni et `DB_URL` pointe sur `localhost:5432`.

Ce que couvrent les tests backend : `WorkingDayCalculator` (week-end, fériés, semaine configurée), `PasswordPolicy`/`PasswordGenerator`, `JwtService` (claims, expiration, secret, signature), `PdfService` (4 types de PDF + champs optionnels), `LeaveWorkflowIntegrationTest` (workflow complet avec débit/remboursement du solde, refus 403/409/422, demandes d'un responsable RH routées directement à l'administrateur — approbation avec débit, refus sans débit, périmètre admin limité aux demandes RH, auto-validation interdite — et isolation de plusieurs équipes : chaque manager ne voit que les demandes de son équipe) `TeamManagementIntegrationTest` (rôle MANAGER obligatoire pour encadrer, anti-cycle, protection archivage/rétrogradation/désactivation d'un manager avec équipe ou validation en attente, réaffectation des congés en attente lors d'un changement de manager, liste des managers filtrée) et `AbsenceJustificationIntegrationTest` (soumission par l'employé, absence laissée injustifiée en attente, 409 sur doublon ou sur justification déjà traitée, 403 pour l'absence d'un autre employé, acceptation RH qui passe l'absence en justifiée, refus motivé puis nouvelle soumission, 422 sur absence déjà justifiée ; pièce jointe PDF stockée puis téléchargée par le propriétaire, son manager et les RH, 403 pour un autre employé ou un manager hors équipe, remplacement par un fichier Word après refus avec suppression de l'ancien fichier, refus des extensions interdites, des contenus incohérents avec l'extension, des motifs vides et 404 sans pièce jointe) — contexte Spring + sécurité + PostgreSQL réels, rollback par test.

Ce que couvrent les scénarios de fumée : healthcheck, login des 4 rôles, cookie `HttpOnly`/`SameSite=Strict`, rotation du refresh token, RBAC (403), `mustChangePassword` (blocage + changement), dashboard `me`/`team`/`hr`/`global`, workflow de congé complet (manager → RH, débit, remboursement, chevauchement, solde insuffisant, date passée, auto-validation interdite), onboarding employé + compte + premier pointage (check-in/check-out/2e check-in 409), corrections RH + historique, absences (création, modification, RBAC), documents (création, doublon 409, refus, annulation, approbation + PDF téléchargé avec en-tête `%PDF`, certificat réservé aux archivés, RBAC téléchargement), notifications (compteur, lecture individuelle, tout lire), paramètres (mise à jour, restauration, RBAC, clé inconnue), rôles/permissions, utilisateurs (création, doublon, verrouillage après 5 échecs, réinitialisation, désactivation + révocation des sessions, réactivation), logout + refresh refusé, audit, archivage/réactivation d'employé.

> Les données de démonstration et les modifications faites par les scénarios de fumée sont réinitialisées par le script `ems-restart.ps1` (reset du schéma `public` + redémarrage du jar). Les scripts se trouvent hors du dépôt, dans `%TEMP%\opencode\` sur le poste de développement.

## Variables d'environnement principales

Voir [`.env.example`](.env.example) pour la liste complète.

| Variable | Défaut (dev) | Rôle |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `jdbc:postgresql://localhost:55432/ems` / `ems` / `ems` | Connexion PostgreSQL |
| `JWT_SECRET` | secret de dev (≥ 32 octets) | Clé HS256 — **à surcharger en production** |
| `JWT_ACCESS_TTL` / `JWT_REFRESH_TTL` | `15m` / `7d` | Durées access / refresh token |
| `APP_COOKIE_SECURE` | `false` | `true` derrière HTTPS en production |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://127.0.0.1:5173` | Origines autorisées |
| `EMS_ADMIN_EMAIL` / `EMS_ADMIN_PASSWORD` | `admin@ems.local` / `Admin@123456` | Compte administrateur initial |
| `EMS_DEMO_DATA` | `false` | Jeu de démonstration (dev uniquement) |
| `EMS_JOBS_ENABLED`, `EMS_DAY_CLOSE_CRON`, `EMS_YEAR_ROLLOVER_CRON` | `true`, `0 30 23 * * *`, `0 5 0 1 1 *` | Clôture de journée + bascule des soldes |
| `APP_TIMEZONE` | `Africa/Casablanca` | Fuseau de référence (devise par défaut : `MAD`) |
| `APP_STORAGE_PATH` | `./data/storage` | Stockage des PDF générés |
| `VITE_API_URL` | `/api/v1` | URL de base de l'API côté frontend |

## Arborescence

```
.
├── backend/                  Spring Boot 4.2 (Java 25)
│   ├── src/main/java/com/ems/
│   │   ├── audit/            Journal d'audit (JdbcTemplate, masquage)
│   │   ├── attendance/       Pointage, absences, corrections, jobs
│   │   ├── common/           PageResponse, ApiException, GlobalExceptionHandler (ProblemDetail)
│   │   ├── config/           AppProperties, DataInitializer, SecurityConfig, OpenAPI
│   │   ├── dashboard/        Dashboards self/team/hr/global
│   │   ├── document/         Demandes, PDF OpenPDF, FileStorageService
│   │   ├── employee/         Employés, accès équipe (TeamAccessService)
│   │   ├── leave/            Types, soldes, demandes, WorkingDayCalculator
│   │   ├── notification/     Notifications in-app
│   │   ├── organization/     Départements, postes, jours fériés
│   │   ├── security/         JwtService, filtres, RefreshTokenService, PasswordPolicy
│   │   ├── settings/         Paramètres applicatifs
│   │   └── user/             Auth, utilisateurs, rôles, permissions
│   ├── src/main/resources/   application.yml + db/migration (V1, V2)
│   ├── src/test/java/com/ems  Tests unitaires + intégration
│   ├── Dockerfile
│   └── pom.xml
├── frontend/                 React 19 + TypeScript + Vite
│   ├── src/
│   │   ├── features/         auth, dashboard, profile, leave, attendance, documents,
│   │   │                     notifications, employees, organization, admin
│   │   ├── layout/           AppLayout (sidebar par rôle, topbar, badge non lus)
│   │   ├── shared/           api (Axios + refresh single-flight), auth (contexte + guards),
│   │   │                     components/ui, hooks/useApi, lib/format
│   │   ├── styles/global.css Design tokens + composants
│   │   ├── test/             setup Vitest
│   │   ├── App.tsx / main.tsx
│   │   └── *.test.ts(x)
│   ├── nginx.conf            SPA + reverse proxy /api → backend:8080
│   ├── vercel.json           Rewrites Vercel (proxy /api → backend, fallback SPA)
│   ├── Dockerfile
│   └── package.json
├── docs/
│   ├── phase-1/              Dossier de conception (4 documents)
│   ├── postman/              Collection Postman v1
│   ├── deployment.md         Guide de déploiement gratuit Vercel + Railway + Neon
│   └── roadmap-todo.md       Feuille de route et backlog
├── .github/workflows/ci.yml  CI : backend (PostgreSQL 18 en service), frontend, images Docker
├── docker-compose.yml        Développement (db + backend + frontend)
├── docker-compose.prod.yml   Production (secrets obligatoires, db interne)
├── .env.example
├── .editorconfig
└── .gitignore
```

## Sécurité — points clés

- Access token conservé **uniquement en mémoire** côté navigateur ; jamais dans `localStorage`.
- Refresh token opaque haché en base, rotation systématique, détection de réutilisation → révocation de toutes les sessions de l'utilisateur.
- Mots de passe BCrypt (coût 12), mot de passe temporaire généré (16 caractères, 4 catégories) affiché une seule fois.
- Changement de mot de passe obligatoire au premier login et après réinitialisation : toutes les routes `/api/v1/**` hors `/api/v1/auth/**` répondent 403 (`MustChangePasswordFilter`).
- Erreurs normalisées `ProblemDetail` (RFC 9457) sans fuite de stacktrace ni de message interne.
- Journal d'audit avec masquage récursif des clés sensibles ; l'audit n'échoue jamais l'opération métier.
- En-têtes de sécurité Nginx (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`), images Docker backend en utilisateur non-root.

## Limites connues / restant à faire

- **Docker & CI** : dépôt GitHub en ligne et **CI GitHub Actions verte au 1er run** (tests backend sur PostgreSQL 18, build + tests frontend, build des images Docker). `docker compose up` en local reste non exécuté ici (Docker Desktop indisponible sans droits administrateur).
- **Déploiement en ligne** : Neon (base) et Railway (backend Docker) déployés et vérifiés en ligne (`/actuator/health` → `UP`) ; `frontend/vercel.json` pointe vers Railway. Reste à importer le dépôt sur Vercel (dossier `frontend`) avec ton compte et à mettre l'URL Vercel dans `APP_CORS_ALLOWED_ORIGINS` / `APP_FRONTEND_URL` sur Railway.
- **Tests E2E navigateur** (Playwright) et tests de charge : dans le backlog (T59, T60).
- **Fonctionnalités du backlog** (T01–T67) : non commencées, voir [docs/roadmap-todo.md](docs/roadmap-todo.md).

## Feuille de route

| Phase | Contenu | Statut |
|---|---|---|
| 1 | Analyse des besoins, architecture, modèle de données, questions | ✅ Terminée |
| 2–10 | Socle complet : monorepo, schéma/seed, auth & RBAC, organisation & employés, congés, pointage/absences/paramètres, documents PDF, notifications & dashboards, audit, frontend, tests, Docker/CI/Postman | ✅ Réalisé et vérifié localement (Docker/CI non exécutés ici) |
| Ensuite | Backlog priorisé T01–T67 | ⏳ À planifier |
