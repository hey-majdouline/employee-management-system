# Déploiement gratuit — Vercel + Railway + Neon

> **Statut (26/12/2026) :**
> - **Neon (PostgreSQL 18)** : créé et connecté ✅ (base `neondb`, utilisateur `neondb_owner`).
> - **Railway (backend Spring Boot, Docker)** : déployé et en ligne ✅ — `https://employee-management-system-production-6e5df4e1.up.railway.app/actuator/health` renvoie `{"status":"UP"}`. Plan **Free / essai** sans carte bancaire (5 $ de crédit d'usage offert par mois).
> - **Vercel (frontend React)** : déployé et en ligne ✅ — **https://employee-management-system-omega-tan.vercel.app** (root directory `frontend`, rewrite `/api/*` vers Railway). Vérifié : page 200, `/dashboard` 200 (fallback SPA), `/api/v1/auth/me` sans token → 401 JSON `ProblemDetail`, login `rh@ems.local` → 200 + cookie `HttpOnly; SameSite=Strict`, refresh → 200.
>
> Les limites gratuites citées sont celles publiées par les éditeurs (vérifiées en décembre 2026) et peuvent évoluer.

## 1. Pourquoi cette architecture

| Besoin | Service gratuit | Rôle |
|---|---|---|
| Interface React (statique) | **Vercel — plan Hobby** | Sert le build Vite (`frontend/dist`) en HTTPS + CDN, redéploiement automatique à chaque `git push` |
| API Spring Boot (Java 25) | **Railway — plan Free (Docker)** | Construit `backend/Dockerfile` et exécute le jar (0,5 Go RAM max, s'endort après 5–10 min d'inactivité) |
| PostgreSQL 18 | **Neon — Free plan** | Base managée gratuite **sans expiration** (0,5 Go, scale-to-zero après 5 min d'inactivité) |

Pourquoi ne pas tout mettre sur Vercel ? Le plan Hobby héberge des sites statiques et des fonctions (JS/TS, Python…) mais **pas un serveur Spring Boot/JVM long** avec base PostgreSQL persistante. Le frontend va donc sur Vercel, l'API sur Railway, la base sur Neon — les trois gratuitement et **sans carte bancaire**.

> **Pourquoi Railway et pas Render ?** En décembre 2026, Render demande une carte bancaire (« Add card ») à la création d'un Web Service, même sur le plan Free. Railway propose le plan **Free** à 0 € sans carte : **5 $ de crédit d'usage offert chaque mois** (pas une facture — sans carte enregistrée, aucun prélèvement n'est possible ; si le crédit est épuisé, le service s'arrête jusqu'au mois suivant). Les nouveaux comptes ont en plus 30 jours d'essai avec 5 $ de crédit unique.
>
> **Pourquoi Neon plutôt que le PostgreSQL de Railway/Render ?** La base Neon Free est permanente et gratuite (0,5 Go), et séparer la base de l'hébergeur évite de la recréer si on change d'hébergeur.

### Flux d'une requête

```
Navigateur ──https://<app>.vercel.app/api/v1/...──► Vercel (rewrite /api/*)
                                                         │  proxy (timeout 120 s)
                                                         ▼
                  https://employee-management-system-production-6e5df4e1.up.railway.app/api/v1/...
                                                         │
                                                         ▼
                                              Spring Boot (Docker) ──► Neon PostgreSQL
```

Le navigateur ne voit qu'**une seule origine** (`https://<app>.vercel.app`) : le cookie de refresh reste `HttpOnly; SameSite=Strict; Secure`, sans problème CORS ni blocage des cookies tiers (Safari/ITP). Le réveil de Railway (quelques secondes à ~1 min après 5–10 min d'inactivité) tient dans le timeout de rewrite Vercel (120 s).

## 2. Prérequis

- Compte **GitHub** avec le dépôt poussé (`hey-majdouline/employee-management-system`, branche `main`).
- Comptes gratuits **Vercel** (Hobby), **Railway** (Free) et **Neon** (Free) — connexion avec GitHub possible. Aucune carte bancaire n'est demandée pour ces plans.
- Le dépôt GitHub peut être public (portfolio) : **aucun secret n'est dans le code**, tout passe par des variables d'environnement.

## 3. Étape 1 — Base PostgreSQL sur Neon (fait)

1. Sur [neon.tech](https://console.neon.tech) → **New Project** : nom `ems`, région `eu-central-1` (Francfort).
2. Dashboard → **Connect** → copie la chaîne de connexion :
   `postgresql://<user>:<password>@<host>.neon.tech/<db>?sslmode=require`
3. Pour le backend, découpe-la en 3 variables :
   - `DB_URL` = `jdbc:postgresql://<host>.neon.tech/<db>?sslmode=require` (garder `jdbc:`)
   - `DB_USERNAME` = `<user>` (ex. `neondb_owner`)
   - `DB_PASSWORD` = `<password>`
4. Rien à créer manuellement : **Flyway** applique `V1` (schéma, 22 tables) et `V2` (seed : rôles, 37 permissions, types, paramètres) au premier démarrage du backend. `spring.jpa.hibernate.ddl-auto=validate` vérifie ensuite le schéma.

## 4. Étape 2 — Backend Spring Boot sur Railway (fait)

1. [railway.com](https://railway.com) → **Login with GitHub** → **New Project → Deploy from GitHub repo** → choisir `employee-management-system`.
2. Cliquer sur le service créé → **Settings** :
   - **Root Directory** : `backend` ⚠️ (sinon Railway/Railpack échoue : le `Dockerfile` est dans `backend/`)
   - **Build** : Dockerfile détecté automatiquement
   - **Deploy → Healthcheck Path** : `/actuator/health`
   - **Networking → Public Networking → Generate Domain** : saisir le port `8080` (le champ est vide avec un simple placeholder) → noter l'URL `https://<service>.up.railway.app`.
3. Onglet **Variables** → **Raw Editor** → coller les variables ci-dessous, puis cliquer sur **Deploy** (les changements sont d'abord « Staged ») :

| Variable | Valeur (production / démo portfolio) | Remarque |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://<host>.neon.tech/<db>?sslmode=require` | Neon — ⚠️ doit contenir l'hôte Neon, sans guillemets |
| `DB_USERNAME` | `<user>` | Neon |
| `DB_PASSWORD` | `<password>` | Neon (secret) |
| `JWT_SECRET` | long secret aléatoire (≥ 32 octets, ex. `openssl rand -base64 48`) | **jamais** le secret de dev |
| `EMS_ADMIN_EMAIL` | ton e-mail admin | changement de mot de passe forcé au 1er login |
| `EMS_ADMIN_PASSWORD` | mot de passe temporaire fort (≥ 12 caractères, maj., min., chiffre, spécial) | à remplacer au 1er login |
| `EMS_DEMO_DATA` | `true` pour un portfolio de démonstration, sinon `false` | crée les comptes `rh@ems.local`, `manager@ems.local`, `employe@ems.local`… |
| `APP_COOKIE_SECURE` | `true` | HTTPS |
| `APP_COOKIE_SAME_SITE` | `Strict` | laisser par défaut avec le rewrite Vercel |
| `APP_CORS_ALLOWED_ORIGINS` | `https://<app>.vercel.app` | à mettre après création du projet Vercel |
| `APP_FRONTEND_URL` | `https://<app>.vercel.app` | liens éventuels |
| `APP_TIMEZONE` | `Africa/Casablanca` | fuseau métier (devise par défaut `MAD` via les paramètres ; peut aussi être changé dans Administration → Paramètres) |
| `EMS_JOBS_ENABLED` | `true` | clôture de journée + détection des absences |
| `APP_STORAGE_PATH` | `/app/data/storage` | voir limite ci-dessous |
| `JAVA_OPTS` | `-XX:MaxRAMPercentage=60 -Duser.timezone=UTC` | marge mémoire pour 0,5 Go |

> `PORT` ne doit **pas** être défini manuellement : Railway l'injecte et l'application l'utilise automatiquement (`server.port: ${SERVER_PORT:${PORT:8080}}`).
>
> **Limites Railway Free à connaître :** 5 $ de crédit d'usage par mois (offert, sans carte) ; le service s'endort après 5–10 min sans trafic et se réveille à la requête suivante ; le système de fichiers est **éphémère** → les PDF générés et stockés dans `/app/data/storage` sont perdus à chaque redéploiement/redémarrage (les demandes de documents et l'historique restent en base ; le PDF peut être régénéré par une nouvelle demande). Pour un portfolio, c'est acceptable ; pour persister les PDF, brancher plus tard un stockage objet (S3/Cloudflare R2) derrière `FileStorageService`.

4. Vérifications effectuées le 26/12/2026 :
   - `GET https://employee-management-system-production-6e5df4e1.up.railway.app/actuator/health` → `{"groups":["liveness","readiness"],"status":"UP"}` (HTTP 200).
   - `GET .../v3/api-docs` → HTTP 200 (~49 Ko).
   - Logs de démarrage : `Initialisation des données de démonstration (EMS_DEMO_DATA=true)`.

## 5. Étape 3 — Frontend React sur Vercel

1. `frontend/vercel.json` contient déjà l'URL Railway réelle dans le rewrite `/api/:path*` (remplacée et poussée sur `main`).
2. [vercel.com/new](https://vercel.com/new) → **Continue with GitHub** → autorise Vercel → importe `employee-management-system`.
3. Réglages du projet :
   - **Root Directory** : `frontend` (cliquer *Edit* et sélectionner `frontend`)
   - **Framework Preset** : Vite (détecté)
   - **Build Command** : `npm run build`
   - **Output Directory** : `dist`
   - **Install Command** : `npm ci`
   - **Variables d'environnement** : aucune obligatoire (`VITE_API_URL` vaut `/api/v1` par défaut, proxyfié par le rewrite).
4. **Deploy** → tu obtiens `https://<app>.vercel.app`. Vérifie que `/dashboard` se recharge correctement (le rewrite SPA renvoie `index.html`) et que `/api/v1/...` passe bien (voir checklist §7).
5. Retourne sur Railway → met à jour `APP_CORS_ALLOWED_ORIGINS` et `APP_FRONTEND_URL` avec l'URL Vercel définitive, puis **Deploy** (les rewrites Vercel appellent le backend sans CORS côté navigateur puisque tout est même-origine).

### Variante sans rewrite (appel direct de l'API)

Si tu préfères que le navigateur appelle directement Railway (ex. si tu quittes Vercel) :

- Vercel : variable `VITE_API_URL=https://<service>.up.railway.app/api/v1` (puis redéploiement).
- Railway : `APP_CORS_ALLOWED_ORIGINS=https://<app>.vercel.app`, `APP_COOKIE_SECURE=true`, `APP_COOKIE_SAME_SITE=None`.

Inconvénient : le cookie de refresh devient un cookie **tiers**, bloqué par Safari (ITP) et potentiellement par d'autres navigateurs → la session se perd au rechargement sur ces navigateurs. À réserver au dépannage.

## 6. Optionnel — domaine, secrets et déploiement continu

- **CI/CD** : chaque `push` sur `main` redéploie automatiquement Vercel et Railway ; le workflow `.github/workflows/ci.yml` (GitHub Actions) exécute en parallèle les tests backend sur PostgreSQL 18, le build + tests frontend et le build des images Docker.
- **Rotation des secrets** : le mot de passe Neon, `JWT_SECRET` et `EMS_ADMIN_PASSWORD` ont circulé dans une conversation pendant la mise en place. Pour les régénérer : Neon Console → **Settings → Reset password** (puis mettre à jour `DB_PASSWORD` sur Railway), nouvelle valeur pour `JWT_SECRET`, et changer le mot de passe admin à la première connexion (forcé par l'application).
- **Nom de domaine** : `*.vercel.app` est suffisant pour un portfolio. Plus tard, un domaine personnalisé (~10 €/an) ou le pack **GitHub Student Developer Pack** (offres étudiantes : crédits cloud, domaine…) peut donner un plus.
- **Sécurité** : ne réutilise jamais `EMS_DEMO_DATA=true` avec de vraies données personnelles ; les comptes de démo ont des mots de passe publics (`Demo@123456`), c'est voulu pour que les recruteurs testent. Le compte admin doit avoir un mot de passe unique (changement forcé au 1er login).

## 7. Checklist de vérification après déploiement

- [x] `GET https://employee-management-system-production-6e5df4e1.up.railway.app/actuator/health` → `{"status":"UP"}`.
- [x] `https://employee-management-system-omega-tan.vercel.app` répond 200 ; `/dashboard` renvoie aussi le `index.html` (fallback SPA, pas de 404).
- [x] Connexion API `rh@ems.local` / `Demo@123456` à travers le rewrite Vercel → 200 + cookie `ems_refresh` `HttpOnly; SameSite=Strict; Path=/api/v1/auth`.
- [ ] Connexion dans le navigateur → tableau de bord RH avec données, puis **recharger la page** (`F5`) : la session est restaurée via le cookie de refresh.
- [ ] Mettre `APP_CORS_ALLOWED_ORIGINS=https://employee-management-system-omega-tan.vercel.app`, `APP_FRONTEND_URL=https://employee-management-system-omega-tan.vercel.app` et vérifier `APP_COOKIE_SECURE=true` sur Railway, puis redéployer.
- [ ] Parcours congé, pointage (check-in/check-out), demande de document → validation RH → téléchargement PDF (`%PDF`).
- [ ] Déconnexion → le refresh est refusé (retour à `/login`).
- [ ] `admin@ems.local` avec `EMS_ADMIN_PASSWORD` → changement de mot de passe forcé, puis accès aux pages Administration.
- [ ] `https://<app>.vercel.app/api/v1/...` (sans token) renvoie bien du JSON d'erreur `ProblemDetail`, pas la page HTML.

## 8. Dépannage (cas réellement rencontrés)

| Symptôme | Cause | Correction |
|---|---|---|
| Build Railway : `Railpack failed to prepare the build` | Root Directory resté à la racine (pas de `Dockerfile` à la racine) | **Settings → Root Directory** = `backend`, puis redéployer |
| Statut `Crashed`, logs : `UnknownHostException: db` | `DB_URL` contenait un hôte `db` au lieu de l'hôte Neon | Remettre l'URL JDBC Neon complète dans **Variables → `DB_URL`**, puis **Deploy** |
| Statut `Crashed`, logs : connexion PostgreSQL / `FlywaySqlUnableToConnectToDbException` | Variables absentes ou non appliquées (les changements « Staged » n'ont pas été déployés) | Vérifier les variables puis cliquer sur le bouton violet **Deploy** sur le canvas |
| Bouton **Generate Domain** grisé | Le champ du port est vide (le `8080` gris est un placeholder) | Cliquer dans le champ, taper `8080`, puis **Generate Domain** |
| 502 / 504 sur `/api/v1/...` au 1er appel | Service Railway endormi (réveil quelques secondes à ~1 min) ou URL backend erronée dans `frontend/vercel.json` | Attendre, vérifier l'URL Railway exacte, redéployer Vercel |
| Session perdue au rechargement | Cookie non `Secure` ou `SameSite=Strict` en cross-origin | Utiliser le rewrite Vercel (recommandé) ou `APP_COOKIE_SECURE=true` + `APP_COOKIE_SAME_SITE=None` |
| Backend redémarre / OOM | 0,5 Go de RAM sur Railway Free | `JAVA_OPTS=-XX:MaxRAMPercentage=50 -XX:+UseSerialGC -Duser.timezone=UTC` voire `-Xmx280m` |
| PDF introuvable après redémarrage | FS éphémère Railway | Limite connue (stockage objet à brancher plus tard) |

## 9. Ce qui n'est pas couvert par ce guide

- Le déploiement Vercel reste à faire avec ton compte personnel (l'assistant ne peut pas créer tes comptes). La configuration locale, elle, est testée (build, tests, fumée API, navigateur), et le backend Railway + la base Neon sont vérifiés en ligne.
- Le stockage durable des PDF, l'envoi d'e-mails (aucun SMTP pour l'instant) et le monitoring avancé : voir le backlog `docs/roadmap-todo.md`.
