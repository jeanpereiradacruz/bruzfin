package com.bruzfin.api.realm;

import static com.bruzfin.api.support.KeycloakPkce.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;

import com.bruzfin.api.support.KeycloakPkce;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * Emails de sistema do realm {@code bruzfin} (KAN-22): o SMTP vem das variáveis de ambiente do compose
 * (aqui, o Mailpit) e os links de verificação e de recuperação de senha têm a validade combinada.
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Emails de sistema do realm bruzfin")
class KeycloakEmailIT {

    private static final Network NETWORK = Network.newNetwork();

    @Container
    static final GenericContainer<?> MAILPIT = new GenericContainer<>("axllent/mailpit:v1.33.0")
            .withNetwork(NETWORK)
            .withNetworkAliases("mailpit")
            .withExposedPorts(8025)
            .waitingFor(Wait.forHttp("/readyz").forPort(8025));

    @Container
    static final KeycloakContainer KEYCLOAK = new KeycloakContainer("quay.io/keycloak/keycloak:26.8.2")
            .withNetwork(NETWORK)
            .withEnv("BRUZFIN_SMTP_HOST", "mailpit")
            .withEnv("BRUZFIN_SMTP_PORT", "1025")
            .withEnv("BRUZFIN_SMTP_FROM", "nao-responda@bruzfin.test")
            .withRealmImportFiles("/keycloak/bruzfin-realm.json", "/keycloak/dev/bruzfin-users-0.json")
            .dependsOn(MAILPIT);

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final Pattern ACTION_TOKEN = Pattern.compile("[?&]key=([A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+)");

    @BeforeEach
    void emptyMailbox() {
        send(HttpRequest.newBuilder(mailpit("/api/v1/messages")).DELETE().build());
    }

    @Test
    @DisplayName("recuperar senha envia o email pelo SMTP configurado, com link válido por 30 minutos")
    void resetPasswordEmailExpiresIn30Minutes() {
        KeycloakPkce keycloak = new KeycloakPkce(KEYCLOAK.getAuthServerUrl());
        HttpResponse<String> login = keycloak.authorize(Map.of("code_challenge", "a".repeat(43), "code_challenge_method", "S256"));
        String resetUrl = href(login.body(), "login-actions/reset-credentials");
        HttpResponse<String> resetPage = send(HttpRequest.newBuilder(absolute(resetUrl))
                .header("Cookie", cookies(login))
                .GET().build());
        String action = formAction(resetPage.body(), "kc-reset-password-form");

        send(HttpRequest.newBuilder(absolute(action))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Cookie", cookies(login) + "; " + cookies(resetPage))
                .POST(HttpRequest.BodyPublishers.ofString("username=" + URLEncoder.encode(TEST_USER, StandardCharsets.UTF_8)))
                .build());

        JsonNode email = latestEmailTo(TEST_USER);
        assertThat(email.get("From").get("Address").asString()).isEqualTo("nao-responda@bruzfin.test");
        assertThat(lifespanSeconds(email)).isEqualTo(Duration.ofMinutes(30).toSeconds());
    }

    @Test
    @DisplayName("cadastro envia a verificação de email com link válido por 12 horas")
    void signUpVerificationEmailExpiresIn12Hours() {
        String newUser = "cadastro-" + System.nanoTime() + "@bruzfin.test";
        KeycloakPkce keycloak = new KeycloakPkce(KEYCLOAK.getAuthServerUrl());
        HttpResponse<String> register = keycloak.authorize(Map.of(
                "code_challenge", "a".repeat(43), "code_challenge_method", "S256", "prompt", "create"));
        String action = formAction(register.body(), "kc-register-form");

        HttpResponse<String> submitted = send(HttpRequest.newBuilder(absolute(action))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Cookie", cookies(register))
                .POST(HttpRequest.BodyPublishers.ofString(registrationForm(register.body(), newUser)))
                .build());
        assertThat(submitted.statusCode()).as("cadastro aceito").isEqualTo(302);
        // O email sai quando o navegador abre a tela "Confira seu email" (ação pendente VERIFY_EMAIL).
        send(HttpRequest.newBuilder(absolute(KeycloakPkce.location(submitted)))
                .header("Cookie", cookies(register) + "; " + cookies(submitted))
                .GET().build());

        // A validade vem de actionTokenGeneratedByUserLifespan.verify-email: só vale para o link do cadastro
        // (o envio pelo console de administração usa a validade de ações do admin).
        assertThat(lifespanSeconds(latestEmailTo(newUser))).isEqualTo(Duration.ofHours(12).toSeconds());
    }

    @Test
    @DisplayName("reenvio da verificação de email espera 2 minutos")
    void verifyEmailResendHasCooldown() {
        String admin = adminToken();
        JsonNode verifyEmail = KeycloakPkce.json(send(HttpRequest.newBuilder(
                        admin("/authentication/required-actions/VERIFY_EMAIL"))
                .header("Authorization", "Bearer " + admin).GET().build()).body());
        assertThat(verifyEmail.get("config").get("emailResendCooldownSeconds").asString()).isEqualTo("120");
    }

    /** Preenche os campos do formulário de cadastro do tema padrão (a senha só aparece se o realm pedir). */
    private static String registrationForm(String html, String email) {
        String form = html.substring(html.indexOf("id=\"kc-register-form\""));
        form = form.substring(0, form.indexOf("</form>"));
        Matcher inputs = Pattern.compile("<input[^>]*name=\"([^\"]+)\"(?:[^>]*value=\"([^\"]*)\")?").matcher(form);
        Map<String, String> values = new java.util.LinkedHashMap<>();
        while (inputs.find()) {
            String name = inputs.group(1);
            String value = switch (name) {
                case "email", "username" -> email;
                case "firstName" -> "Pessoa";
                case "lastName" -> "Teste";
                case "password", "password-confirm" -> "Cadastro1234";
                default -> inputs.group(2) == null ? "" : inputs.group(2);
            };
            values.put(name, value);
        }
        return values.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    /** Validade do action token do link ({@code exp - iat}), em segundos. */
    private static long lifespanSeconds(JsonNode email) {
        Matcher matcher = ACTION_TOKEN.matcher(email.get("Text").asString());
        assertThat(matcher.find()).as("link com action token no email").isTrue();
        JsonNode claims = KeycloakPkce.claims(matcher.group(1));
        return claims.get("exp").asLong() - claims.get("iat").asLong();
    }

    private static JsonNode latestEmailTo(String address) {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            JsonNode messages = KeycloakPkce.json(send(HttpRequest.newBuilder(mailpit("/api/v1/messages")).GET().build()).body())
                    .get("messages");
            for (JsonNode message : messages) {
                boolean toAddress = message.get("To").valueStream()
                        .anyMatch(to -> address.equals(to.get("Address").asString()));
                if (toAddress) {
                    return KeycloakPkce.json(send(HttpRequest.newBuilder(
                            mailpit("/api/v1/message/" + message.get("ID").asString())).GET().build()).body());
                }
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Nenhum email para " + address + " chegou ao Mailpit");
    }

    private static String adminToken() {
        String form = Map.of("grant_type", "password", "client_id", "admin-cli",
                        "username", KEYCLOAK.getAdminUsername(), "password", KEYCLOAK.getAdminPassword())
                .entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpResponse<String> response = send(HttpRequest.newBuilder(
                        URI.create(KEYCLOAK.getAuthServerUrl() + "/realms/master/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build());
        return KeycloakPkce.json(response.body()).get("access_token").asString();
    }

    private static URI admin(String path) {
        return URI.create(KEYCLOAK.getAuthServerUrl() + "/admin/realms/bruzfin" + path);
    }

    private static URI mailpit(String path) {
        return URI.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025) + path);
    }

    private static URI absolute(String url) {
        return URI.create(KEYCLOAK.getAuthServerUrl()).resolve(url);
    }

    private static String href(String html, String contains) {
        Matcher matcher = Pattern.compile("href=\"([^\"]*" + Pattern.quote(contains) + "[^\"]*)\"").matcher(html);
        assertThat(matcher.find()).as("link " + contains + " na página").isTrue();
        return matcher.group(1).replace("&amp;", "&");
    }

    private static String formAction(String html, String formId) {
        Matcher matcher = Pattern.compile("<form[^>]*id=\"" + formId + "\"[^>]*action=\"([^\"]+)\"").matcher(html);
        assertThat(matcher.find()).as("formulário " + formId).isTrue();
        return matcher.group(1).replace("&amp;", "&");
    }

    /** Mesmo motivo do {@link KeycloakPkce}: os cookies do Keycloak são {@code Secure} e o java.net não os reenvia. */
    private static String cookies(HttpResponse<?> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .map(cookie -> cookie.split(";", 2)[0])
                .collect(Collectors.joining("; "));
    }

    private static HttpResponse<String> send(HttpRequest request) {
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
