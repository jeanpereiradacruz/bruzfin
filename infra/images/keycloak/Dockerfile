# Keycloak de produção (KAN-34): tema BruzFin e realm embutidos, build otimizado para PostgreSQL.
# Contexto: a pasta infra/. Antes, gere o tema: `pnpm --filter @bruzfin/keycloak-theme build:jar`.
#   docker build -f infra/images/keycloak/Dockerfile -t bruzfin-keycloak infra
FROM quay.io/keycloak/keycloak:26.8.2 AS builder
ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true \
    KC_METRICS_ENABLED=true \
    KC_HTTP_RELATIVE_PATH=/
COPY --chown=keycloak:keycloak keycloak-theme/providers/bruzfin-theme.jar /opt/keycloak/providers/
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.8.2
COPY --from=builder /opt/keycloak/ /opt/keycloak/
# Só o realm: os usuários de teste (keycloak/dev) nunca entram na imagem de produção.
# O import cria o realm na primeira subida e não sobrescreve um realm existente.
COPY --chown=keycloak:keycloak compose/keycloak/bruzfin-realm.json /opt/keycloak/data/import/bruzfin-realm.json
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
CMD ["start", "--optimized", "--import-realm"]
