# syntax=docker/dockerfile:1
FROM node:24-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npx ng build

# Unprivileged nginx: serves the app, proxies /api to the backend, renders config from env vars.
FROM nginxinc/nginx-unprivileged:1.29-alpine
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx/security-headers.inc.template /etc/nginx/templates/security-headers.inc.template
COPY nginx/config.json.template /etc/nginx/templates/config.json.template
COPY --from=build /build/dist/web/browser /usr/share/nginx/html
ENV API_UPSTREAM=http://backend:8080 \
    MAP_STYLE_URL=https://tiles.openfreemap.org/styles/liberty \
    MAP_ORIGINS=https://tiles.openfreemap.org \
    TURNSTILE_SITE_KEY= \
    REAL_IP_FROM=127.0.0.1/32 \
    NGINX_ENVSUBST_OUTPUT_DIR=/etc/nginx/conf.d
EXPOSE 8080
