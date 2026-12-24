# Phase 1 — Analyse fonctionnelle

> **Source :** `Cahier_des_charges_EMS_version_globale.docx` (13 sections) + spécifications de la demande initiale.
> **Objet :** transformer le cahier des charges en un périmètre fonctionnel clair, avec les acteurs, les permissions, les workflows et les limites de la V1.

---

## 1. Synthèse du cahier des charges

| Module | Fonctionnalités attendues | Acteurs principalement concernés |
|---|---|---|
| 1. Authentification et accès | Connexion / déconnexion, changement de mot de passe, rôles et permissions, protection des API et des interfaces | Tous |
| 2. Utilisateurs et rôles | Créer, modifier, activer / désactiver un compte, attribuer un rôle, gérer les permissions | Admin |
| 3. Employés | Ajouter, modifier, consulter, archiver un dossier ; affecter département + poste ; rechercher / filtrer | RH (gestion), Manager (équipe), Employé (soi), Admin (consultation) |
| 4. Départements et postes | Créer, modifier, consulter ; affecter les employés ; associer les managers aux équipes | Admin, RH |
| 5. Congés | Demander un congé, consulter solde et historique, avis manager puis validation finale RH, notifications | Employé, Manager, RH |
| 6. Pointage et présences | Check-in / check-out, historique, détection des retards, pointages manquants, corrections RH justifiées, rapports | Employé, Manager (équipe), RH |
| 7. Absences et retards | Suivi des absences, régularisation, statistiques de retard | RH, Manager (équipe) |
| 8. Documents administratifs | Demande (attestation de travail, de salaire, de présence, certificat de travail), traitement RH, génération PDF, téléchargement | Employé, RH |
| 9. Notifications | Notifier les demandes, décisions, anomalies de pointage, informations administratives | Tous |
| 10. Tableaux de bord | Effectifs, répartition par département, congés en attente / acceptés / refusés, statistiques de présence, d'absence et de retard, demandes de documents | Tous selon le périmètre |

**Exigences non fonctionnelles du cahier des charges :** sécurité, confidentialité, performance, ergonomie, fiabilité, maintenabilité, compatibilité navigateurs modernes, traçabilité.

---

## 2. Acteurs et périmètre d'accès

Le système repose sur **deux dimensions** complémentaires :

1. **Le rôle** (ce que l'utilisateur a le droit de faire) : `ADMIN`, `HR_MANAGER`, `MANAGER`, `EMPLOYEE`.
2. **Le périmètre des données** (sur quels employés il peut le faire) : `self` (lui-même), `team` (ses subordonnés directs), `all` (toute l'entreprise).

| Acteur | Rôle technique | Mission | Périmètre de données |
|---|---|---|---|
| Administrateur | `ADMIN` | Gérer les comptes, rôles et permissions, les paramètres, superviser le système | Global (utilisateurs, référentiels, statistiques agrégées, journal d'audit) |
| Responsable RH | `HR_MANAGER` | Gérer les dossiers employés, les congés (validation finale), le pointage, les absences, les documents, les statistiques RH | Toute l'entreprise (`all`) |
| Manager | `MANAGER` | Encadrer une équipe, donner le premier avis sur les congés, suivre présences et absences de l'équipe | Son équipe (`team`) + ses propres données (`self`) |
| Employé | `EMPLOYEE` | Pointage, demandes de congés, demandes de documents, consultation de ses données | Lui-même (`self`) |

**Règles structurantes retenues :**

- Un **employé possède toujours un compte utilisateur** (`employees.user_id` obligatoire et unique). Un compte `ADMIN` peut exister sans profil employé.
- Les **managers et les RH sont aussi des employés** : ils possèdent un profil `employees` et bénéficient, en plus de leurs permissions spécifiques, des permissions `EMPLOYEE` (pointer, demander un congé, demander un document). C'est pourquoi le rôle `MANAGER` et le rôle `HR_MANAGER` **héritent** des permissions `EMPLOYEE` dans le seed des rôles.
- **Équipe** = ensemble des employés dont `employees.manager_id` pointe vers l'employé manager (subordonnés directs, employés actifs).
- **Principe du moindre privilège** : l'`ADMIN` gère le système ; il ne traite pas les congés, ne corrige pas les pointages et n'accède pas aux documents individuels des employés. Il voit les statistiques globales agrégées, l'annuaire (sans les champs sensibles) et le journal d'audit.
- **Séparation des tâches** : un utilisateur ne peut jamais valider sa propre demande (congé, document, correction de son propre pointage).
- **Le salaire est une donnée sensible** : visible uniquement par les RH (et masqué dans les logs d'audit, les exports et les DTO destinés aux managers, employés et admins).

---

## 3. Modèle d'autorisation (RBAC + scoping)

### 3.1 Catalogue des permissions

Convention de nommage : `ressource:action[:périmètre]`.

| Domaine | Permissions |
|---|---|
| Comptes & rôles | `user:read`, `user:manage`, `role:read`, `role:manage` |
| Système | `setting:manage`, `audit:read` |
| Organisation | `organization:read`, `organization:manage`, `holiday:manage` |
| Employés | `employee:read:self`, `employee:update:self`, `employee:read:team`, `employee:read:all`, `employee:manage` |
| Congés | `leave:submit`, `leave:read:self`, `leave:cancel:self`, `leave:read:team`, `leave:review:manager`, `leave:read:all`, `leave:review:hr`, `leave:manage` |
| Pointage & absences | `attendance:check`, `attendance:read:self`, `attendance:read:team`, `attendance:read:all`, `attendance:correct`, `absence:manage` |
| Documents | `document:request`, `document:read:self`, `document:download:self`, `document:read:all`, `document:process` |
| Tableaux de bord | `dashboard:self`, `dashboard:team`, `dashboard:hr`, `dashboard:global` |

Total : **37 permissions**, stockées en base (`permissions`) et attribuées aux rôles via `role_permissions`. L'`ADMIN` peut modifier les attributions ; le code vérifie les permissions (et non les noms de rôles), ce qui rend le système flexible.

### 3.2 Matrice rôle × permission (seed initial)

| Permissions | EMPLOYEE | MANAGER | HR_MANAGER | ADMIN |
|---|:---:|:---:|:---:|:---:|
| `organization:read` | ✔ | ✔ | ✔ | ✔ |
| `organization:manage`, `holiday:manage` | – | – | ✔ | ✔ |
| `user:read`, `user:manage`, `role:read`, `role:manage` | – | – | – | ✔ |
| `setting:manage`, `audit:read` | – | – | – | ✔ |
| `employee:read:self`, `employee:update:self` | ✔ | ✔ | ✔ | – |
| `employee:read:team` | – | ✔ | – | – |
| `employee:read:all` | – | – | ✔ | ✔ (champs non sensibles) |
| `employee:manage` | – | – | ✔ | – |
| `leave:submit`, `leave:read:self`, `leave:cancel:self` | ✔ | ✔ | ✔ | – |
| `leave:read:team`, `leave:review:manager` | – | ✔ | – | – |
| `leave:read:all`, `leave:review:hr`, `leave:manage` | – | – | ✔ | – * |
| `attendance:check`, `attendance:read:self` | ✔ | ✔ | ✔ | – |
| `attendance:read:team` | – | ✔ | – | – |
| `attendance:read:all`, `attendance:correct`, `absence:manage` | – | – | ✔ | – |
| `document:request`, `document:read:self`, `document:download:self` | ✔ | ✔ | ✔ | – |
| `document:read:all`, `document:process` | – | – | ✔ | – |
| `dashboard:self` | ✔ | ✔ | ✔ | – |
| `dashboard:team` | – | ✔ | – | – |
| `dashboard:hr` | – | – | ✔ | – |
| `dashboard:global` | – | – | – | ✔ |

\* **Exception de secours (Q02)** : pour éviter qu'une demande de congé du/de la RH reste bloquée, l'`ADMIN` reçoit la permission `leave:review:hr` **utilisée uniquement lorsque le demandeur est lui-même RH**. À valider.

**Héritage :** `MANAGER` ⊇ `EMPLOYEE` ; `HR_MANAGER` ⊇ `EMPLOYEE`. L'`ADMIN` est un rôle système à part (pas de profil employé par défaut).

### 3.3 Le scoping ne se délègue pas au frontend

Les permissions répondent à « **quoi** », pas à « **sur qui** ». Exemple : un manager possède `leave:review:manager`, mais le service vérifie en plus que `leaveRequest.managerId == employé du manager connecté`. Toute tentative hors périmètre renvoie `403 Forbidden` (et non `404`, pour ne pas révéler l'existence de la ressource). Cette vérification est centralisée dans un service dédié (`TeamAccessService` / `AuthorizationService`) et testée par des tests d'intégration (voir doc 02).

---

## 4. Workflows métier

### 4.1 Workflow des congés

```mermaid
stateDiagram-v2
    [*] --> PENDING_MANAGER: Employé soumet (solde vérifié)
    [*] --> PENDING_HR: Pas de manager (manager_id NULL)
    PENDING_MANAGER --> REJECTED_BY_MANAGER: Manager refuse (commentaire obligatoire)
    PENDING_MANAGER --> PENDING_HR: Manager approuve
    PENDING_MANAGER --> CANCELLED: Employé annule
    PENDING_HR --> REJECTED_BY_HR: RH refuse (commentaire obligatoire)
    PENDING_HR --> APPROVED: RH approuve (solde débité)
    PENDING_HR --> CANCELLED: Employé annule
    APPROVED --> CANCELLED: Annulation avant début (solde recrédité)
    REJECTED_BY_MANAGER --> [*]
    REJECTED_BY_HR --> [*]
    CANCELLED --> [*]
    APPROVED --> [*]
```

| Étape | Acteur | Conditions / contrôles | Effets |
|---|---|---|---|
| Soumission | Employé (ou manager/RH pour lui-même) | Type actif, dates valides et futures, jours ouvrés > 0, pas de chevauchement, solde suffisant si le type déduit un solde, justification si exigée | Statut `PENDING_MANAGER` (ou `PENDING_HR` si pas de manager), ligne d'historique, notification au manager (ou au RH) |
| Avis manager | Manager du demandeur | Statut `PENDING_MANAGER`, demande dans son équipe, commentaire obligatoire en cas de refus | `REJECTED_BY_MANAGER` (fin) ou `PENDING_HR`, ligne d'historique, notification à l'employé (et au RH si approuvé) |
| Décision RH | RH (jamais le demandeur) | Statut `PENDING_HR`, re-contrôle du solde, commentaire obligatoire en cas de refus | `APPROVED` (solde débité) ou `REJECTED_BY_HR`, ligne d'historique, notification à l'employé |
| Annulation | Employé propriétaire | `PENDING_MANAGER` ou `PENDING_HR` ; ou `APPROVED` avant la date de début | Statut `CANCELLED`, remboursement du solde si `APPROVED`, ligne d'historique, notification au RH |

**Règles de calcul :**

- `working_days` = nombre de jours entre `start_date` et `end_date` (inclus) qui sont des jours travaillés (`work.working_days`) et ne sont pas des jours fériés (`public_holidays`).
- `solde restant = entitled_days + carried_over_days - used_days`.
- Le solde est **débité uniquement à l'approbation RH finale** (pas de réservation en base) ; il est vérifié à la soumission **et** re-vérifié à la validation RH (protection contre deux demandes simultanées).
- Un congé `APPROVED` couvrant une date bloque le pointage ce jour-là et supprime les absences `AUTO` correspondantes.

### 4.2 Workflow de pointage

```mermaid
flowchart TD
    A["Employé connecté"] --> B{"Jour ouvré, hors férié,<br/>hors congé approuvé ?"}
    B -- Non --> X["Pointage refusé (409 / 422)"]
    B -- Oui --> C{"Pointage du jour existant ?"}
    C -- Non --> D["CHECK-IN<br/>création attendance_record<br/>status = OPEN<br/>late_minutes calculé"]
    C -- "Oui, OPEN" --> E["CHECK-OUT<br/>status = PRESENT<br/>worked_minutes, early_leave_minutes"]
    C -- "Oui, PRESENT ou INCOMPLETE" --> X2["Pointage refusé (409)"]
    D --> F["Fin de journée (job)"]
    E --> F
    F --> G{"CHECK-OUT manquant ?"}
    G -- Oui --> H["status = INCOMPLETE<br/>notification employé + RH"]
    G -- Non --> I["Historique conservé"]
    H --> J["Correction RH justifiée<br/>→ attendance_corrections<br/>→ recalcul des métriques"]
    J --> I
```

| Élément | Règle |
|---|---|
| Sessions | **Une session par jour** : un check-in puis un check-out maximum. Contrainte `UNIQUE (employee_id, work_date)`. |
| Statuts du pointage | `OPEN` (check-in effectué, check-out attendu), `PRESENT` (journée complète), `INCOMPLETE` (check-out manquant à la clôture) |
| Retard | `late_minutes = max(0, heure d'arrivée − (heure de début + tolérance))`, calculé dans le fuseau de l'entreprise |
| Départ anticipé | `early_leave_minutes = max(0, heure de fin − heure de départ)` |
| Temps travaillé | `worked_minutes = check_out − check_in` |
| Anomalies | Retard, départ anticipé, pointage incomplet, absence constatée (pas de pointage et pas de congé) |
| Correction | Réservée au RH, **motif obligatoire**, conserve les anciennes et nouvelles valeurs (`attendance_corrections`), recalcule les métriques, notifie l'employé, trace dans `audit_logs` |
| Historique | Les pointages ne sont jamais supprimés ; une correction crée une ligne d'historique et met à jour l'enregistrement du jour |

### 4.3 Absences

| Mode | Description |
|---|---|
| Automatique (`AUTO`) | Un job quotidien, après la fin de journée, parcourt les employés actifs : pour chaque jour ouvré sans pointage, sans congé `APPROVED` et sans absence existante, il crée une absence `UNJUSTIFIED` (`source = AUTO`) et notifie l'employé et le RH. |
| Manuel (`MANUAL`) | Le RH enregistre une absence (plage de dates, type `JUSTIFIED` / `UNJUSTIFIED`, motif). |
| Régularisation | Le RH requalifie une absence `AUTO` en `JUSTIFIED` avec motif. |
| Nettoyage automatique | Si un congé est approuvé ou si un pointage est corrigé/créé sur une date couverte par une absence `AUTO` `UNJUSTIFIED`, cette absence est supprimée (elle n'a plus de raison d'être). Les absences `MANUAL` ne sont jamais supprimées automatiquement. |

### 4.4 Documents administratifs

```mermaid
stateDiagram-v2
    [*] --> PENDING: Employé soumet la demande
    PENDING --> CANCELLED: Employé annule
    PENDING --> REJECTED: RH refuse (commentaire)
    PENDING --> APPROVED: RH approuve → génération PDF + référence
    APPROVED --> [*]: Téléchargement par l'employé ou le RH
    REJECTED --> [*]
    CANCELLED --> [*]
```

| Type de document | Code | Condition particulière |
|---|---|---|
| Attestation de travail | `WORK_CERTIFICATE` | Employé actif |
| Attestation de salaire | `SALARY_CERTIFICATE` | Utilise `employees.base_salary` (champ sensible, visible RH uniquement) |
| Attestation de présence | `ATTENDANCE_CERTIFICATE` | Période précisée dans la demande, calculée à partir des pointages / congés / absences |
| Certificat de travail | `EMPLOYMENT_CERTIFICATE` | **Uniquement pour un employé archivé** (fin de contrat renseignée) — `requires_archived_employee = true` |

- Génération PDF côté backend (OpenPDF), stockage sur filesystem (volume Docker) derrière une abstraction `FileStorageService`.
- Nom de fichier et référence uniques : `DOC-{TYPE}-{ANNÉE}-{SÉQUENCE}` (ex. `DOC-WORK-2026-000042`).
- Téléchargement **uniquement** par l'employé propriétaire et le RH (contrôle d'accès dans le service, pas d'URL publique).
- Chaque décision notifie l'employé et est tracée dans l'historique et l'audit.

---

## 5. Exigences non fonctionnelles → traduction concrète

| Exigence | Réponse d'architecture |
|---|---|
| Sécurité | Spring Security 7, JWT courte durée + refresh token en cookie `HttpOnly`, BCrypt, validation Bean Validation, protection contre le brute force, en-têtes de sécurité, HTTPS en production |
| Confidentialité | RBAC + scoping `self/team/all` au niveau des services, DTO par rôle (le salaire n'est jamais sérialisé pour les non-RH), téléchargement de documents contrôlé |
| Performance | Pagination systématique des listes, index sur clés étrangères et colonnes de filtre, `@Transactional(readOnly = true)` pour les lectures, requêtes d'agrégation pour les dashboards, pas de chargement *lazy* exposé dans les DTO |
| Ergonomie | SPA React avec routes protégées, navigation adaptée au rôle, messages d'erreur clairs, états de chargement / vide / erreur |
| Fiabilité | Contraintes SQL (`UNIQUE`, `CHECK`, `FOREIGN KEY`), transactions, verrouillage optimiste (`@Version`) sur les entités à fort enjeu, migrations Flyway versionnées |
| Maintenabilité | Monolithe modulaire *package-by-feature*, DTO records, MapStruct, exceptions centralisées, tests automatisés, documentation à jour |
| Compatibilité | Dernières versions stables de Chrome, Edge, Firefox, Safari ; build Vite standard |
| Traçabilité | `audit_logs` (acteur, action, entité, ancienne/nouvelle valeur, IP) + historiques métier dédiés (congés, corrections de pointage) |

---

## 6. Périmètre V1 et hors périmètre

**Dans la V1 :** les 10 modules du cahier des charges, en français, pour une seule entreprise, avec un seul fuseau horaire et une seule devise.

**Hors périmètre V1 (évolutions possibles) :**

- Paie, calcul des salaires, bulletins de paie, primes et retenues.
- Application mobile, pointage par QR code / NFC, géolocalisation.
- Envoi d'e-mails (notifications in-app uniquement), SMS, intégrations externes.
- Multi-entreprise / multi-tenant, multi-devises, multi-sites.
- Demi-journées de congé, congés récurrents, workflows à plus de deux niveaux.
- Upload de pièces jointes (justificatifs médicaux, etc.) — justification textuelle uniquement.
- Recrutement, formation, évaluation de performance, gestion des contrats.
- Signature électronique des documents, export Excel/CSV avancé, analyse prédictive.

---

## 7. Traçabilité cahier des charges → modules

| Cahier des charges | Module(s) EMS | Phase de réalisation |
|---|---|---|
| §5.1 Authentification et gestion des accès | Auth, users, roles, permissions | 4 |
| §5.2 Gestion des employés | employees, departments, positions | 5 |
| §5.3 Départements et postes | organization | 5 |
| §5.4 Gestion des congés | leave (types, balances, requests, workflow) | 6 |
| §5.5 Pointage et présences | attendance, corrections, absences, settings, holidays | 7 |
| §5.6 Documents administratifs | document (requests, PDF, stockage) | 8 |
| §5.7 Notifications | notification | 9 |
| §5.8 Tableaux de bord et statistiques | dashboard | 9 |
| §6 Règles de gestion | Toutes couches (contraintes, services, audit) | 3 à 10 |

---

## 8. Points à valider

Toutes les hypothèses prises dans ce document (rôle unique, absence de manager, annulation, calcul des jours, salaire, archivage, etc.) sont listées avec leur proposition par défaut dans [04-questions-ouvertes.md](04-questions-ouvertes.md).
