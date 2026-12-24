# syntax=docker/dockerfile:1

# ---------- Étape 1 : build Vite ----------
FROM node:26-alpine AS build
WORKDIR /workspace

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

# ---------- Étape 2 : Nginx (SPA + reverse proxy /api) ----------
FROM nginx:1.29-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/dist /usr/share/nginx/html

EXPOSE 80
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD ["sh", "-c", "wget -qO- http://localhost/ >/dev/null || exit 1"]

CMD ["nginx", "-g", "daemon off;"]
