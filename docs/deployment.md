# Déploiement gratuit — Vercel + Render + Neon

> **Statut :** procédure et fichiers de configuration prêts (`frontend/vercel.json`, variables d'environnement, cookie `SameSite` configurable, port `PORT` honoré).
> **Non exécutée par l'assistant** faute de comptes cloud : chaque étape est à réaliser par toi (environ 20–30 min la première fois). Les limites gratuites citées sont celles publiées par les éditeurs (vérifiées le 23/12/2026) et peuvent évoluer.

## 1. Pourquoi cette architecture

| Besoin | Service gratuit | Rôle |
|---|---|---|
| Interface React (statique) | **Vercel — plan Hobby** | Sert le build Vite (`frontend/dist`) en HTTPS + CDN, redéploiement automatique à chaque `git push` |
| API Spring Boot (Java 25) | **Render — Web Service Free (Docker)** | Construit `backend/Dockerfile` et exécute le jar (512 Mo RAM, sans carte bancaire) |
| PostgreSQL 18 | **Neon — Free plan** | Base managée gratuite **sans expiration** (0,5 Go, scale-to-zero après 5 min d'inactivité) |

Pourquoi ne pas tout mettre sur Vercel ? Le plan Hobby héberge des sites statiques et des fonctions (JS/TS, Python…) mais **pas un serveur Spring Boot/JVM long** avec base PostgreSQL persistante. Le frontend va donc sur Vercel, l'API sur Render, la base sur Neon — les trois gratuitement.

Pourquoi Neon plutôt que le PostgreSQL gratuit de Render ? Le PostgreSQL gratuit de Render **expire après 30 jours** (puis suppression après 14 jours de grâce) ; celui de Neon est **permanent** sur le plan Free.

### Flux d'une requête

```
Navigateur ──https://<app>.vercel.app/api/v1/...──► Vercel (rewrite /api/*)
                                                        │  proxy (timeout 120 s)
                                                        ▼
                                        https://<backend>.onrender.com/api/v1/...
                                                        │
                                                        ▼
                                             Spring Boot (Docker) ──► Neon PostgreSQL
```

Le navigateur ne voit qu'**une seule origine** (`https://<app>.vercel.app`) : le cookie de refresh reste `HttpOnly; SameSite=Strict; Secure`, sans problème CORS ni blocage des cookies tiers (Safari/ITP). Le réveil de Render (~1 min après 15 min d'inactivité) tient dans le timeout de rewrite Vercel (120 s).

## 2. Prérequis

- Compte **GitHub** avec le dépôt poussé (`git push -u origin main`).
- Comptes gratuits **Vercel** (Hobby), **Render** (Free) et **Neon** (Free) — connexion avec GitHub possible pour Vercel/Render. Aucune carte bancaire n'est demandée par ces plans gratuits (à vérifier dans leurs consoles respectives).
- Le dépôt GitHub peut être public (portfolio) : **aucun secret n'est dans le code**, tout passe par des variables d'environnement.

## 3. Étape 1 — Base PostgreSQL sur Neon

1. Sur [neon.tech](https://console.neon.tech) → **New Project** : nom `ems`, région proche de ta future région Render (ex. `eu-central-1` / Francfort).
2. Récupère la chaîne de connexion (Dashboard → **Connect**), de la forme :
   `postgresql://<user>:<password>@<host>.neon.tech/<db>?sslmode=require`
3. Note les 3 valeurs pour Render :
   - `DB_URL` = `jdbc:postgresql://<host>.neon.tech/<db>?sslmode=require`
   - `DB_USERNAME` = `<user>`
   - `DB_PASSWORD` = `<password>`
4. Rien à créer manuellement : **Flyway** applique `V1` (schéma, 22 tables) et `V2` (seed : rôles, 37 permissions, types, paramètres) au premier démarrage du backend. `spring.jpa.hibernate.ddl-auto=validate` vérifie ensuite le schéma.

## 4. Étape 2 — Backend Spring Boot sur Render

1. [dashboard.render.com](https://dashboard.render.com) → **New → Web Service** → connecte le dépôt GitHub.
2. Réglages :
   - **Name** : `ems-backend` (ou ce que tu veux — l'URL sera `https://<name>.onrender.com`, à noter pour Vercel)
   - **Root Directory** : `backend`
   - **Runtime** : Docker (détecté via `backend/Dockerfile`)
   - **Instance Type** : Free
   - **Health Check Path** : `/actuator/health`
3. **Environment Variables** :

| Variable | Valeur (production / démo portfolio) | Remarque |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://<host>.neon.tech/<db>?sslmode=require` | Neon |
| `DB_USERNAME` | `<user>` | Neon |
| `DB_PASSWORD` | `<password>` | Neon (secret Render) |
| `JWT_SECRET` | long secret aléatoire (≥ 32 octets, ex. `openssl rand -base64 48`) | **jamais** le secret de dev |
| `EMS_ADMIN_EMAIL` | ton e-mail admin | changement de mot de passe forcé au 1er login |
| `EMS_ADMIN_PASSWORD` | mot de passe temporaire fort | à remplacer au 1er login |
| `EMS_DEMO_DATA` | `true` pour un portfolio de démonstration, sinon `false` | crée les comptes `rh@ems.local`, `manager@ems.local`, `employe@ems.local`… |
| `APP_COOKIE_SECURE` | `true` | HTTPS (Vercel/Render) |
| `APP_COOKIE_SAME_SITE` | `Strict` | inutile de le changer avec le rewrite Vercel |
| `APP_CORS_ALLOWED_ORIGINS` | `https://<app>.vercel.app` | à mettre après création du projet Vercel |
| `APP_FRONTEND_URL` | `https://<app>.vercel.app` | liens éventuels |
| `APP_TIMEZONE` | `Africa/Tunis` | fuseau métier |
| `EMS_JOBS_ENABLED` | `true` | clôture de journée + détection des absences |
| `APP_STORAGE_PATH` | `/app/data/storage` | voir limite ci-dessous |
| `JAVA_OPTS` | `-XX:MaxRAMPercentage=60 -Duser.timezone=UTC` | marge mémoire pour 512 Mo |

> `SERVER_PORT` est inutile : l'application utilise automatiquement la variable `PORT` fournie par Render (`server.port: ${SERVER_PORT:${PORT:8080}}`).
>
> **Limites Render Free à connaître :** le service s'endort après 15 min sans trafic et se réveille en ~1 min à la requête suivante ; 750 h d'instance par mois ; le système de fichiers est **éphémère** → les PDF générés et stockés dans `/app/data/storage` sont perdus à chaque redéploiement/redémarrage (les demandes de documents et l'historique restent en base ; le PDF peut être régénéré par une nouvelle demande). Pour un portfolio, c'est acceptable ; pour persister les PDF, brancher plus tard un stockage objet (S3/Cloudflare R2) derrière `FileStorageService`.

4. **Create Web Service** → attends la fin du build Maven (plusieurs minutes la première fois).
5. Vérifie : `https://<backend>.onrender.com/actuator/health` doit renvoyer `{"status":"UP"}`. Swagger : `https://<backend>.onrender.com/swagger-ui.html`.

## 5. Étape 3 — Frontend React sur Vercel

1. Dans `frontend/vercel.json`, remplace `https://ems-backend.onrender.com` par l'URL réelle de ton service Render (ex. `https://ems-backend-xxxx.onrender.com`) puis commit + push (ou fais-le juste avant l'import).
2. [vercel.com/new](https://vercel.com/new) → importe le dépôt GitHub.
3. Réglages du projet :
   - **Root Directory** : `frontend`
   - **Framework Preset** : Vite (détecté)
   - **Build Command** : `npm run build`
   - **Output Directory** : `dist`
   - **Install Command** : `npm ci`
   - **Variables d'environnement** : aucune obligatoire (`VITE_API_URL` vaut `/api/v1` par défaut, proxyfié par le rewrite).
4. **Deploy** → tu obtiens `https://<app>.vercel.app`. Vérifie que `/dashboard` se recharge correctement (le rewrite SPA renvoie `index.html`) et que `/api/v1/...` passe bien (voir checklist §7).
5. Retourne sur Render → mets à jour `APP_CORS_ALLOWED_ORIGINS` et `APP_FRONTEND_URL` avec l'URL Vercel définitive, puis redéploie (les rewrites Vercel, eux, appellent le backend sans CORS côté navigateur puisque tout est même-origine).

### Variante sans rewrite (appel direct de l'API)

Si tu préfères que le navigateur appelle directement Render (ex. si tu quittes Vercel) :

- Vercel : variable `VITE_API_URL=https://<backend>.onrender.com/api/v1` (puis redéploiement).
- Render : `APP_CORS_ALLOWED_ORIGINS=https://<app>.vercel.app`, `APP_COOKIE_SECURE=true`, `APP_COOKIE_SAME_SITE=None`.

Inconvénient : le cookie de refresh devient un cookie **tiers**, bloqué par Safari (ITP) et potentiellement par d'autres navigateurs → la session se perd au rechargement sur ces navigateurs. À réserver au dépannage.

## 6. Optionnel — le domaine et le déploiement continu

- **CI/CD** : chaque `push` sur `main` redéploie automatiquement Vercel et Render ; le workflow `.github/workflows/ci.yml` (GitHub Actions) exécute en parallèle les tests backend sur PostgreSQL 18, le build + tests frontend et le build des images Docker.
- **Nom de domaine** : `*.vercel.app` est suffisant pour un portfolio. Plus tard, un domaine personnalisé (~10 €/an) ou le pack **GitHub Student Developer Pack** (offres étudiantes : crédits cloud, domaine…) peut donner un plus.
- **Sécurité** : ne réutilise jamais `EMS_DEMO_DATA=true` avec de vraies données personnelles ; les comptes de démo ont des mots de passe publics (`Demo@123456`), c'est voulu pour que les recruteurs testent. Le compte admin doit avoir un mot de passe unique (le changement est forcé au 1er login).

## 7. Checklist de vérification après déploiement

- [ ] `GET https://<backend>.onrender.com/actuator/health` → `{"status":"UP"}` (patienter ~1 min si réveil).
- [ ] `https://<app>.vercel.app` affiche la page de connexion ; un rechargement de `/dashboard` ne renvoie pas de 404.
- [ ] Connexion `rh@ems.local` / `Demo@123456` (si `EMS_DEMO_DATA=true`) → tableau de bord RH avec données.
- [ ] **Recharger la page** (`F5`) : la session est restaurée via le cookie de refresh (preuve que le rewrite et le cookie `Secure` fonctionnent).
- [ ] Parcours congé, pointage (check-in/check-out), demande de document → validation RH → téléchargement PDF (`%PDF`).
- [ ] Déconnexion → le refresh est refusé (retour à `/login`).
- [ ] `admin@ems.local` avec `EMS_ADMIN_PASSWORD` → changement de mot de passe forcé, puis accès aux pages Administration.
- [ ] `https://<app>.vercel.app/api/v1/...` (sans token) renvoie bien du JSON d'erreur `ProblemDetail`, pas la page HTML.

## 8. Dépannage

| Symptôme | Cause probable | Correction |
|---|---|---|
| 502 / 504 sur `/api/v1/...` au 1er appel | Render endormi (réveil ~1 min) ou URL backend erronée dans `frontend/vercel.json` | Attendre, vérifier l'URL Render exacte, redéployer Vercel |
| Erreur CORS dans la console (variante sans rewrite) | Origine Vercel absente de `APP_CORS_ALLOWED_ORIGINS` | Ajouter l'URL exacte (`https://…`, sans `/` final) et redémarrer Render |
| Session perdue au rechargement | Cookie non `Secure` ou `SameSite=Strict` en cross-origin | Utiliser le rewrite Vercel (recommandé) ou `APP_COOKIE_SECURE=true` + `APP_COOKIE_SAME_SITE=None` |
| Backend redémarre / OOM | 512 Mo de RAM sur Render Free | `JAVA_OPTS=-XX:MaxRAMPercentage=60 -XX:+UseSerialGC` voire `-Xmx280m` |
| `Port scan timeout` / service injoignable | L'app n'écoute pas sur le port attendu | Vérifier que `PORT` n'est pas surchargé ; l'app utilise `${SERVER_PORT:${PORT:8080}}` |
| Migration Flyway en erreur | Base non vide avec un schéma divergent | Repartir d'une base Neon vierge (le seed V2 et le bootstrap admin se rejouent au démarrage) |
| PDF introuvable après redémarrage | FS éphémère Render | Limite connue (stockage objet à brancher plus tard) |

## 9. Ce qui n'est pas couvert par ce guide

- L'exécution réelle de ces étapes cloud (comptes personnels requis) : l'assistant ne peut pas créer tes comptes Vercel/Render/Neon. La configuration locale, elle, est testée (build, tests, fumée API, navigateur).
- Les images Docker et le workflow GitHub Actions n'ont pas pu être exécutés sur le poste de développement (Docker indisponible sans droits admin) ; Render exécutera `backend/Dockerfile` de son côté, ce qui validera le Dockerfile en conditions réelles.
- Le stockage durable des PDF, l'envoi d'e-mails (aucun SMTP pour l'instant) et le monitoring avancé : voir le backlog `docs/roadmap-todo.md`.
