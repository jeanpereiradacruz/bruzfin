package com.bruzfin.api.realm;

import static com.bruzfin.api.support.KeycloakBrowser.form;
import static com.bruzfin.api.support.KeycloakBrowser.formAction;
import static com.bruzfin.api.support.KeycloakBrowser.href;
import static com.bruzfin.api.support.KeycloakBrowser.location;
import static com.bruzfin.api.support.KeycloakPkce.CLIENT_ID;
import static com.bruzfin.api.support.KeycloakPkce.REDIRECT_URI;
import static com.bruzfin.api.support.KeycloakPkce.TEST_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;

import com.bruzfin.api.support.KeycloakBrowser;
import com.bruzfin.api.support.KeycloakPkce;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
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
 * "Continuar com Google" no realm {@code bruzfin} (KAN-27).
 * <ul>
 *   <li>O provedor {@code google} do realm: ligado e com credenciais só pelas variáveis de ambiente, escopos
 *       {@code openid email profile}, email confiável e o fluxo "first broker login".</li>
 *   <li>O comportamento do primeiro acesso não dá para testar contra o Google de verdade. Um segundo realm
 *       ({@code google-falso}) faz o papel do Google, ligado ao {@code bruzfin} como provedor OIDC com as
 *       mesmas opções do {@code google} (lidas do realm importado): conta nova criada sozinha, e conta
 *       existente só é vinculada depois que a pessoa prova que é dona dela.</li>
 * </ul>
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Continuar com Google no realm bruzfin")
class KeycloakGoogleIT {

    private static final String GOOGLE_CLIENT_ID = "id-de-teste.apps.googleusercontent.com";
    private static final String FAKE_GOOGLE = "google-falso";
    private static final String FAKE_GOOGLE_SECRET = "segredo-de-teste";
    private static final Duration EMAIL_WAIT = Duration.ofSeconds(15);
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
            .withEnv("BRUZFIN_GOOGLE_ENABLED", "true")
            .withEnv("BRUZFIN_GOOGLE_CLIENT_ID", GOOGLE_CLIENT_ID)
            .withEnv("BRUZFIN_GOOGLE_CLIENT_SECRET", "segredo-do-google-de-teste")
            .withRealmImportFiles("/keycloak/bruzfin-realm.json", "/keycloak/dev/bruzfin-users-0.json")
            .dependsOn(MAILPIT);

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @BeforeAll
    static void fakeGoogle() {
        String token = adminToken();
        created(send(admin(token, "/admin/realms", """
                {"realm":"%s","enabled":true,"sslRequired":"none"}""".formatted(FAKE_GOOGLE))));
        created(send(admin(token, "/admin/realms/" + FAKE_GOOGLE + "/clients", """
                {"clientId":"bruzfin-broker","secret":"%s","publicClient":false,"standardFlowEnabled":true,
                 "directAccessGrantsEnabled":false,"redirectUris":["*"]}""".formatted(FAKE_GOOGLE_SECRET))));

        // Mesmas opções do provedor google do realm: o que muda é só para onde o navegador vai.
        JsonNode google = googleProvider(token);
        String fakeRealm = "/realms/" + FAKE_GOOGLE + "/protocol/openid-connect";
        created(send(admin(token, "/admin/realms/bruzfin/identity-provider/instances", """
                {"alias":"%s","providerId":"oidc","enabled":true,"trustEmail":%s,"firstBrokerLoginFlowAlias":"%s",
                 "config":{"clientId":"bruzfin-broker","clientSecret":"%s","clientAuthMethod":"client_secret_post",
                  "authorizationUrl":"%s","tokenUrl":"http://localhost:8080%s/token","defaultScope":"%s",
                  "syncMode":"%s","validateSignature":"false"}}""".formatted(
                FAKE_GOOGLE, google.get("trustEmail").asBoolean(), google.get("firstBrokerLoginFlowAlias").asString(),
                FAKE_GOOGLE_SECRET, KEYCLOAK.getAuthServerUrl() + fakeRealm + "/auth", fakeRealm,
                google.get("config").get("defaultScope").asString(), google.get("config").get("syncMode").asString()))));
    }

    @BeforeEach
    void emptyMailbox() {
        send(HttpRequest.newBuilder(mailpit("/api/v1/messages")).DELETE().build());
    }

    @Test
    @DisplayName("provedor google: ligado pelo ambiente, só openid/email/profile, email confiável e first broker login")
    void googleProviderComesFromTheEnvironment() {
        JsonNode google = googleProvider(adminToken());

        assertThat(google.get("providerId").asString()).isEqualTo("google");
        assertThat(google.get("enabled").asBoolean()).isTrue();
        assertThat(google.get("trustEmail").asBoolean()).isTrue();
        assertThat(google.get("storeToken").asBoolean()).as("o token do Google não é guardado").isFalse();
        assertThat(google.get("firstBrokerLoginFlowAlias").asString()).isEqualTo("first broker login");
        assertThat(google.get("config").get("clientId").asString()).isEqualTo(GOOGLE_CLIENT_ID);
        assertThat(google.get("config").get("defaultScope").asString()).isEqualTo("openid email profile");
    }

    @Test
    @DisplayName("login e cadastro mostram o Google, que vai para o Google com o client id e o broker do Keycloak")
    void loginAndSignUpOfferGoogle() {
        KeycloakBrowser browser = browser();
        HttpResponse<String> login = browser.get(authorizeUrl(KeycloakPkce.newVerifier(), Map.of()));

        String toGoogle = location(browser.get(href(login.body(), "/broker/google/login")));
        assertThat(toGoogle).startsWith("https://accounts.google.com/");
        Map<String, String> query = query(toGoogle);
        assertThat(query.get("client_id")).isEqualTo(GOOGLE_CLIENT_ID);
        assertThat(query.get("scope")).isEqualTo("openid email profile");
        assertThat(query.get("redirect_uri")).endsWith("/realms/bruzfin/broker/google/endpoint");
        assertThat(query.get("prompt")).as("deixa escolher a conta Google").isEqualTo("select_account");
    }

    @Test
    @DisplayName("Google a partir do cadastro: o prompt=create do app não chega ao Google, que o recusa")
    void signUpDoesNotForwardPromptCreateToGoogle() {
        KeycloakBrowser browser = browser();
        HttpResponse<String> signUp = browser.get(authorizeUrl(KeycloakPkce.newVerifier(), Map.of("prompt", "create")));
        // O tema padrão do container não desenha o botão no cadastro (o tema BruzFin desenha). O link do
        // botão é o broker com os mesmos parâmetros da sessão que o formulário de cadastro carrega.
        String session = formAction(signUp.body(), "kc-register-form").replaceAll("^[^?]*\\?", "");
        String toGoogle = location(browser.get("/realms/bruzfin/broker/google/login?" + session));

        assertThat(toGoogle).startsWith("https://accounts.google.com/");
        assertThat(query(toGoogle).get("prompt")).isEqualTo("select_account");
    }

    @Test
    @DisplayName("primeiro acesso com Google cria a conta com email confirmado e entra no app, sem senha")
    void firstGoogleLoginCreatesTheAccount() {
        String email = uniqueEmail();
        fakeGoogleUser(email);
        String verifier = KeycloakPkce.newVerifier();
        KeycloakBrowser browser = browser();

        HttpResponse<String> googleLogin = startWithFakeGoogle(browser, verifier);
        HttpResponse<String> back = browser.follow(browser.post(formAction(googleLogin.body(), "kc-form-login"),
                Map.of("username", email, "password", TEST_PASSWORD)));

        assertThat(location(back)).as("volta direto para o app").startsWith(REDIRECT_URI);
        JsonNode claims = exchange(location(back), verifier);
        assertThat(claims.get("email").asString()).isEqualTo(email);
        assertThat(claims.get("email_verified").asBoolean()).isTrue();

        JsonNode user = bruzfinUser(email);
        JsonNode credentials = KeycloakPkce.json(send(HttpRequest.newBuilder(
                        URI.create(KEYCLOAK.getAuthServerUrl() + "/admin/realms/bruzfin/users/" + user.get("id").asString()
                                + "/credentials"))
                .header("Authorization", "Bearer " + adminToken()).GET().build()).body());
        assertThat(credentials.size()).as("conta criada pelo Google não tem senha").isZero();
    }

    @Test
    @DisplayName("Google com email de conta existente: pede confirmação e vincula depois do link no email")
    void existingAccountIsLinkedThroughTheEmailLink() {
        String email = uniqueEmail();
        String verifier = KeycloakPkce.newVerifier();
        KeycloakBrowser browser = browser();
        HttpResponse<String> verify = confirmLinkWithExistingAccount(browser, verifier, email);

        String link = actionTokenLink(latestEmailTo(email));
        JsonNode token = KeycloakPkce.claims(link.replaceAll(".*[?&]key=([^&]+).*", "$1"));
        assertThat(token.get("exp").asLong() - token.get("iat").asLong()).as("link vale 30 minutos")
                .isEqualTo(Duration.ofMinutes(30).toSeconds());

        HttpResponse<String> linked = browser.follow(browser.get(link));

        assertThat(location(linked)).as("depois do link, volta para o app").startsWith(REDIRECT_URI);
        assertThat(exchange(location(linked), verifier).get("email").asString()).isEqualTo(email);
        assertThat(linkedProviders(email)).containsExactly(FAKE_GOOGLE);
        assertThat(verify.body()).as("a tela oferece entrar com a senha").contains("kc-select-try-another-way-form");
    }

    @Test
    @DisplayName("Google com email de conta existente: também vincula entrando com a senha da conta")
    void existingAccountIsLinkedThroughThePassword() {
        String email = uniqueEmail();
        String verifier = KeycloakPkce.newVerifier();
        KeycloakBrowser browser = browser();
        HttpResponse<String> verify = confirmLinkWithExistingAccount(browser, verifier, email);

        HttpResponse<String> options = browser.follow(browser.post(
                formAction(verify.body(), "kc-select-try-another-way-form"), Map.of("tryAnotherWay", "on")));
        HttpResponse<String> passwordPage = options.body().contains("id=\"kc-form-login\"")
                ? options
                : browser.follow(browser.post(formAction(options.body(), "kc-select-credential-form"),
                        Map.of("authenticationExecution", passwordExecution(options.body()))));

        HttpResponse<String> wrong = browser.post(formAction(passwordPage.body(), "kc-form-login"),
                Map.of("username", email, "password", "senha-errada-1"));
        assertThat(location(wrong)).as("senha errada não vincula").isEmpty();
        assertThat(linkedProviders(email)).isEmpty();

        HttpResponse<String> linked = browser.follow(browser.post(formAction(wrong.body(), "kc-form-login"),
                Map.of("username", email, "password", TEST_PASSWORD)));
        assertThat(location(linked)).startsWith(REDIRECT_URI);
        assertThat(exchange(location(linked), verifier).get("email").asString()).isEqualTo(email);
        assertThat(linkedProviders(email)).containsExactly(FAKE_GOOGLE);
    }

    /**
     * Pessoa com conta BruzFin (email e senha) entra pelo "Google" com o mesmo email: o Keycloak mostra
     * "essa conta já existe", ela escolhe vincular e cai na verificação, que manda o link por email.
     */
    private static HttpResponse<String> confirmLinkWithExistingAccount(KeycloakBrowser browser, String verifier,
            String email) {
        bruzfinUserWithPassword(email);
        fakeGoogleUser(email);
        HttpResponse<String> googleLogin = startWithFakeGoogle(browser, verifier);
        HttpResponse<String> confirm = browser.follow(browser.post(formAction(googleLogin.body(), "kc-form-login"),
                Map.of("username", email, "password", TEST_PASSWORD)));
        assertThat(location(confirm)).as("não entra sem confirmar").isEmpty();
        assertThat(confirm.body()).contains("login-idp-link-confirm.ftl");
        assertThat(linkedProviders(email)).isEmpty();

        HttpResponse<String> verify = browser.follow(browser.post(formAction(confirm.body(), "kc-register-form"),
                Map.of("submitAction", "linkAccount")));
        assertThat(location(verify)).as("ainda não entra: falta provar que a conta é dela").isEmpty();
        assertThat(linkedProviders(email)).isEmpty();
        return verify;
    }

    /** Na tela "tente outra forma" (um formulário por método), o id da execução do login com senha. */
    private static String passwordExecution(String html) {
        for (String option : html.split("<form id=\"kc-select-credential-form\"")) {
            Matcher execution = Pattern.compile("name=\"authenticationExecution\" value=\"([^\"]+)\"").matcher(option);
            if (execution.find() && option.toLowerCase(Locale.ROOT).contains("senha")) {
                return execution.group(1);
            }
        }
        throw new AssertionError("opção de senha em 'tente outra forma'");
    }

    private static List<String> linkedProviders(String email) {
        JsonNode links = KeycloakPkce.json(send(HttpRequest.newBuilder(URI.create(KEYCLOAK.getAuthServerUrl()
                        + "/admin/realms/bruzfin/users/" + bruzfinUser(email).get("id").asString() + "/federated-identity"))
                .header("Authorization", "Bearer " + adminToken()).GET().build()).body());
        return links.valueStream().map(link -> link.get("identityProvider").asString()).toList();
    }

    private static JsonNode latestEmailTo(String address) {
        long deadline = System.nanoTime() + EMAIL_WAIT.toNanos();
        while (System.nanoTime() < deadline) {
            JsonNode messages = KeycloakPkce.json(send(HttpRequest.newBuilder(mailpit("/api/v1/messages")).GET().build())
                    .body()).get("messages");
            for (JsonNode message : messages) {
                if (message.get("To").valueStream().anyMatch(to -> address.equals(to.get("Address").asString()))) {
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

    private static String actionTokenLink(JsonNode email) {
        Matcher matcher = Pattern.compile("https?://\\S+/login-actions/action-token\\?\\S+").matcher(email.get("Text").asString());
        assertThat(matcher.find()).as("link com action token no email").isTrue();
        return matcher.group();
    }

    /** Abre o login do app, toca no provedor falso e devolve a página de login dele. */
    private static HttpResponse<String> startWithFakeGoogle(KeycloakBrowser browser, String verifier) {
        HttpResponse<String> login = browser.get(authorizeUrl(verifier, Map.of()));
        HttpResponse<String> google = browser.follow(browser.get(href(login.body(), "/broker/" + FAKE_GOOGLE + "/login")));
        assertThat(google.body()).contains("id=\"kc-form-login\"");
        return google;
    }

    private static void fakeGoogleUser(String email) {
        createUser(FAKE_GOOGLE, email, "Pessoa", "Google");
    }

    private static void bruzfinUserWithPassword(String email) {
        createUser("bruzfin", email, "Pessoa", "Senha");
    }

    private static void createUser(String realm, String email, String firstName, String lastName) {
        created(send(admin(adminToken(), "/admin/realms/" + realm + "/users", """
                {"username":"%s","email":"%s","firstName":"%s","lastName":"%s","enabled":true,"emailVerified":true,
                 "credentials":[{"type":"password","value":"%s","temporary":false}]}"""
                .formatted(email, email, firstName, lastName, TEST_PASSWORD))));
    }

    private static JsonNode bruzfinUser(String email) {
        JsonNode users = KeycloakPkce.json(send(HttpRequest.newBuilder(URI.create(KEYCLOAK.getAuthServerUrl()
                        + "/admin/realms/bruzfin/users?exact=true&email=" + email))
                .header("Authorization", "Bearer " + adminToken()).GET().build()).body());
        assertThat(users.size()).isEqualTo(1);
        return users.get(0);
    }

    private static JsonNode googleProvider(String token) {
        return KeycloakPkce.json(send(HttpRequest.newBuilder(URI.create(KEYCLOAK.getAuthServerUrl()
                        + "/admin/realms/bruzfin/identity-provider/instances/google"))
                .header("Authorization", "Bearer " + token).GET().build()).body());
    }

    private static JsonNode exchange(String callback, String verifier) {
        HttpResponse<String> tokens = new KeycloakPkce(KEYCLOAK.getAuthServerUrl()).token(Map.of(
                "grant_type", "authorization_code", "code", query(callback).get("code"), "redirect_uri", REDIRECT_URI,
                "code_verifier", verifier));
        assertThat(tokens.statusCode()).isEqualTo(200);
        return KeycloakPkce.claims(KeycloakPkce.json(tokens.body()).get("access_token").asString());
    }

    private static String authorizeUrl(String verifier, Map<String, String> extra) {
        Map<String, String> params = new LinkedHashMap<>(Map.of(
                "client_id", CLIENT_ID, "redirect_uri", REDIRECT_URI, "response_type", "code", "scope", "openid",
                "state", "s", "code_challenge", KeycloakPkce.challenge(verifier), "code_challenge_method", "S256"));
        params.putAll(extra);
        return KEYCLOAK.getAuthServerUrl() + "/realms/bruzfin/protocol/openid-connect/auth?" + form(params);
    }

    private static Map<String, String> query(String url) {
        Map<String, String> params = new LinkedHashMap<>();
        Matcher matcher = Pattern.compile("[?&]([^=&]+)=([^&]*)").matcher(url);
        while (matcher.find()) {
            params.put(matcher.group(1), URLDecoder.decode(matcher.group(2), StandardCharsets.UTF_8));
        }
        return params;
    }

    private static String uniqueEmail() {
        return "google-" + System.nanoTime() + "@bruzfin.test";
    }

    private static KeycloakBrowser browser() {
        return new KeycloakBrowser(KEYCLOAK.getAuthServerUrl());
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

    private static HttpRequest admin(String token, String path, String json) {
        return HttpRequest.newBuilder(URI.create(KEYCLOAK.getAuthServerUrl() + path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
    }

    private static void created(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    private static URI mailpit(String path) {
        return URI.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025) + path);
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
