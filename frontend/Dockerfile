# Étape 1 : build des fichiers statiques avec Node
FROM node:22-alpine AS build
WORKDIR /app
# On copie d'abord les manifestes : la couche npm ci reste en cache tant que les dépendances ne changent pas.
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# Étape 2 : service des fichiers par nginx, sans droits root
FROM nginxinc/nginx-unprivileged:stable-alpine
USER root
# curl : healthcheck en HTTPS qui verifie le certificat (S57)
RUN apk del nginx-module-geoip nginx-module-image-filter nginx-module-njs nginx-module-xslt \
 && apk add --no-cache --upgrade nginx curl \
 && apk upgrade --no-cache
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
USER 101
# S57 : HTTPS uniquement (TLS 1.3) ; certificat et cle montes dans /tls par docker-compose.yml
EXPOSE 8443
