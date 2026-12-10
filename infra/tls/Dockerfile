# S57 (NF-01) - Image du service tls-init (docker-compose.yml) : genere les certificats TLS de test dans le volume
# dop-tls au premier demarrage, puis s'arrete. Build : docker build -t dop/tls-init infra/tls
FROM alpine:3.25
RUN apk add --no-cache openssl \
 && apk upgrade --no-cache \
 && addgroup -S -g 10001 tls && adduser -S -D -H -u 10001 -G tls tls \
 && mkdir /tls && chown 10001:10001 /tls && chmod 750 /tls
COPY --chmod=755 generer-certificats.sh /usr/local/bin/generer-certificats.sh
USER 10001
ENTRYPOINT ["/usr/local/bin/generer-certificats.sh"]
