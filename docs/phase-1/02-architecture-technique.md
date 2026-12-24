# Phase 1 — Architecture technique

> **Objet :** définir l'architecture cible de l'EMS, les technologies retenues, les règles de conception, l'organisation du code et le plan de développement, avant d'écrire la moindre ligne de code.

---

## 1. Principes directeurs

1. **Monolithe modulaire** : un seul déployable backend, découpé en modules fonctionnels clairs (`auth`, `employee`, `leave`, `attendance`, `document`, …). Pas de microservices : l'équipe est réduite, le domaine est cohérent, et un monolithe bien modularisé est plus simple à développer, tester, déployer et expliquer.
2. **API-first** : le backend expose une API REST versionnée (`/api/v1`) documentée par OpenAPI/Swagger ; le frontend React est un client parmi d'autres.
3. **Stateless** : aucune session HTTP côté serveur ; l'identité est portée par un JWT d'accès courte durée.
4. **Défense en profondeur** : validation des DTO (Bean Validation), règles métier dans les services, contraintes dans PostgreSQL, autorisation sur les endpoints **et** scoping dans les services. Le frontend n'est jamais une couche de sécurité.
5. **Package-by-feature** : le code est organisé par domaine métier, pas par couche technique globale.
6. **La base de données est versionnée** : le schéma est créé et modifié exclusivement par des migrations Flyway (`ddl-auto = validate`).
7. **Tout est testé** : tests unitaires (Mockito), tests d'intégration (Testcontainers PostgreSQL), tests de sécurité (401/403/scoping).

---

## 2. Vue d'ensemble (C4 simplifié)

```mermaid
flowchart LR
    subgraph Client["Client"]
        U["Navigateur web<br/>SPA React + TypeScript"]
    end

    subgraph App["Application EMS (Docker)"]
        FE["Frontend<br/>Vite (dev) / Nginx (prod)"]
        BE["Backend Spring Boot 4.2<br/>API REST /api/v1<br/>Spring Security 7 + JWT"]
        DB[("PostgreSQL 18")]
        FS[("Stockage fichiers<br/>PDF générés")]
    end

    U -->|HTTPS| FE
    FE -->|"HTTPS JSON + JWT (Bearer)"| BE
    BE -->|"JDBC / JPA / Hibernate"| DB
    BE -->|"lecture / écriture"| FS
```

**Flux principaux :**

- Le navigateur charge la SPA React. En développement, Vite sert le frontend et proxifie `/api` vers le backend ; en production, Nginx sert les fichiers statiques et proxifie `/api` vers le backend (même origine → pas de CORS en production).
- Chaque appel API porte un access token JWT dans l'en-tête `Authorization: Bearer …`.
- Le backend valide le token, vérifie la permission, applique le scoping métier, lit/écrit dans PostgreSQL via JPA et renvoie du JSON (DTO).
- Les PDF sont générés par le backend, stockés sur un volume, et servis uniquement via un endpoint de téléchargement contrôlé.

---

## 3. Stack technique retenue

Versions stables vérifiées en **décembre 2026**. Les versions exactes seront figées dans `pom.xml` et `package.json` en Phase 2.

| Couche | Technologie | Version | Rôle / justification |
|---|---|---|---|
| Langage backend | Java (Eclipse Temurin) | **25 LTS** | LTS courant, compatible Spring Boot 4.2 ; alternative 21 LTS possible |
| Framework backend | Spring Boot | **4.2.x** | Version courante (support OSS long), starters modulaires, Spring Framework 7.1 |
| Sécurité | Spring Security | 7.2 (géré par Boot) | Filtre JWT, `@PreAuthorize`, BCrypt, en-têtes de sécurité |
| JWT | Spring Security OAuth2 Resource Server (Nimbus JOSE) | géré par Boot | Émission et validation JWT sans dépendance tierce ; alternative : jjwt |
| Persistance | Spring Data JPA + Hibernate ORM | géré par Boot | Repositories, entités, transactions |
| Base de données | PostgreSQL | **18** (image `postgres:18-alpine`) | Relationnel, contraintes fortes (`CHECK`, `EXCLUDE`), JSONB pour l'audit |
| Migrations | Flyway | géré par Boot | Schéma versionné, reproductible |
| Mapping DTO | MapStruct | 1.6.x | Mapping entité ↔ DTO généré à la compilation |
| Validation | Jakarta Bean Validation (Hibernate Validator) | géré par Boot | Validation déclarative des DTO |
| Documentation API | springdoc-openapi (Swagger UI) | 2.x/3.x compatible Boot 4 | Contrat OpenAPI généré, test manuel |
| PDF | OpenPDF | 2.x | Génération des attestations (licence LGPL/MPL, alternative iText AGPL exclue) |
| Build backend | Maven (via Maven Wrapper `mvnw`) | 3.9+ | Standard, reproductible |
| Frontend | React + TypeScript | React 19, TS 5.x | SPA typée |
| Build frontend | Vite | 8.x | Serveur de dev rapide, build optimisé |
| Routing | React Router | 8.x (data mode) | Routes, loaders, routes protégées |
| HTTP client | Axios | 1.x | Intercepteurs (ajout du Bearer, refresh automatique sur 401) |
| État serveur | TanStack Query | 5.x | Cache, invalidation, polling des notifications |
| Formulaires | React Hook Form + Zod | dernières stables | Formulaires performants, validation typée partagée |
| Graphiques | Recharts | 3.x | Dashboards |
| Dates | date-fns (locale `fr`) | 4.x | Formatage et calculs de dates |
| Styles | CSS Modules + design tokens CSS | – | CSS3 natif, pas de dépendance UI lourde (alternatives : Tailwind, MUI) |
| Tests backend | JUnit 5, Mockito, AssertJ, Testcontainers PostgreSQL, MockMvc | gérés par Boot | Unitaires, intégration, sécurité |
| Tests frontend | Vitest + React Testing Library | dernières stables | Tests de composants et hooks critiques |
| Conteneurs | Docker, Docker Compose, Nginx | – | Base de données en dev, stack complète en prod |
| CI | GitHub Actions | – | Build + tests à chaque push / PR |

> **Pourquoi Spring Boot 4.2 et pas 3.5 ?** Spring Boot 3.5 n'est plus supporté en OSS depuis juin 2026 et 4.0 s'arrête fin 2026. On part directement sur 4.2 (Java 25, Spring Security 7.2) pour un projet neuf. Les starters ont été modularisés dans Boot 4 (`spring-boot-starter-webmvc`, `spring-boot-starter-webmvc-test`, `spring-boot-starter-security-test`, …) : les noms exacts seront vérifiés au moment du setup (Phase 2).

---

## 4. Architecture backend

### 4.1 Organisation en modules (package-by-feature)

```mermaid
flowchart TB
    subgraph WEB["Couche web"]
        C["Controllers REST<br/>+ Bean Validation"]
        SEC["SecurityFilterChain<br/>JWT + RBAC"]
        EH["@RestControllerAdvice<br/>ProblemDetail"]
    end
    subgraph BIZ["Couche métier (@Transactional)"]
        S["Services métier"]
        ACC["AuthorizationService<br/>scoping self / team / all"]
        WF["Workflows : congés, pointage, documents"]
        PDF["PdfGenerator"]
        AUD["AuditService"]
        SCH["Schedulers<br/>clôture pointage, absences"]
    end
    subgraph DATA["Couche persistance"]
        R["Repositories Spring Data JPA"]
        E["Entités JPA"]
    end
    PG[("PostgreSQL 18")]
    M["Migrations Flyway"] -.-> PG
    C --> SEC --> S
    S --> ACC
    S --> WF
    S --> PDF
    S --> AUD
    S --> R
    SCH --> S
    R --> E --> PG
    EH -.-> C
```

### 4.2 Règles de conception

| Sujet | Règle |
|---|---|
| Couches | `Controller` (HTTP uniquement) → `Service` (règles métier, transactions) → `Repository` (accès données). Un controller n'appelle jamais un repository directement. |
| DTO | Toujours des `record` Java (`XxxRequest`, `XxxResponse`). **Les entités JPA ne sortent jamais** de la couche service. MapStruct convertit entité ↔ DTO. |
| DTO par rôle | Un même employé n'est pas sérialisé de la même façon pour un manager, un RH ou lui-même. Ex. `EmployeeSummaryResponse` (sans salaire) vs `EmployeeHrResponse` (avec salaire). |
| Validation | Bean Validation sur les DTO (`@NotBlank`, `@Email`, `@Future`, `@Positive`, `@Size`) + validations métier dans les services (`BusinessRuleException`). |
| Transactions | `@Transactional` sur les méthodes de service qui écrivent ; `@Transactional(readOnly = true)` pour les lectures. |
| Concurrence | `@Version` (verrouillage optimiste) sur `leave_requests`, `leave_balances`, `attendance_records`, `document_requests` → `OptimisticLockException` traduite en `409 Conflict`. |
| Erreurs | Format **ProblemDetail (RFC 9457)** : `type`, `title`, `status`, `detail`, `instance`, `code` métier, `errors[]` pour la validation. |
| Exceptions | Hiérarchie : `ResourceNotFoundException` (404), `BusinessRuleException` (422), `ConflictException` (409), `AccessDeniedException` (403), `AuthenticationException` (401), `ValidationException` (400). |
| Pagination | Toutes les listes sont paginées : `?page=0&size=20&sort=createdAt,desc` → `PageResponse<T>` (`content`, `page`, `size`, `totalElements`, `totalPages`). |
| Audit | `AuditService.record(action, entityType, entityId, oldValue, newValue)` appelé **explicitement** dans les services sensibles (pas de magie AOP en V1 : plus lisible et plus facile à tester). |
| Schedulers | `@Scheduled` dans un package `scheduler` par module ; horaires configurables via `app_settings` / `application.yml` ; idempotents (rejouables sans effet de bord). |
| Temps | Stockage en `TIMESTAMPTZ` (UTC) ; `work_date` calculée dans le fuseau `app.timezone` ; `Clock` injectable pour tester les jobs et les calculs de retard. |
| Mapping | MapStruct en composant Spring ; les mappers reçoivent les entités et produisent les DTO (jamais l'inverse pour les champs sensibles). |

### 4.3 Arborescence backend

```text
backend/
├── pom.xml
├── mvnw / mvnw.cmd
├── Dockerfile
└── src/
    ├── main/
    │   ├── java/com/ems/
    │   │   ├── EmsApplication.java
    │   │   ├── common/
    │   │   │   ├── config/          # OpenApiConfig, JacksonConfig, JpaAuditingConfig, ClockConfig
    │   │   │   ├── exception/       # GlobalExceptionHandler, exceptions métier
    │   │   │   ├── dto/             # PageResponse, ErrorResponse
    │   │   │   └── validation/      # validateurs personnalisés
    │   │   ├── security/
    │   │   │   ├── SecurityConfig.java
    │   │   │   ├── JwtProperties.java
    │   │   │   ├── TokenService.java          # émission / validation des JWT (Nimbus)
    │   │   │   ├── JwtAuthenticationConverter.java
    │   │   │   ├── UserPrincipal.java
    │   │   │   ├── auth/                      # AuthController, AuthService, RefreshTokenService, dto
    │   │   │   └── access/                    # AuthorizationService, TeamAccessService
    │   │   ├── user/                # User, Role, Permission, repositories, services, controllers, dto
    │   │   ├── organization/        # Department, Position, PublicHoliday, services, controllers
    │   │   ├── employee/            # Employee, repositories, services, controllers, mappers, dto
    │   │   ├── leave/               # LeaveType, LeaveBalance, LeaveRequest, LeaveRequestHistory,
    │   │   │                        # LeaveWorkflowService, LeaveBalanceService, controllers, dto
    │   │   ├── attendance/          # AttendanceRecord, AttendanceCorrection, Absence,
    │   │   │                        # AttendanceService, AbsenceService, scheduler, controllers
    │   │   ├── document/            # DocumentType, DocumentRequest, AdministrativeDocument,
    │   │   │                        # DocumentRequestService, PdfGenerator, FileStorageService
    │   │   ├── notification/        # Notification, NotificationService, controller
    │   │   ├── dashboard/           # DashboardService (requêtes d'agrégation), controller
    │   │   ├── audit/               # AuditLog, AuditService, AdminAuditController
    │   │   └── settings/            # AppSetting, SettingsService, controller
    │   └── resources/
    │       ├── application.yml
    │       ├── application-dev.yml
    │       ├── application-test.yml
    │       ├── application-prod.yml
    │       └── db/migration/        # V1__init_schema.sql, V2__seed_reference_data.sql, ...
    └── test/
        └── java/com/ems/            # tests unitaires et d'intégration, miroir des packages
```

---

## 5. Sécurité

### 5.1 Authentification (JWT + refresh token)

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant SPA as React (Axios)
    participant API as AuthController
    participant SEC as AuthenticationManager
    participant DB as PostgreSQL
    U->>SPA: email + mot de passe
    SPA->>API: POST /api/v1/auth/login
    API->>SEC: authenticate(email, password)
    SEC->>DB: charger user + rôle + permissions
    DB-->>SEC: hash BCrypt
    SEC-->>API: OK (ou BadCredentials)
    API->>DB: créer refresh token (hash SHA-256, expiration 7 j)
    API-->>SPA: access token JWT (15 min) + Set-Cookie refresh (HttpOnly, SameSite=Strict)
    SPA->>API: GET /api/v1/... + Authorization: Bearer
    API-->>SPA: 200 / 401
    Note over SPA,API: Sur 401 : POST /api/v1/auth/refresh (cookie) → nouvel access token
```

| Élément | Choix | Raison |
|---|---|---|
| Access token | JWT signé (HS256 avec secret ≥ 256 bits, ou RS256), durée **15 min**, claims : `sub` (userId), `role`, `authorities`, `iat`, `exp` | Court, sans état serveur ; porté en mémoire JS (jamais `localStorage`) |
| Refresh token | Chaîne aléatoire opaque (256 bits), durée **7 jours**, stocké **haché (SHA-256)** dans `refresh_tokens`, transmis dans un cookie `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth` | Non lisible par XSS, révocable (logout, désactivation, rotation) |
| Rotation | Chaque refresh émet un nouveau refresh token et révoque l'ancien (`replaced_by`) ; réutilisation d'un token révoqué → révocation de toute la famille | Détection de vol de token |
| Logout | Révoque le refresh token courant et supprime le cookie | – |
| Restauration de session | Au chargement de la SPA, appel `POST /auth/refresh` ; si 401 → page de login | L'access token n'est jamais persisté |
| Hachage des mots de passe | BCrypt, force 12 | Standard, adaptatif |
| Politique mot de passe | ≥ 12 caractères, 3 catégories sur 4 (minuscule, majuscule, chiffre, spécial) | À valider (Q12) |
| Brute force | `failed_login_attempts` + `locked_until` : verrouillage 15 min après 5 échecs ; compteur remis à zéro après succès | Protection basique sans dépendance externe |
| Premier login / reset | `must_change_password = true` → le backend refuse toute autre opération que `change-password` tant que le mot de passe n'est pas changé | Comptes créés par admin/RH avec mot de passe temporaire |
| En-têtes | Spring Security par défaut + HSTS en prod + `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` | – |
| CORS | Origines autorisées configurables (`app.cors.allowed-origins`), `allowCredentials=true` pour le cookie de refresh ; même origine en prod via Nginx | – |
| Secrets | Variables d'environnement (`DB_*`, `JWT_SECRET`, `EMS_ADMIN_*`), fichiers `.env` non versionnés, `.env.example` fourni | – |

### 5.2 Autorisation (RBAC + scoping)

Deux niveaux obligatoires, tous deux côté backend :

1. **Permission sur l'endpoint** : `@PreAuthorize("hasAuthority('leave:review:manager')")` sur le controller (ou la méthode de service).
2. **Scoping dans le service** : `authorizationService.assertCanAccessEmployee(currentUser, targetEmployeeId, Scope.TEAM)`.

```java
// Exemple illustratif (code réel écrit en Phase 4/6)
@PreAuthorize("hasAuthority('leave:review:manager')")
public LeaveRequestResponse managerDecision(Long requestId, DecisionRequest request) {
    LeaveRequest lr = leaveRequestRepository.findById(requestId)
        .orElseThrow(() -> new ResourceNotFoundException("Demande de congé introuvable"));
    Employee me = authorizationService.currentEmployee();
    if (!Objects.equals(lr.getManagerId(), me.getId())) {
        throw new AccessDeniedException("Cette demande n'appartient pas à votre équipe");
    }
    return workflow.managerDecision(lr, request, me);
}
```

**Règles de scoping :**

| Opération | Autorisé si |
|---|---|
| Lire / modifier ses propres données (`self`) | `targetEmployeeId == currentEmployeeId` |
| Accès équipe (`team`) | `target.managerId == currentEmployeeId` (subordonnés directs actifs) |
| Accès global (`all`) | permission `*:read:all` ou `*:manage` |
| Valider une demande de congé (manager) | `leave.managerId == currentEmployeeId` et statut `PENDING_MANAGER` |
| Valider une demande de congé (RH) | permission `leave:review:hr`, statut `PENDING_HR`, **et** `leave.employeeId != currentEmployeeId` |
| Télécharger un document | propriétaire (`document.employeeId == currentEmployeeId`) ou RH (`document:read:all`) |

**Champs sensibles :** le salaire (`base_salary`) n'est inclus que dans les DTO RH ; il est masqué (`"***"`) dans les valeurs `old_value`/`new_value` de `audit_logs` ; il n'apparaît ni dans les réponses manager/employé/admin, ni dans les logs applicatifs.

---

## 6. Architecture frontend

### 6.1 Arborescence frontend

```text
frontend/
├── package.json
├── vite.config.ts
├── tsconfig.json
├── eslint.config.js
├── Dockerfile
├── nginx.conf
├── index.html
└── src/
    ├── main.tsx
    ├── App.tsx
    ├── app/
    │   ├── router.tsx           # createBrowserRouter, routes publiques / protégées
    │   ├── providers.tsx        # QueryClientProvider, AuthProvider, ToastProvider
    │   └── queryClient.ts
    ├── features/
    │   ├── auth/                # api.ts, hooks.ts, pages/LoginPage.tsx, ChangePasswordPage.tsx
    │   ├── dashboard/           # DashboardPage.tsx + widgets par rôle
    │   ├── employees/           # pages, components, api.ts, hooks.ts
    │   ├── organization/        # départements, postes, jours fériés
    │   ├── leave/               # mes congés, nouvelle demande, validations manager/RH
    │   ├── attendance/          # pointage du jour, historique, équipe, absences, corrections
    │   ├── documents/           # mes demandes, traitement RH
    │   ├── notifications/       # cloche, liste, badge non lus
    │   ├── users/               # admin : comptes, rôles & permissions
    │   └── settings/            # admin : paramètres, audit
    ├── shared/
    │   ├── api/                 # axiosClient.ts, intercepteurs, apiError.ts
    │   ├── auth/                # AuthContext, useAuth, RequireAuth, RequirePermission
    │   ├── components/          # Button, Input, Select, Modal, DataTable, Badge, Pagination, EmptyState, Toast, PageHeader
    │   ├── hooks/               # useDebounce, usePagination, useConfirm
    │   ├── lib/                 # permissions.ts, formatters.ts (dates, nombres), constants.ts
    │   └── styles/              # tokens.css, global.css
    └── types/                   # types partagés (si non générés)
```

### 6.2 Choix frontend

| Sujet | Choix | Raison |
|---|---|---|
| Routes protégées | `<RequireAuth>` (session valide) + `<RequirePermission code="…">` (au moins une permission requise) | Le menu et les routes s'adaptent au rôle ; le backend reste la seule autorité |
| Session | `AuthContext` : `user`, `permissions`, `login()`, `logout()` ; access token en mémoire ; `refresh()` au démarrage | Pas de token en `localStorage` |
| Axios | `axiosClient` avec `baseURL=/api/v1`, `withCredentials=true` ; intercepteur requête (Bearer) ; intercepteur réponse : sur 401 → un seul refresh (mutex) puis rejeu de la requête ; si échec → logout | Expérience fluide, pas de boucle infinie |
| État serveur | TanStack Query : clés par domaine (`['leave','me']`, `['employees', filters]`), invalidation après mutation | Pas de Redux nécessaire ; cache et revalidation gérés |
| Formulaires | React Hook Form + Zod ; schémas dérivés des règles backend | Validation immédiate côté UI, sans dupliquer la vérité métier |
| UI | Design system léger : tokens CSS (couleurs, espacements, typographie), composants accessibles (labels, focus, ARIA) | Pédagogique, maîtrisé, sans surcharge |
| Notifications | Polling TanStack Query toutes les 30 s sur `/notifications/unread-count` et la liste | Simple, suffisant en V1 (SSE/WebSocket en évolution) |
| Gestion des erreurs | `apiError.ts` normalise les `ProblemDetail` → messages par champ + toast global | Messages clairs pour l'utilisateur |
| Build | Vite : découpage par route (`lazy`), variables d'environnement `VITE_*` | Performances de chargement |

### 6.3 Routes principales

| Route | Accès | Contenu |
|---|---|---|
| `/login` | Public | Connexion |
| `/change-password` | Authentifié avec `mustChangePassword` | Changement obligatoire |
| `/` | Authentifié | Redirection vers `/dashboard` |
| `/dashboard` | Tous | Widgets selon les permissions (`self`, `team`, `hr`, `global`) |
| `/profile` | Employé | Profil + modification des champs autorisés |
| `/employees`, `/employees/:id` | `employee:read:team/all` | Annuaire, détail, création/édition/archivage (RH) |
| `/organization` | `organization:read` (gestion : `organization:manage`) | Départements, postes, jours fériés |
| `/leave` | `leave:read:self` | Solde, historique, nouvelle demande, annulation |
| `/leave/approvals` | `leave:review:manager` ou `leave:review:hr` | Boîte de validation (onglets manager / RH) |
| `/attendance` | `attendance:read:self` | Pointage du jour, historique |
| `/attendance/team` | `attendance:read:team/all` | Suivi équipe / global, absences, corrections RH |
| `/documents` | `document:read:self` | Mes demandes, téléchargements |
| `/documents/requests` | `document:read:all` | Traitement RH |
| `/notifications` | Tous | Centre de notifications |
| `/admin/users`, `/admin/roles` | `user:read` / `role:read` | Comptes, rôles et permissions |
| `/admin/settings`, `/admin/audit` | `setting:manage` / `audit:read` | Paramètres, journal d'audit |

---

## 7. Contrat d'API REST

**Conventions :** base `/api/v1`, ressources au pluriel, JSON, pagination `page/size/sort`, filtres en query params, dates ISO-8601 (`2026-12-22`, `2026-12-22T08:31:00Z`), erreurs `ProblemDetail`, codes HTTP standards (`200`, `201`, `204`, `400`, `401`, `403`, `404`, `409`, `422`).

| Module | Méthode & chemin | Permission |
|---|---|---|
| Auth | `POST /auth/login` | public |
| | `POST /auth/refresh` | cookie refresh |
| | `POST /auth/logout` | authentifié |
| | `GET /auth/me` | authentifié |
| | `POST /auth/change-password` | authentifié |
| Utilisateurs | `GET /users`, `POST /users`, `GET /users/{id}`, `PATCH /users/{id}` | `user:read` / `user:manage` |
| | `PATCH /users/{id}/status`, `POST /users/{id}/reset-password` | `user:manage` |
| Rôles | `GET /roles`, `GET /permissions`, `PUT /roles/{id}/permissions` | `role:read` / `role:manage` |
| Organisation | `GET/POST /departments`, `GET/PATCH /departments/{id}` | `organization:read` / `organization:manage` |
| | `GET/POST /positions`, `GET/PATCH /positions/{id}` | `organization:read` / `organization:manage` |
| | `GET/POST/PATCH/DELETE /public-holidays` | `organization:read` / `holiday:manage` |
| | `GET /settings` (sous-ensemble public), `PUT /settings` | authentifié / `setting:manage` |
| Employés | `GET /employees` (filtres, pagination) | `employee:read:all` |
| | `POST /employees`, `PUT /employees/{id}` | `employee:manage` |
| | `PATCH /employees/{id}/archive`, `PATCH /employees/{id}/reactivate` | `employee:manage` |
| | `GET /employees/me`, `PATCH /employees/me` | `employee:read:self` / `employee:update:self` |
| | `GET /employees/team` | `employee:read:team` |
| | `GET /employees/{id}` | scoping self / team / all |
| Congés | `GET /leave-types` ; `POST/PATCH /leave-types` | authentifié ; `leave:manage` |
| | `GET /leave-balances/me` ; `GET /leave-balances/team` ; `GET /leave-balances` | self ; team ; `leave:read:all` |
| | `PUT /leave-balances/{id}` (ajustement justifié) | `leave:manage` |
| | `POST /leave-requests` | `leave:submit` |
| | `GET /leave-requests/me`, `GET /leave-requests/team`, `GET /leave-requests` | self / team / `leave:read:all` |
| | `GET /leave-requests/{id}`, `GET /leave-requests/{id}/history` | scoping |
| | `POST /leave-requests/{id}/manager-decision` | `leave:review:manager` + équipe |
| | `POST /leave-requests/{id}/hr-decision` | `leave:review:hr` + non-soi |
| | `POST /leave-requests/{id}/cancel` | `leave:cancel:self` (propriétaire) |
| Pointage | `POST /attendance/check-in`, `POST /attendance/check-out` | `attendance:check` |
| | `GET /attendance/me`, `GET /attendance/team`, `GET /attendance` | self / team / `attendance:read:all` |
| | `POST /attendance/{id}/corrections`, `GET /attendance/{id}/corrections` | `attendance:correct` |
| Absences | `GET /absences/me`, `GET /absences/team`, `GET /absences` | self / team / `attendance:read:all` |
| | `POST /absences`, `PATCH /absences/{id}` | `absence:manage` |
| Documents | `GET /document-types` | authentifié |
| | `POST /document-requests`, `GET /document-requests/me`, `POST /document-requests/{id}/cancel` | `document:request` / `document:read:self` |
| | `GET /document-requests`, `GET /document-requests/{id}` | `document:read:all` / scoping |
| | `POST /document-requests/{id}/approve`, `POST /document-requests/{id}/reject` | `document:process` |
| | `GET /documents/{id}/download` | propriétaire ou `document:read:all` |
| Notifications | `GET /notifications`, `GET /notifications/unread-count`, `PATCH /notifications/{id}/read`, `POST /notifications/read-all` | authentifié (ses notifications) |
| Dashboards | `GET /dashboard/me`, `/team`, `/hr`, `/global` | `dashboard:self` / `:team` / `:hr` / `:global` |
| Audit | `GET /audit-logs` | `audit:read` |

Le contrat détaillé (schémas de requêtes/réponses) sera produit avec Swagger UI et la collection Postman au fil des phases.

---

## 8. Persistance et base de données

- **Flyway** : `src/main/resources/db/migration/V1__init_schema.sql`, `V2__seed_reference_data.sql`, etc. Une migration par évolution, jamais modifiée après application. Hibernate en `ddl-auto=validate` : il ne modifie jamais le schéma.
- **Nommage** : tables et colonnes en `snake_case`, tables au pluriel, contraintes nommées (`pk_`, `fk_`, `uq_`, `ck_`, `idx_`).
- **Clés primaires** : `BIGINT GENERATED BY DEFAULT AS IDENTITY` (simple, lisible, performant). Alternative UUID possible (Q13).
- **Clés étrangères** : `ON DELETE RESTRICT` par défaut ; `CASCADE` uniquement pour les tables filles techniques (`role_permissions`, `refresh_tokens`, `leave_request_history`, `attendance_corrections`, `notifications`). Aucune suppression physique d'un employé ou d'un dossier : archivage uniquement.
- **Statuts** : `VARCHAR` + contrainte `CHECK` (et enum Java `@Enumerated(EnumType.STRING)`), plutôt que le type `ENUM` PostgreSQL (plus simple à faire évoluer avec Flyway).
- **Données d'audit** : colonnes `created_at`, `updated_at` (`TIMESTAMPTZ`, remplies par JPA Auditing) ; `version` (`@Version`) sur les entités concurrentes.
- **Tests de repositories** : `@DataJpaTest` + Testcontainers PostgreSQL (pas de H2, pour tester les vraies contraintes et fonctions PostgreSQL).
- **Jeu de données** : seed des référentiels (rôles, permissions, types de congés, types de documents, paramètres) dans une migration Flyway ; compte admin initial créé au démarrage à partir de variables d'environnement ; données de démonstration uniquement en profil `dev`.

---

## 9. Stockage des fichiers et génération PDF

- **Abstraction** : interface `FileStorageService` (`store`, `load`, `delete`) avec implémentation `LocalFileStorageService` (chemin configurable `app.storage.path`, volume Docker `/app/storage`). Passage ultérieur à S3/MinIO sans toucher au métier.
- **Base de données** : `administrative_documents` stocke les métadonnées (référence, nom, clé de stockage, taille, hash SHA-256, auteur, date). Le binaire n'est pas en base.
- **Génération** : `PdfGenerator` (OpenPDF) avec un modèle par type de document ; en-tête entreprise issu de `app_settings` (nom, adresse, logo optionnel) ; données lues au moment de la génération ; référence `DOC-{TYPE}-{ANNÉE}-{SÉQUENCE}`.
- **Sécurité du téléchargement** : endpoint contrôlé, `Content-Disposition: attachment`, `Content-Type: application/pdf`, pas de chemin exposé dans l'API ; vérification propriétaire/RH avant lecture du fichier.
- **Concurrence** : la génération et le passage à `APPROVED` se font dans la même transaction ; en cas d'échec de stockage, rollback complet.

---

## 10. Stratégie de tests

```text
          /\
         /E2E\        (optionnel, Playwright — parcours critiques)
        /------\
       / Intégration \  @SpringBootTest + MockMvc + Testcontainers
      /----------------\
     /   Unitaires      \ JUnit 5 + Mockito (services, workflows, calculs)
    /--------------------\
```

| Niveau | Outils | Cibles | Exemples |
|---|---|---|---|
| Unitaire | JUnit 5, Mockito, AssertJ | Services, règles de calcul, machines à états | Calcul des jours ouvrés, solde, retard, transitions de congés, permissions |
| Repository | `@DataJpaTest`, Testcontainers PostgreSQL | Requêtes, contraintes, index | `UNIQUE (employee_id, work_date)`, contrainte anti-chevauchement, requêtes d'agrégation |
| Intégration | `@SpringBootTest`, MockMvc, Testcontainers | Controllers, sécurité, transactions | `401` sans token, `403` mauvais rôle / hors équipe, `409` double check-in, workflow complet congé |
| Architecture (optionnel) | ArchUnit | Règles de dépendances | Un controller n'accède pas aux repositories ; les entités ne sortent pas des services |
| Frontend | Vitest + React Testing Library | Hooks et composants critiques | `RequirePermission`, formulaire de congé, `axiosClient` (refresh sur 401) |
| E2E (optionnel) | Playwright | Parcours métier | Connexion → demande de congé → validation manager → validation RH |

**Definition of Done d'une phase :** code compilé, tests verts, cas d'erreur couverts, scoping testé, documentation/README mis à jour, collection Postman ou Swagger à jour.

---

## 11. Environnements, Docker et CI

### 11.1 Docker Compose

| Fichier | Services | Usage |
|---|---|---|
| `docker-compose.yml` (dev) | `db` (PostgreSQL 18 + volume + healthcheck) ; profil `tools` : `pgadmin` optionnel | Développement local : backend et frontend lancés sur l'hôte |
| `docker-compose.prod.yml` | `db`, `backend` (multi-stage Maven → JRE 25), `frontend` (multi-stage Node → Nginx), volumes, réseaux, healthchecks | Stack complète en une commande |
| `docker-compose.test.yml` (optionnel) | `db-test` | Base dédiée aux tests locaux si besoin |

### 11.2 Profils Spring

| Profil | Base | Usage |
|---|---|---|
| `dev` | PostgreSQL Docker local | Développement, logs SQL, données de démo |
| `test` | Testcontainers (ou `db-test`) | Tests automatisés |
| `prod` | PostgreSQL du compose prod | Production, logs JSON, pas de données de démo |

### 11.3 Variables d'environnement principales

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_ACCESS_TTL` (15m), `JWT_REFRESH_TTL` (7d), `APP_STORAGE_PATH`, `APP_CORS_ALLOWED_ORIGINS`, `EMS_ADMIN_EMAIL`, `EMS_ADMIN_PASSWORD`.

### 11.4 CI GitHub Actions (Phase 10, mise en place dès la Phase 2)

```text
push / pull_request
 ├── backend : JDK 25 → ./mvnw verify (unitaires + intégration Testcontainers)
 └── frontend : Node 26 → npm ci → npm run lint → npm run test → npm run build
```

---

## 12. Arborescence du monorepo

```text
employee-management-system/
├── README.md
├── .gitignore
├── .editorconfig
├── .env.example
├── docker-compose.yml
├── docker-compose.prod.yml
├── docs/
│   ├── phase-1/
│   │   ├── 01-analyse-fonctionnelle.md
│   │   ├── 02-architecture-technique.md
│   │   ├── 03-modele-de-donnees.md
│   │   └── 04-questions-ouvertes.md
│   └── adr/                      # décisions d'architecture détaillées (à partir de la Phase 2)
├── backend/
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd
│   ├── Dockerfile
│   └── src/main/java/com/ems/... + src/main/resources/db/migration/ + src/test/java/...
├── frontend/
│   ├── package.json
│   ├── vite.config.ts
│   ├── Dockerfile
│   ├── nginx.conf
│   └── src/...
├── postman/
│   └── EMS.postman_collection.json
└── .github/
    └── workflows/ci.yml
```

**Git :** dépôt unique (monorepo), branches `main` (stable) et `develop`, branches `feature/<module>-<sujet>`, Conventional Commits (`feat(leave): …`, `fix(auth): …`, `test(attendance): …`), Pull Requests avec description et checklist de tests.

---

## 13. Décisions d'architecture (ADR)

| # | Décision | Alternatives écartées | Raison |
|---|---|---|---|
| ADR-01 | Monolithe modulaire (un backend) | Microservices | Taille de l'équipe, cohérence transactionnelle (congés/soldes/pointage), simplicité de déploiement |
| ADR-02 | SPA React séparée + API REST | Thymeleaf / rendu serveur | Exigence du cahier des charges, séparation frontend/backend, réutilisabilité de l'API |
| ADR-03 | Package-by-feature | Package-by-layer global | Modules lisibles, couplage maîtrisé, tests localisés |
| ADR-04 | JWT 15 min en mémoire + refresh token opaque en cookie `HttpOnly` | Session serveur ; JWT en `localStorage` | Stateless + protection contre XSS, révocation possible |
| ADR-05 | Un rôle par utilisateur + permissions granulaires en base, héritage EMPLOYEE pour MANAGER et HR_MANAGER | Multi-rôles par utilisateur | Correspond au cahier des charges (« un rôle défini »), évite les ambiguïtés ; évolution possible vers `user_roles` |
| ADR-06 | Statuts en `VARCHAR` + `CHECK` | Type `ENUM` PostgreSQL | Migrations plus simples, mapping JPA direct |
| ADR-07 | Un enregistrement de pointage par jour + table de corrections | Journal d'événements de pointage | Règle « un check-in / un check-out par jour », requêtes simples, historique conservé par `attendance_corrections` |
| ADR-08 | Archivage (soft delete) des employés | Suppression physique | Conservation de l'historique, conformité, traçabilité |
| ADR-09 | Flyway + `ddl-auto=validate` | `ddl-auto=update` | Schéma maîtrisé, reproductible, revu en Pull Request |
| ADR-10 | PDF sur filesystem derrière `FileStorageService` | BLOB en base ; S3 dès la V1 | Simplicité, performance, migration cloud facilitée |
| ADR-11 | Testcontainers PostgreSQL | H2 en mémoire | Fidélité au SGBD réel (contraintes, types, requêtes) |
| ADR-12 | Clés `BIGINT` identity | UUID | Lisibilité, performance, simplicité des URL ; l'énumération est freinée par le contrôle d'accès |
| ADR-13 | Décisions d'annulation de congé et d'absence automatique décrites dans les workflows | – | Règles non explicites dans le cahier des charges, à valider (Q05, Q07) |
| ADR-14 | Pas d'e-mail en V1, notifications in-app par polling | SMTP dès la V1 | Pas d'infrastructure mail dans le cahier des charges ; polling simple et suffisant |

---

## 14. Plan de développement (Phases 2 à 10)

| Phase | Objectif | Contenu | Critère de vérification |
|---|---|---|---|
| **2** | Socle technique | Installation des outils, init Git, monorepo, `docker-compose.yml` PostgreSQL, squelette Spring Boot (health, Flyway, profils), squelette React/Vite/TS (layout, Axios, router), CI de base, README | `docker compose up -d db` sain ; `GET /actuator/health` → `200` ; `./mvnw test` vert ; `npm run build` vert |
| **3** | Base de données | Migrations Flyway V1 (schéma complet) + V2 (seed rôles, permissions, types, paramètres), entités JPA, repositories, tests Testcontainers | Migrations appliquées sur base vierge ; tests de contraintes verts (unique, check, exclusion) |
| **4** | Auth & sécurité | Login, refresh, logout, changement de mot de passe, JWT, RBAC, gestion des comptes / rôles / permissions, audit, frontend login + guards + layout | Tests 401/403/refresh/verrouillage verts ; parcours login → dashboard fonctionnel |
| **5** | Organisation & employés | Départements, postes, jours fériés, employés (création compte + profil + soldes), équipe manager, archivage, recherche/pagination, frontend | Tests CRUD + scoping manager/employé + archivage verts ; écrans opérationnels |
| **6** | Congés | Types, soldes, soumission, workflow manager → RH, annulation, historique, notifications de congé, frontend | Tests de toutes les transitions et cas limites verts ; parcours complet employé → manager → RH |
| **7** | Pointage, absences, paramètres | Check-in/out, calculs retard/départ anticipé, clôture de journée, job absences, corrections RH, jours fériés, paramètres, frontend | Tests double check-in (409), check-out manquant, retard, correction, job absences verts |
| **8** | Documents administratifs | Demandes, validation/refus, génération PDF (4 types), stockage, téléchargement sécurisé, frontend | Tests PDF + contrôle d'accès téléchargement verts |
| **9** | Notifications & dashboards | Notifications in-app (liste, badge, lecture), dashboards self/team/hr/global, statistiques, frontend | Tests d'agrégats verts ; dashboards conformes aux rôles |
| **10** | Finition & livraison | Audit, revue de sécurité, tests E2E, images Docker de production, documentation technique et guide utilisateur, rapport de tests | `docker compose -f docker-compose.prod.yml up` fonctionnel ; tous les tests verts ; documentation complète |

Chaque phase suit le même rituel : **objectif → fichiers créés → code → décisions techniques → commandes de lancement et de test → vérification → validation avant la phase suivante.**
