package com.bruzfin.api.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Produção (KAN-34): o token traz o emissor público ({@code https://...ts.net/realms/bruzfin}), mas a API
 * busca as chaves no Keycloak pela rede interna ({@code jwk-set-uri}). O endereço público aqui nem existe:
 * se a API tentasse descobrir o emissor por ele, o teste falharia.
 */
@DisplayName("Chaves do token por endereço interno (jwk-set-uri)")
class JwtDecoderJwkSetUriTest {

    private static final String PUBLIC_ISSUER = "https://bruzfin.exemplo-inexistente.invalid/realms/bruzfin";

    private static HttpServer keycloak;
    private static RSAKey key;
    private static JwtDecoder decoder;

    @BeforeAll
    static void internalJwks() throws IOException, JOSEException {
        key = new RSAKeyGenerator(2048).keyID("chave-de-teste").generate();
        byte[] jwks = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        keycloak = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        keycloak.createContext("/realms/bruzfin/protocol/openid-connect/certs", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jwks.length);
            exchange.getResponseBody().write(jwks);
            exchange.close();
        });
        keycloak.start();
        String internal = "http://127.0.0.1:" + keycloak.getAddress().getPort()
                + "/realms/bruzfin/protocol/openid-connect/certs";
        decoder = new SecurityConfiguration().jwtDecoder(
                new BruzfinSecurityProperties(PUBLIC_ISSUER, "bruzfin-api", false, List.of(), internal));
    }

    @AfterAll
    static void stop() {
        keycloak.stop(0);
    }

    @Test
    @DisplayName("aceita o token do emissor público com as chaves do endereço interno")
    void acceptsTokenWithKeysFromInternalAddress() throws JOSEException {
        assertThat(decoder.decode(token(PUBLIC_ISSUER, "bruzfin-api")).getSubject()).isEqualTo("pessoa");
    }

    @Test
    @DisplayName("continua exigindo o emissor público")
    void stillChecksTheIssuer() {
        assertThatThrownBy(() -> decoder.decode(token("http://keycloak:8080/realms/bruzfin", "bruzfin-api")))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("continua exigindo a audience bruzfin-api")
    void stillChecksTheAudience() {
        assertThatThrownBy(() -> decoder.decode(token(PUBLIC_ISSUER, "account")))
                .isInstanceOf(JwtException.class);
    }

    private static String token(String issuer, String audience) throws JOSEException {
        Instant now = Instant.now();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                new JWTClaimsSet.Builder()
                        .issuer(issuer)
                        .audience(audience)
                        .subject("pessoa")
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plusSeconds(300)))
                        .build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
