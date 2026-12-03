package com.bruzfin.api.realm;

import static com.bruzfin.api.support.KeycloakPkce.CLIENT_ID;
import static com.bruzfin.api.support.KeycloakPkce.REDIRECT_URI;
import static com.bruzfin.api.support.KeycloakPkce.TEST_PASSWORD;
import static com.bruzfin.api.support.KeycloakPkce.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bruzfin.api.support.KeycloakPkce;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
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
 * Emails de sistema e cadastro do realm {@code bruzfin}, com o Keycloak mandando para um Mailpit de verdade.
 * <ul>
 *   <li>KAN-22: o SMTP vem das variáveis do compose e os links têm a validade combinada;</li>
 *   <li>KAN-24: cadastro sem senha, confirmação do email e senha criada depois, no mesmo navegador ou em outro;</li>
 *   <li>KAN-26: recuperar senha com link de uso único, mesma política de senha e fim das outras sessões.</li>
 * </ul>
 * O container usa o tema padrão do Keycloak (o .jar do tema BruzFin não é montado): aqui se testa o fluxo,
 * não a aparência.
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Emails de sistema e cadastro no realm bruzfin")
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

    private static final String NEW_PASSWORD = "NovaSenha5678";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final Pattern ACTION_TOKEN_LINK = Pattern.compile(
            "https?://\\S+/login-actions/action-token\\?key=([A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+)\\S*");

    @BeforeEach
    void emptyMailbox() {
        send(HttpRequest.newBuilder(mailpit("/api/v1/messages")).DELETE().build());
    }

    @Test
    @DisplayName("recuperar senha envia o email pelo SMTP configurado, com link válido por 30 minutos")
    void resetPasswordEmailExpiresIn30Minutes() {
        Browser browser = new Browser();
        HttpResponse<String> login = browser.get(authorizeUrl(KeycloakPkce.challenge(KeycloakPkce.newVerifier()), false));
        HttpResponse<String> resetPage = browser.get(href(login.body(), "login-actions/reset-credentials"));

        browser.post(formAction(resetPage.body(), "kc-reset-password-form"), Map.of("username", TEST_USER));

        JsonNode email = latestEmailTo(TEST_USER);
        assertThat(email.get("From").get("Address").asString()).isEqualTo("nao-responda@bruzfin.test");
        assertThat(lifespanSeconds(email)).isEqualTo(Duration.ofMinutes(30).toSeconds());
    }

    @Test
    @DisplayName("recuperar senha: o link troca a senha uma única vez, segue a política e derruba as outras sessões")
    void resetPasswordChangesPasswordOnceAndEndsOtherSessions() {
        String user = createUser();
        KeycloakPkce pkce = new KeycloakPkce(KEYCLOAK.getAuthServerUrl());
        String otherDeviceRefresh = pkce.login(user).get("refresh_token").asString();

        String verifier = KeycloakPkce.newVerifier();
        Browser browser = new Browser();
        requestReset(browser, KeycloakPkce.challenge(verifier), user);
        String link = verificationLink(latestEmailTo(user));

        HttpResponse<String> passwordPage = followToForm(browser, link, "kc-passwd-update-form");
        assertThat(inputNames(passwordPage.body(), "kc-passwd-update-form"))
                .as("a tela de nova senha manda encerrar as outras sessões")
                .contains("logout-sessions");

        HttpResponse<String> weak = browser.post(formAction(passwordPage.body(), "kc-passwd-update-form"),
                Map.of("password-new", "curta", "password-confirm", "curta", "logout-sessions", "on"));
        assertThat(KeycloakPkce.location(weak)).as("senha fraca é recusada").isEmpty();
        HttpResponse<String> reused = browser.post(formAction(weak.body(), "kc-passwd-update-form"),
                Map.of("password-new", TEST_PASSWORD, "password-confirm", TEST_PASSWORD, "logout-sessions", "on"));
        assertThat(KeycloakPkce.location(reused)).as("senha recente é recusada (passwordHistory)").isEmpty();

        HttpResponse<String> done = browser.post(formAction(reused.body(), "kc-passwd-update-form"),
                Map.of("password-new", NEW_PASSWORD, "password-confirm", NEW_PASSWORD, "logout-sessions", "on"));
        String callback = KeycloakPkce.location(done);
        assertThat(callback).as("depois da troca, o app recebe o código").startsWith(REDIRECT_URI);
        assertThat(exchange(callback, verifier).get("email").asString()).isEqualTo(user);

        HttpResponse<String> refresh = pkce.token(Map.of("grant_type", "refresh_token", "refresh_token", otherDeviceRefresh));
        assertThat(refresh.statusCode()).as("refresh token do outro aparelho deixa de valer").isEqualTo(400);

        assertThat(pkce.login(user, NEW_PASSWORD).get("access_token")).as("entra com a nova senha").isNotNull();
        assertThatThrownBy(() -> pkce.login(user, TEST_PASSWORD)).as("a senha antiga não entra mais")
                .isInstanceOf(IllegalStateException.class);

        HttpResponse<String> again = new Browser().get(link);
        assertThat(again.statusCode()).as("o link não vale uma segunda vez").isNotEqualTo(302);
        assertThat(again.body()).doesNotContain("kc-passwd-update-form");
    }

    @Test
    @DisplayName("recuperar senha de email sem conta: mesma resposta e nenhum email enviado")
    void resetPasswordDoesNotRevealUnknownEmails() {
        String known = createUser();
        String unknown = uniqueEmail();

        HttpResponse<String> knownReply = requestReset(new Browser(), KeycloakPkce.challenge(KeycloakPkce.newVerifier()), known);
        HttpResponse<String> unknownReply = requestReset(new Browser(), KeycloakPkce.challenge(KeycloakPkce.newVerifier()), unknown);

        assertThat(unknownReply.statusCode()).isEqualTo(knownReply.statusCode());
        assertThat(URI.create(KeycloakPkce.location(unknownReply)).getPath())
                .isEqualTo(URI.create(KeycloakPkce.location(knownReply)).getPath());
        latestEmailTo(known); // o email da conta existente chegou: o do outro teria chegado também
        assertThat(emailsTo(unknown)).as("nenhum email para quem não tem conta").isZero();
    }

    @Test
    @DisplayName("cadastro: sem senha no formulário, entra só depois de confirmar o email e criar a senha")
    void signUpConfirmsEmailThenCreatesPassword() {
        String newUser = uniqueEmail();
        String verifier = KeycloakPkce.newVerifier();
        Browser browser = new Browser();

        HttpResponse<String> verifyStep = register(browser, verifier, newUser);
        assertThat(KeycloakPkce.location(verifyStep))
                .as("sem confirmar o email, o app não recebe o código")
                .doesNotStartWith(REDIRECT_URI)
                .contains("execution=VERIFY_EMAIL");
        browser.get(KeycloakPkce.location(verifyStep)); // tela "Confira seu email": o email sai aqui

        JsonNode email = latestEmailTo(newUser);
        // Vem de actionTokenGeneratedByUserLifespan.verify-email (o envio pelo console usa a validade do admin).
        assertThat(lifespanSeconds(email)).isEqualTo(Duration.ofHours(12).toSeconds());

        HttpResponse<String> confirmed = browser.get(verificationLink(email));
        assertThat(KeycloakPkce.location(confirmed)).contains("execution=UPDATE_PASSWORD");
        HttpResponse<String> passwordPage = browser.get(KeycloakPkce.location(confirmed));

        String action = formAction(passwordPage.body(), "kc-passwd-update-form");
        HttpResponse<String> weak = browser.post(action, Map.of("password-new", "curta", "password-confirm", "curta"));
        assertThat(KeycloakPkce.location(weak)).as("senha fraca é recusada").isEmpty();

        HttpResponse<String> done = browser.post(formAction(weak.body(), "kc-passwd-update-form"),
                Map.of("password-new", TEST_PASSWORD, "password-confirm", TEST_PASSWORD));
        String callback = KeycloakPkce.location(done);
        assertThat(callback).startsWith(REDIRECT_URI);

        JsonNode claims = exchange(callback, verifier);
        assertThat(claims.get("email").asString()).isEqualTo(newUser);
        assertThat(claims.get("email_verified").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("cadastro com o link aberto em outro navegador: cria a senha lá e entra normalmente pelo app")
    void signUpConfirmedInAnotherBrowser() {
        String newUser = uniqueEmail();
        Browser app = new Browser();
        HttpResponse<String> verifyStep = register(app, KeycloakPkce.newVerifier(), newUser);
        app.get(KeycloakPkce.location(verifyStep));

        Browser other = new Browser();
        HttpResponse<String> confirmPage = other.get(verificationLink(latestEmailTo(newUser)));
        HttpResponse<String> confirmed = other.get(href(confirmPage.body(), "login-actions/action-token"));
        assertThat(KeycloakPkce.location(confirmed)).contains("execution=UPDATE_PASSWORD");
        HttpResponse<String> passwordPage = other.get(KeycloakPkce.location(confirmed));
        HttpResponse<String> done = other.post(formAction(passwordPage.body(), "kc-passwd-update-form"),
                Map.of("password-new", TEST_PASSWORD, "password-confirm", TEST_PASSWORD));
        assertThat(KeycloakPkce.location(done)).as("fora do app não há para onde voltar").doesNotStartWith(REDIRECT_URI);

        JsonNode claims = KeycloakPkce.claims(new KeycloakPkce(KEYCLOAK.getAuthServerUrl()).accessToken(newUser));
        assertThat(claims.get("email_verified").asBoolean()).isTrue();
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

    /** Abre o cadastro ({@code prompt=create}) e envia nome e email; devolve a resposta do envio. */
    private static HttpResponse<String> register(Browser browser, String verifier, String email) {
        HttpResponse<String> page = browser.get(authorizeUrl(KeycloakPkce.challenge(verifier), true));
        String form = formAction(page.body(), "kc-register-form");
        assertThat(inputNames(page.body(), "kc-register-form"))
                .as("com verificação de email, a senha é criada depois")
                .doesNotContain("password");
        HttpResponse<String> submitted = browser.post(form, Map.of(
                "email", email, "firstName", "Pessoa", "lastName", "Teste"));
        assertThat(submitted.statusCode()).as("cadastro aceito").isEqualTo(302);
        return submitted;
    }

    /** Abre o login, toca em "Esqueci minha senha" e envia o email; devolve a resposta do envio. */
    private static HttpResponse<String> requestReset(Browser browser, String challenge, String email) {
        HttpResponse<String> login = browser.get(authorizeUrl(challenge, false));
        HttpResponse<String> resetPage = browser.get(href(login.body(), "login-actions/reset-credentials"));
        return browser.post(formAction(resetPage.body(), "kc-reset-password-form"), Map.of("username", email));
    }

    /** Segue os redirecionamentos internos do Keycloak até a página com o formulário. */
    private static HttpResponse<String> followToForm(Browser browser, String url, String formId) {
        HttpResponse<String> page = browser.get(url);
        for (int hops = 0; hops < 5 && page.statusCode() == 302; hops++) {
            page = browser.get(KeycloakPkce.location(page));
        }
        assertThat(page.body()).as("formulário " + formId).contains("id=\"" + formId + "\"");
        return page;
    }

    /** Usuário novo com email confirmado e senha {@link KeycloakPkce#TEST_PASSWORD}. */
    private static String createUser() {
        String email = uniqueEmail();
        String body = """
                {"username":"%s","email":"%s","firstName":"Pessoa","lastName":"Teste","enabled":true,
                 "emailVerified":true,"credentials":[{"type":"password","value":"%s","temporary":false}]}"""
                .formatted(email, email, TEST_PASSWORD);
        HttpResponse<String> created = send(HttpRequest.newBuilder(admin("/users"))
                .header("Authorization", "Bearer " + adminToken())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
        assertThat(created.statusCode()).isEqualTo(201);
        return email;
    }

    private static long emailsTo(String address) {
        JsonNode messages = KeycloakPkce.json(send(HttpRequest.newBuilder(mailpit("/api/v1/messages")).GET().build()).body())
                .get("messages");
        return messages.valueStream()
                .filter(message -> message.get("To").valueStream().anyMatch(to -> address.equals(to.get("Address").asString())))
                .count();
    }

    private static JsonNode exchange(String callback, String verifier) {
        String code = Pattern.compile("[?&]code=([^&]+)").matcher(callback).results()
                .map(match -> URLDecoder.decode(match.group(1), StandardCharsets.UTF_8))
                .findFirst().orElseThrow();
        HttpResponse<String> tokens = new KeycloakPkce(KEYCLOAK.getAuthServerUrl()).token(Map.of(
                "grant_type", "authorization_code", "code", code, "redirect_uri", REDIRECT_URI, "code_verifier", verifier));
        assertThat(tokens.statusCode()).isEqualTo(200);
        return KeycloakPkce.claims(KeycloakPkce.json(tokens.body()).get("access_token").asString());
    }

    private static String authorizeUrl(String challenge, boolean signUp) {
        Map<String, String> params = new LinkedHashMap<>(Map.of(
                "client_id", CLIENT_ID, "redirect_uri", REDIRECT_URI, "response_type", "code", "scope", "openid",
                "state", "s", "code_challenge", challenge, "code_challenge_method", "S256"));
        if (signUp) {
            params.put("prompt", "create");
        }
        return KEYCLOAK.getAuthServerUrl() + "/realms/bruzfin/protocol/openid-connect/auth?" + form(params);
    }

    private static String uniqueEmail() {
        return "cadastro-" + System.nanoTime() + "@bruzfin.test";
    }

    private static String verificationLink(JsonNode email) {
        Matcher matcher = ACTION_TOKEN_LINK.matcher(email.get("Text").asString());
        assertThat(matcher.find()).as("link com action token no email").isTrue();
        return matcher.group();
    }

    /** Validade do action token do link ({@code exp - iat}), em segundos. */
    private static long lifespanSeconds(JsonNode email) {
        Matcher matcher = ACTION_TOKEN_LINK.matcher(email.get("Text").asString());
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
        HttpResponse<String> response = send(HttpRequest.newBuilder(
                        URI.create(KEYCLOAK.getAuthServerUrl() + "/realms/master/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("grant_type", "password", "client_id", "admin-cli",
                        "username", KEYCLOAK.getAdminUsername(), "password", KEYCLOAK.getAdminPassword()))))
                .build());
        return KeycloakPkce.json(response.body()).get("access_token").asString();
    }

    private static URI admin(String path) {
        return URI.create(KEYCLOAK.getAuthServerUrl() + "/admin/realms/bruzfin" + path);
    }

    private static URI mailpit(String path) {
        return URI.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025) + path);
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

    private static List<String> inputNames(String html, String formId) {
        String form = html.substring(html.indexOf("id=\"" + formId + "\""));
        form = form.substring(0, form.indexOf("</form>"));
        return Pattern.compile("<input[^>]*name=\"([^\"]+)\"").matcher(form).results().map(m -> m.group(1)).toList();
    }

    private static String form(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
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

    /**
     * Um navegador: guarda os cookies entre as páginas. Os cookies do Keycloak 26 são {@code Secure} e o
     * java.net não os reenvia por HTTP, então são repassados à mão (como o navegador faz em localhost).
     */
    private static final class Browser {

        private final Map<String, String> cookies = new LinkedHashMap<>();

        HttpResponse<String> get(String url) {
            return remember(send(request(url).GET().build()));
        }

        HttpResponse<String> post(String url, Map<String, String> fields) {
            return remember(send(request(url)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(fields)))
                    .build()));
        }

        private HttpRequest.Builder request(String url) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(KEYCLOAK.getAuthServerUrl()).resolve(url));
            if (!cookies.isEmpty()) {
                builder.header("Cookie", cookies.entrySet().stream()
                        .map(e -> e.getKey() + "=" + e.getValue())
                        .collect(Collectors.joining("; ")));
            }
            return builder;
        }

        private HttpResponse<String> remember(HttpResponse<String> response) {
            response.headers().allValues("Set-Cookie").forEach(header -> {
                String[] pair = header.split(";", 2)[0].split("=", 2);
                if (pair.length == 2 && !pair[1].isEmpty()) {
                    cookies.put(pair[0], pair[1]);
                } else {
                    cookies.remove(pair[0]);
                }
            });
            return response;
        }
    }
}
