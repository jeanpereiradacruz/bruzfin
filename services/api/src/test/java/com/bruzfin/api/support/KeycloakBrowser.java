package com.bruzfin.api.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Um navegador mínimo para percorrer as páginas do Keycloak nos testes de integração: segue nada sozinho
 * (cada redirecionamento é conferido pelo teste) e guarda os cookies entre as páginas, respeitando o
 * {@code Path} de cada um (cada realm tem os seus). Os cookies do Keycloak 26 são {@code Secure} e o
 * java.net não os reenvia por HTTP, então eles são repassados à mão, como o navegador faz em localhost.
 */
public final class KeycloakBrowser {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private record Cookie(String name, String path, String value) {}

    private final URI base;
    private final List<Cookie> cookies = new ArrayList<>();

    /** {@code baseUrl}: endereço do Keycloak, usado para resolver links relativos. */
    public KeycloakBrowser(String baseUrl) {
        this.base = URI.create(baseUrl);
    }

    public HttpResponse<String> get(String url) {
        URI uri = base.resolve(url);
        return remember(send(request(uri).GET().build()));
    }

    public HttpResponse<String> post(String url, Map<String, String> fields) {
        URI uri = base.resolve(url);
        return remember(send(request(uri)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields)))
                .build()));
    }

    /** Segue os redirecionamentos HTTP (3xx) até uma página ou até um redirect para o app ({@code bruzfin://}). */
    public HttpResponse<String> follow(HttpResponse<String> response) {
        HttpResponse<String> page = response;
        for (int hops = 0; hops < 10 && page.statusCode() / 100 == 3 && location(page).startsWith("http"); hops++) {
            page = get(location(page));
        }
        return page;
    }

    public static String location(HttpResponse<?> response) {
        return response.headers().firstValue("Location").orElse("");
    }

    /** {@code action} do formulário com o id informado (falha o teste se não houver). */
    public static String formAction(String html, String formId) {
        Matcher matcher = Pattern.compile("<form[^>]*id=\"" + formId + "\"[^>]*action=\"([^\"]+)\"").matcher(html);
        assertThat(matcher.find()).as("formulário " + formId).isTrue();
        return matcher.group(1).replace("&amp;", "&");
    }

    /** Primeiro link da página cujo {@code href} contém o trecho (falha o teste se não houver). */
    public static String href(String html, String contains) {
        Matcher matcher = Pattern.compile("href=\"([^\"]*" + Pattern.quote(contains) + "[^\"]*)\"").matcher(html);
        assertThat(matcher.find()).as("link " + contains + " na página").isTrue();
        return matcher.group(1).replace("&amp;", "&");
    }

    /** Nomes dos campos do formulário com o id informado. */
    public static List<String> inputNames(String html, String formId) {
        String form = html.substring(html.indexOf("id=\"" + formId + "\""));
        form = form.substring(0, form.indexOf("</form>"));
        return Pattern.compile("<input[^>]*name=\"([^\"]+)\"").matcher(form).results().map(m -> m.group(1)).toList();
    }

    public static String form(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private HttpRequest.Builder request(URI uri) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri);
        String path = uri.getPath() == null || uri.getPath().isEmpty() ? "/" : uri.getPath();
        String header = cookies.stream()
                .filter(cookie -> path.startsWith(cookie.path()))
                .map(cookie -> cookie.name() + "=" + cookie.value())
                .collect(Collectors.joining("; "));
        if (!header.isEmpty()) {
            builder.header("Cookie", header);
        }
        return builder;
    }

    private HttpResponse<String> remember(HttpResponse<String> response) {
        String requestPath = response.uri().getPath();
        response.headers().allValues("Set-Cookie").forEach(header -> {
            String[] parts = header.split(";");
            String[] pair = parts[0].trim().split("=", 2);
            String path = defaultPath(requestPath);
            for (int i = 1; i < parts.length; i++) {
                String[] attribute = parts[i].trim().split("=", 2);
                if (attribute[0].equalsIgnoreCase("Path") && attribute.length == 2 && !attribute[1].isEmpty()) {
                    path = attribute[1];
                }
            }
            String cookiePath = path;
            cookies.removeIf(cookie -> cookie.name().equals(pair[0]) && cookie.path().equals(cookiePath));
            if (pair.length == 2 && !pair[1].isEmpty()) {
                cookies.add(new Cookie(pair[0], cookiePath, pair[1]));
            }
        });
        return response;
    }

    /** Path padrão de um cookie sem atributo {@code Path} (RFC 6265, 5.1.4). */
    private static String defaultPath(String requestPath) {
        if (requestPath == null || !requestPath.startsWith("/") || requestPath.lastIndexOf('/') == 0) {
            return "/";
        }
        return requestPath.substring(0, requestPath.lastIndexOf('/'));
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
