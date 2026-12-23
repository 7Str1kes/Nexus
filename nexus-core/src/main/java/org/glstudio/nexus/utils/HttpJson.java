package org.glstudio.nexus.utils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Calls a JSON web API with {@link java.net.http.HttpClient}: a timeout, headers such as
 * {@code Authorization}, a JSON body and a JSON answer. The futures complete on the HTTP client's
 * threads; hop to the main thread with {@code Tasks.hop} before touching Bukkit, and end chains with
 * {@code Futures.log} so a failure reaches the console.
 *
 * <pre>{@code
 * HttpJson.post(url, body, Map.of("Authorization", "Bearer " + key), Duration.ofSeconds(5))
 *         .thenApply(response -> response.ok() ? response.object() : null);
 * }</pre>
 */
public final class HttpJson {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static volatile HttpClient client;

    private HttpJson() {
    }

    /**
     * An answer: its status and its body.
     *
     * @param status the HTTP status
     * @param text   the body as text, empty if there was none
     * @param body   the body as JSON, or {@code null} if it is empty or not JSON
     */
    public record Response(int status, String text, @Nullable JsonElement body) {

        /**
         * Returns whether the status is 2xx.
         *
         * @return {@code true} for a success
         */
        public boolean ok() {
            return status >= 200 && status < 300;
        }

        /**
         * Returns the body as a JSON object.
         *
         * @return the object, or an empty one if the body is not an object
         */
        public JsonObject object() {
            return body != null && body.isJsonObject() ? body.getAsJsonObject() : new JsonObject();
        }
    }

    /**
     * Sends a {@code GET}.
     *
     * @param url     the address
     * @param headers extra headers, such as {@code Authorization}
     * @param timeout how long to wait for the answer
     * @return the answer; fails on a network error or timeout, not on an error status
     */
    public static CompletableFuture<Response> get(String url, Map<String, String> headers, Duration timeout) {
        return send("GET", url, null, headers, timeout);
    }

    /**
     * Sends a {@code POST} with a JSON body.
     *
     * @param url     the address
     * @param body    the body, sent with {@code Content-Type: application/json}
     * @param headers extra headers, such as {@code Authorization}
     * @param timeout how long to wait for the answer
     * @return the answer; fails on a network error or timeout, not on an error status
     */
    public static CompletableFuture<Response> post(String url, JsonElement body, Map<String, String> headers, Duration timeout) {
        return send("POST", url, body, headers, timeout);
    }

    /**
     * Sends a request with any method.
     *
     * @param method  the method, such as {@code PUT} or {@code DELETE}
     * @param url     the address
     * @param body    the JSON body, or {@code null} for none
     * @param headers extra headers, such as {@code Authorization}
     * @param timeout how long to wait for the answer
     * @return the answer; fails on a network error, a timeout or an invalid URL, not on an error status
     */
    public static CompletableFuture<Response> send(String method, String url, @Nullable JsonElement body,
                                                   Map<String, String> headers, Duration timeout) {
        Objects.requireNonNull(method, "method");
        HttpRequest.Builder request;
        try {
            request = HttpRequest.newBuilder(URI.create(url)).timeout(timeout).header("Accept", "application/json");
        } catch (IllegalArgumentException | NullPointerException e) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Invalid URL: " + url, e));
        }
        headers.forEach(request::header);
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return client().sendAsync(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> new Response(response.statusCode(), response.body() == null ? "" : response.body(),
                        parse(response.body())));
    }

    /**
     * Reads JSON leniently.
     *
     * @param text the text, may be {@code null}
     * @return the JSON, or {@code null} if it is empty or not JSON
     */
    public static @Nullable JsonElement parse(@Nullable String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return JsonParser.parseString(text);
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static HttpClient client() {
        HttpClient current = client;
        if (current != null) return current;
        synchronized (HttpJson.class) {
            if (client == null) {
                client = HttpClient.newBuilder()
                        .connectTimeout(CONNECT_TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
            }
            return client;
        }
    }
}
