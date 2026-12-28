# Phase 1 — Questions ouvertes et hypothèses par défaut

> **Objet :** le cahier des charges laisse certaines règles implicites. Ce document liste les ambiguïtés, propose une **réponse par défaut** pour chacune, et précise ce qui est bloquant pour la suite.
>
> **Comment répondre :** répondez « OK pour les propositions par défaut » si tout vous convient, ou indiquez uniquement les numéros à modifier (ex. « Q04 : prorata à l'embauche ; Q14 : Tunisie »). Chaque réponse sera reportée dans la colonne *Décision* et dans les documents concernés.

---

## A. Modèle de données et règles métier

| ID | Sujet | Question | Proposition par défaut | Bloquant pour | Décision |
|---|---|---|---|---|---|
| **Q01** | Rôle par utilisateur | Un utilisateur peut-il avoir plusieurs rôles (ex. MANAGER + EMPLOYEE) ? | **Un seul rôle par compte.** `MANAGER` et `HR_MANAGER` héritent des permissions `EMPLOYEE` (pointer, demander un congé, demander un document). `ADMIN` n'a pas de profil employé. | Phase 3 (schéma) | ☐ |
| **Q02** | Demandes sans manager / demandes du RH | Qui valide une demande de congé lorsqu'il n'y a pas de manager (employé sans manager, manager lui-même sans N+1, RH) ? | Si `manager_id` est `NULL` → la demande passe **directement en `PENDING_HR`**. Personne ne valide sa propre demande. Les demandes d'un RH sont routées **directement à l'ADMIN** (`PENDING_HR`, sans avis manager) : l'ADMIN est le seul validateur des demandes des responsables RH (permission `leave:review:hr`) et ne voit/valide que celles-ci. | Phase 3 / Phase 6 | ✅ Implémenté (migration V5 pour les demandes RH déjà en attente) |
| **Q03** | Décompte des congés | Compte-t-on les jours calendaires ou ouvrés ? Les demi-journées sont-elles autorisées ? | **Jours ouvrés uniquement** (lundi–vendredi, hors jours fériés), dates de début et de fin incluses. **Pas de demi-journées en V1.** | Phase 3 / Phase 6 | ☐ |
| **Q04** | Solde de congé | Quand le solde est-il vérifié, réservé, débité ? Comment sont initialisés les droits annuels ? | Vérification **à la soumission et à la validation RH** ; débit **uniquement à l'approbation finale** (pas de réservation en base). Droits annuels par type (ex. 30 j pour `ANNUAL`), **sans prorata** la première année en V1. Report d'une année sur l'autre paramétrable (`leave.max_carry_over_days`, 0 par défaut). | Phase 3 / Phase 6 | ☐ |
| **Q05** | Annulation d'un congé | Jusqu'à quand l'employé peut-il annuler ? Que devient le solde ? | Annulation libre par l'employé en `PENDING_MANAGER` ou `PENDING_HR`. Un congé **`APPROVED` peut être annulé avant sa date de début** → statut `CANCELLED`, solde recrédité, RH notifié. Après le début, seul le RH peut corriger. | Phase 3 / Phase 6 | ☐ |
| **Q06** | Règles de soumission | Dates passées autorisées ? Chevauchement ? Justificatif fichier ? | Dates **futures uniquement** (saisie rétroactive réservée au RH). **Chevauchement interdit** avec toute demande `PENDING_*` ou `APPROVED`. Justification **textuelle** obligatoire pour les types marqués `requires_justification`. **Pas d'upload de fichier en V1.** | Phase 6 | ☐ |
| **Q07** | Détection des absences | Les absences sont-elles saisies par le RH ou déduites des pointages manquants ? | **Job quotidien** : chaque jour ouvré sans pointage, sans congé `APPROVED` et sans absence existante → absence `UNJUSTIFIED` (`source = AUTO`), notification employé + RH. Le RH régularise en `JUSTIFIED` avec motif. Saisie manuelle RH possible. Les absences `AUTO` sont supprimées si un congé est approuvé ou un pointage corrigé sur les mêmes dates. | Phase 3 / Phase 7 | ☐ |
| **Q08** | Pointage | Plusieurs sessions par jour ? Pointage pendant un congé ? Qui pointe ? | **Une session par jour** (1 check-in, 1 check-out). Pointage refusé les week-ends, jours fériés et jours de congé approuvé. **Tous les employés pointent** (managers et RH compris). Retard = arrivée après `work.start_time + tolérance` ; départ anticipé mesuré ; check-out manquant → `INCOMPLETE` → correction RH justifiée. | Phase 3 / Phase 7 | ☐ |
| **Q09** | Salaire et documents | Comment produire l'attestation de salaire ? Qui voit le salaire ? Qui télécharge quoi ? Où stocker les PDF ? | `base_salary` stocké dans `employees`, **visible uniquement par les RH** (masqué pour managers, employés, admin, et dans les logs d'audit). Certificat de travail **réservé aux employés archivés**. Téléchargement autorisé au **propriétaire et au RH**. PDF stockés sur **filesystem** (volume Docker) derrière `FileStorageService`. | Phase 3 / Phase 8 | ☐ |
| **Q10** | Archivage | Que devient un employé archivé ? Peut-on le réactiver ? | `status = ARCHIVED`, `end_date` obligatoire, **compte utilisateur désactivé**, retiré des équipes et des statistiques actives, historique conservé. **Réactivation possible par le RH** (compte réactivé, nouveau mot de passe temporaire). | Phase 5 | ☐ |

---

## B. Choix techniques et sécurité

| ID | Sujet | Question | Proposition par défaut | Bloquant pour | Décision |
|---|---|---|---|---|---|
| **Q11** | Notifications et e-mails | Notifications in-app seulement ou aussi par e-mail ? Mot de passe oublié en libre-service ? | **In-app uniquement** (polling 30 s), pas d'e-mail en V1. Pas de « mot de passe oublié » : réinitialisation par ADMIN/RH avec mot de passe temporaire et changement obligatoire. | Phase 4 / Phase 9 | ☐ |
| **Q12** | Sécurité des tokens et mots de passe | Où stocker les tokens ? Quelle politique de mot de passe ? | Access token **JWT 15 min en mémoire** ; refresh token **opaque 7 jours en cookie `HttpOnly`/`SameSite=Strict`**, rotation à chaque refresh, hash SHA-256 en base, révocation au logout/désactivation. Mot de passe : **12 caractères min, 3 catégories sur 4** ; verrouillage 15 min après 5 échecs. | Phase 4 | ☐ |
| **Q13** | Clés primaires | `BIGINT` identity ou `UUID` ? | **`BIGINT` identity** (lisible, performant). | Phase 3 | ☐ |
| **Q14** | Localisation | Pays, devise, fuseau horaire, jours fériés, types de congés légaux ? | Interface en **français**. **Maroc** : devise `MAD`, fuseau `Africa/Casablanca` (paramètres modifiables dans l'application). Les jours fériés sont configurables par les RH. | Phase 3 (seed) | ☑ Maroc (`MAD`, `Africa/Casablanca`) |
| **Q15** | Frontend / UI | Bibliothèque UI ou CSS maison ? | **CSS Modules + design tokens maison**, React Hook Form + Zod, TanStack Query, Recharts. Alternatives : Tailwind CSS ou MUI/Ant Design. | Phase 2 / Phase 4 | ☐ |
| **Q16** | Audit | Qui consulte le journal d'audit ? Combien de temps le conserver ? | Consultable par **ADMIN uniquement**, valeurs sensibles masquées, conservation illimitée en V1. | Phase 4 | ☐ |
| **Q17** | Multi-entité | Plusieurs entreprises / sites / devises ? | **Mono-entreprise** (une société, un fuseau, une devise). | Phase 3 | ☐ |
| **Q18** | Données de démonstration | Faut-il un jeu de données de démo ? Comment créer le premier admin ? | Admin initial créé au démarrage via `EMS_ADMIN_EMAIL` / `EMS_ADMIN_PASSWORD` (aucun mot de passe dans les migrations). Jeu de démo (départements, postes, employés, congés) chargé **uniquement en profil `dev`**. | Phase 2 / Phase 3 | ☐ |

---

## C. Synthèse des points bloquants pour la Phase 3 (schéma)

| ID | Décision attendue | Impact si non répondu |
|---|---|---|
| Q01 | Rôle unique + héritage | Structure de `users` / `user_roles` |
| Q02 | Demandes sans manager, demandes du RH | Colonnes `manager_id`, règle de workflow, permission de secours |
| Q03 | Jours ouvrés, pas de demi-journée | Type de `working_days`, calcul |
| Q04 | Débit à l'approbation finale, pas de prorata | Structure de `leave_balances`, règles de solde |
| Q05 | Annulation d'un congé approuvé | Statuts et transitions |
| Q07 | Absences automatiques | Table `absences`, colonnes `source` / `recorded_by` |
| Q08 | Une session de pointage par jour | Structure de `attendance_records` |
| Q09 | Salaire sensible, documents | Colonnes `base_salary`, `document_requests`, `administrative_documents` |
| Q14 | Pays, devise, fuseau | Seed des jours fériés, types de congés, paramètres |

**Sans réponse de votre part, les propositions par défaut ci-dessus seront appliquées telles quelles.**

---

## D. Hypothèses complémentaires (non bloquantes, prises par défaut)

1. **Pagination** : 20 éléments par page par défaut, 100 maximum.
2. **Recherche employés** : par nom, prénom, matricule, email (correspondance partielle, insensible à la casse).
3. **Devise** : une seule devise pour toute l'entreprise (`company.currency`).
4. **Durée de vie des tokens** : access 15 min, refresh 7 jours, refresh token expiré purgé périodiquement.
5. **Notification à la création de compte** : notification in-app « Bienvenue » + obligation de changer le mot de passe à la première connexion.
6. **Pas de suppression** : un département ou un poste utilisé ne peut pas être supprimé, seulement désactivé (`active = false`) ; un type de congé utilisé ne peut pas être supprimé, seulement désactivé.
7. **Responsable de département** : non géré en V1 ; l'encadrement est porté uniquement par `employees.manager_id` (relation manager → équipe).
8. **Jours fériés** : saisis par le RH ou l'ADMIN ; ils s'appliquent à toute l'entreprise.
9. **Journalisation** : logs applicatifs JSON en production, niveau `INFO` (niveau `DEBUG` pour la sécurité en dev uniquement) ; aucune donnée sensible (mot de passe, token, salaire) dans les logs.
10. **Sauvegarde** : en développement, volume Docker PostgreSQL ; en production, sauvegardes `pg_dump` documentées dans le guide d'exploitation (Phase 10).
