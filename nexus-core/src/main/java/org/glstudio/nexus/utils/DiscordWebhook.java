package org.glstudio.nexus.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.configuration.ConfigurationSection;
import org.glstudio.nexus.modules.menu.placeholder.Placeholders;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * A Discord webhook message as config files describe it: plain content, an optional embed and which
 * mentions may ping. Every text takes {@code {token}} and {@code %token%} placeholders; the values are
 * put in the JSON as they are, so they can never break it, and texts longer than Discord accepts are
 * cut.
 *
 * <pre>
 * url: "https://discord.com/api/webhooks/..."   # empty turns it off
 * username: "Server"                             # optional: overrides the webhook's name
 * avatar-url: ""                                 # optional: overrides the webhook's picture
 * content: "&lt;@&amp;123456789&gt; look at this"         # optional; a list is joined with new lines
 * allowed-mentions: [users, roles]               # which mentions ping: users, roles, everyone
 * embed:
 *   title: "Title"
 *   url: ""                                      # makes the title a link
 *   description: "**{player}** did something"    # a list is joined with new lines
 *   color: "#E74C3C"                             # #RRGGBB or a colour name
 *   author: { name: "{player}", url: "", icon-url: "https://mc-heads.net/avatar/{player}" }
 *   thumbnail: "https://..."
 *   image: ""
 *   fields:
 *     - { name: "World", value: "{world}", inline: true }
 *   footer: { text: "{server}", icon-url: "" }
 *   timestamp: true                              # shows when it was sent
 * </pre>
 *
 * @param url             where it is sent; empty when off
 * @param username        the name it is sent with, empty for the webhook's own
 * @param avatarUrl       the picture it is sent with, empty for the webhook's own
 * @param content         the plain text, may be empty
 * @param embed           the embed, or {@code null} for none
 * @param allowedMentions the kinds of mention that ping: {@code users}, {@code roles}, {@code everyone}
 */
public record DiscordWebhook(String url, String username, String avatarUrl, String content, @Nullable Embed embed,
                             Set<String> allowedMentions) {

    /** A webhook that sends nothing. */
    public static final DiscordWebhook DISABLED = new DiscordWebhook("", "", "", "", null, Set.of());

    /** The mentions that ping when a config leaves {@code allowed-mentions} out. */
    public static final Set<String> DEFAULT_MENTIONS = Set.of("users", "roles");

    private static final Set<String> MENTION_KINDS = Set.of("users", "roles", "everyone");
    private static final int MAX_CONTENT = 2000;
    private static final int MAX_USERNAME = 80;
    private static final int MAX_TITLE = 256;
    private static final int MAX_DESCRIPTION = 4096;
    private static final int MAX_FIELDS = 25;
    private static final int MAX_FIELD_NAME = 256;
    private static final int MAX_FIELD_VALUE = 1024;
    private static final int MAX_FOOTER = 2048;
    private static final int MAX_AUTHOR = 256;
    /** Discord rejects empty field names and values; a zero-width space shows as nothing. */
    private static final String BLANK = "​";
    private static final String MARKDOWN = "\\*_~`|>#[]";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static volatile HttpClient client;

    /**
     * Creates the webhook.
     */
    public DiscordWebhook {
        url = url == null ? "" : url.trim();
        username = username == null ? "" : username;
        avatarUrl = avatarUrl == null ? "" : avatarUrl;
        content = content == null ? "" : content;
        allowedMentions = Set.copyOf(allowedMentions);
    }

    /**
     * The embed of a webhook message. Empty texts are left out.
     *
     * @param title       the title
     * @param url         where the title links to
     * @param description the text under the title
     * @param color       the colour of the left bar as {@code 0xRRGGBB}, or {@code -1} for Discord's
     * @param authorName  the name shown above the title
     * @param authorUrl   where the author's name links to
     * @param authorIcon  the picture next to the author's name
     * @param thumbnail   the small picture at the top right
     * @param image       the big picture at the bottom
     * @param fields      the fields, at most 25
     * @param footer      the text at the bottom
     * @param footerIcon  the picture next to the footer
     * @param timestamp   whether the time it was sent is shown
     */
    public record Embed(String title, String url, String description, int color, String authorName, String authorUrl,
                        String authorIcon, String thumbnail, String image, List<Field> fields, String footer,
                        String footerIcon, boolean timestamp) {

        /**
         * Creates the embed.
         */
        public Embed {
            fields = fields.size() > MAX_FIELDS ? List.copyOf(fields.subList(0, MAX_FIELDS)) : List.copyOf(fields);
        }
    }

    /**
     * A field of an embed.
     *
     * @param name   its name, in bold
     * @param value  its text
     * @param inline whether it may share a row with the fields next to it
     */
    public record Field(String name, String value, boolean inline) {
    }

    /**
     * Reads a webhook section. Problems (a malformed URL, an unknown colour or mention kind) are added
     * to {@code problems}; a malformed URL turns the webhook off.
     *
     * @param section  the section, may be {@code null}
     * @param problems where problems are added, one line each
     * @return the webhook, {@link #DISABLED} for a missing section or an empty URL
     */
    public static DiscordWebhook read(@Nullable ConfigurationSection section, List<String> problems) {
        if (section == null) return DISABLED;
        String where = where(section);
        String url = section.getString("url", "").trim();
        if (url.isEmpty()) return DISABLED;
        if (!isWebUrl(url)) {
            problems.add(where + "url: not an http(s) address");
            return DISABLED;
        }
        Set<String> mentions = DEFAULT_MENTIONS;
        if (section.isSet("allowed-mentions")) {
            mentions = new LinkedHashSet<>();
            for (String kind : section.getStringList("allowed-mentions")) {
                String normal = kind.trim().toLowerCase(Locale.ROOT);
                if (MENTION_KINDS.contains(normal)) {
                    mentions.add(normal);
                } else {
                    problems.add(where + "allowed-mentions: unknown kind '" + kind + "' (users, roles or everyone)");
                }
            }
        }
        return new DiscordWebhook(url, section.getString("username", ""), section.getString("avatar-url", ""),
                text(section, "content"), readEmbed(section.getConfigurationSection("embed"), problems), mentions);
    }

    /**
     * Returns whether it sends anything.
     *
     * @return {@code true} when it has a URL
     */
    public boolean isEnabled() {
        return !url.isEmpty();
    }

    /**
     * Builds the JSON Discord receives, with the placeholders replaced.
     *
     * @param pairs alternating tokens and values, as {@link Placeholders#apply(String, Object...)} takes
     * @return the JSON, or empty when there is nothing to send (no content and an empty embed)
     */
    public Optional<String> payload(Object... pairs) {
        JsonObject body = new JsonObject();
        String text = cut(Placeholders.apply(content, pairs), MAX_CONTENT);
        if (!text.isBlank()) body.addProperty("content", text);
        putIfPresent(body, "username", cut(Placeholders.apply(username, pairs), MAX_USERNAME));
        putIfPresent(body, "avatar_url", Placeholders.apply(avatarUrl, pairs));
        if (embed != null) {
            JsonObject built = embed(embed, pairs);
            if (!built.isEmpty()) {
                JsonArray embeds = new JsonArray();
                embeds.add(built);
                body.add("embeds", embeds);
            }
        }
        if (!body.has("content") && !body.has("embeds")) return Optional.empty();

        JsonObject mentions = new JsonObject();
        JsonArray parse = new JsonArray();
        allowedMentions.stream().sorted().forEach(parse::add);
        mentions.add("parse", parse);
        body.add("allowed_mentions", mentions);
        return Optional.of(body.toString());
    }

    /**
     * Sends the message on {@code executor}. The placeholders are replaced on the calling thread.
     *
     * @param executor where the request runs, such as {@code NexusExecutors#io()}; never the main thread
     * @param pairs    alternating tokens and values, as {@link Placeholders#apply(String, Object...)} takes
     * @return a future that completes once Discord accepted it, at once when off or empty; failed with
     *         an {@link UncheckedIOException} saying what Discord answered when it refused it
     */
    public CompletableFuture<Void> send(Executor executor, Object... pairs) {
        if (!isEnabled()) return CompletableFuture.completedFuture(null);
        Optional<String> json = payload(pairs);
        if (json.isEmpty()) return CompletableFuture.completedFuture(null);
        return CompletableFuture.runAsync(() -> post(url, json.get()), executor);
    }

    /**
     * Escapes Discord markdown, so a value such as a player name shows as written inside bold or
     * italic text.
     *
     * @param text the text, may be {@code null}
     * @return the escaped text, empty for {@code null}
     */
    public static String escape(@Nullable String text) {
        if (text == null) return "";
        StringBuilder escaped = new StringBuilder(text.length() + 8);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (MARKDOWN.indexOf(c) >= 0) escaped.append('\\');
            escaped.append(c);
        }
        return escaped.toString();
    }

    private static @Nullable Embed readEmbed(@Nullable ConfigurationSection section, List<String> problems) {
        if (section == null) return null;
        String where = where(section);
        int color = -1;
        String rawColor = section.getString("color", "");
        if (!rawColor.isBlank()) {
            Optional<org.bukkit.Color> parsed = Colors.parse(rawColor);
            if (parsed.isPresent()) {
                color = parsed.get().asRGB();
            } else {
                problems.add(where + "color: unknown colour '" + rawColor + "'");
            }
        }
        List<Field> fields = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList("fields")) {
            Object name = raw.get("name");
            Object value = raw.get("value");
            fields.add(new Field(name == null ? "" : String.valueOf(name), value == null ? "" : joined(value),
                    Boolean.parseBoolean(String.valueOf(raw.get("inline")))));
        }
        if (fields.size() > MAX_FIELDS) {
            problems.add(where + "fields: Discord shows at most " + MAX_FIELDS + "; the rest are left out");
        }
        return new Embed(section.getString("title", ""), section.getString("url", ""), text(section, "description"),
                color, section.getString("author.name", ""), section.getString("author.url", ""),
                section.getString("author.icon-url", ""), section.getString("thumbnail", ""),
                section.getString("image", ""), fields, section.getString("footer.text", ""),
                section.getString("footer.icon-url", ""), section.getBoolean("timestamp", false));
    }

    private static JsonObject embed(Embed embed, Object[] pairs) {
        JsonObject json = new JsonObject();
        putIfPresent(json, "title", cut(Placeholders.apply(embed.title(), pairs), MAX_TITLE));
        putIfPresent(json, "url", Placeholders.apply(embed.url(), pairs));
        putIfPresent(json, "description", cut(Placeholders.apply(embed.description(), pairs), MAX_DESCRIPTION));
        String authorName = cut(Placeholders.apply(embed.authorName(), pairs), MAX_AUTHOR);
        if (!authorName.isBlank()) {
            JsonObject author = new JsonObject();
            author.addProperty("name", authorName);
            putIfPresent(author, "url", Placeholders.apply(embed.authorUrl(), pairs));
            putIfPresent(author, "icon_url", Placeholders.apply(embed.authorIcon(), pairs));
            json.add("author", author);
        }
        putImage(json, "thumbnail", Placeholders.apply(embed.thumbnail(), pairs));
        putImage(json, "image", Placeholders.apply(embed.image(), pairs));
        if (!embed.fields().isEmpty()) {
            JsonArray fields = new JsonArray();
            for (Field field : embed.fields()) {
                JsonObject built = new JsonObject();
                built.addProperty("name", orBlank(cut(Placeholders.apply(field.name(), pairs), MAX_FIELD_NAME)));
                built.addProperty("value", orBlank(cut(Placeholders.apply(field.value(), pairs), MAX_FIELD_VALUE)));
                if (field.inline()) built.addProperty("inline", true);
                fields.add(built);
            }
            json.add("fields", fields);
        }
        String footerText = cut(Placeholders.apply(embed.footer(), pairs), MAX_FOOTER);
        if (!footerText.isBlank()) {
            JsonObject footer = new JsonObject();
            footer.addProperty("text", footerText);
            putIfPresent(footer, "icon_url", Placeholders.apply(embed.footerIcon(), pairs));
            json.add("footer", footer);
        }
        // Colour and time alone are not something Discord can show, so they don't make an embed non-empty.
        if (json.isEmpty()) return json;
        if (embed.color() >= 0) json.addProperty("color", embed.color());
        if (embed.timestamp()) json.addProperty("timestamp", Instant.now().toString());
        return json;
    }

    private static void post(String url, String json) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = client().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not reach the Discord webhook", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UncheckedIOException("Interrupted while sending the Discord webhook", new IOException(e));
        }
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new UncheckedIOException(new IOException("Discord answered " + status + " to the webhook: "
                    + cut(response.body(), 300)));
        }
    }

    private static HttpClient client() {
        HttpClient current = client;
        if (current == null) {
            synchronized (DiscordWebhook.class) {
                current = client;
                if (current == null) {
                    current = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
                    client = current;
                }
            }
        }
        return current;
    }

    private static String text(ConfigurationSection section, String key) {
        Object value = section.get(key);
        return value == null ? "" : joined(value);
    }

    private static String joined(Object value) {
        if (value instanceof List<?> lines) {
            return String.join("\n", lines.stream().map(String::valueOf).toList());
        }
        return String.valueOf(value);
    }

    private static boolean isWebUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String where(ConfigurationSection section) {
        String path = section.getCurrentPath();
        return path == null || path.isEmpty() ? "" : path + ".";
    }

    private static void putIfPresent(JsonObject json, String key, @Nullable String value) {
        if (value != null && !value.isBlank()) json.addProperty(key, value);
    }

    private static void putImage(JsonObject json, String key, @Nullable String url) {
        if (url == null || url.isBlank()) return;
        JsonObject image = new JsonObject();
        image.addProperty("url", url);
        json.add(key, image);
    }

    private static String orBlank(String text) {
        return text.isBlank() ? BLANK : text;
    }

    private static String cut(@Nullable String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, max - 1) + "…";
    }
}
