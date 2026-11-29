package org.glstudio.nexus.utils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordWebhookTest {

    private static final String FULL = """
            hook:
              url: "https://discord.com/api/webhooks/1/abc"
              username: "Server {server}"
              content: "<@&42> alert"
              allowed-mentions: [roles]
              embed:
                title: "{player} did it"
                description:
                  - "line one"
                  - "line two"
                color: "#E74C3C"
                author:
                  name: "{player}"
                  icon-url: "https://mc-heads.net/avatar/{player}"
                thumbnail: "https://example.com/{player}.png"
                fields:
                  - name: "World"
                    value: "{world}"
                    inline: true
                  - name: "Empty"
                    value: "{missing}"
                footer:
                  text: "{server}"
                timestamp: true
            """;

    @Test
    void aFullSectionBecomesDiscordJson() throws InvalidConfigurationException {
        List<String> problems = new ArrayList<>();
        DiscordWebhook hook = DiscordWebhook.read(section(FULL), problems);
        assertEquals(List.of(), problems);
        assertTrue(hook.isEnabled());

        JsonObject json = JsonParser.parseString(hook.payload("player", "Steve", "world", "world_nether",
                "server", "Survival", "missing", "").orElseThrow()).getAsJsonObject();
        assertEquals("<@&42> alert", json.get("content").getAsString());
        assertEquals("Server Survival", json.get("username").getAsString());
        assertEquals("[\"roles\"]", json.getAsJsonObject("allowed_mentions").get("parse").toString());

        JsonObject embed = json.getAsJsonArray("embeds").get(0).getAsJsonObject();
        assertEquals("Steve did it", embed.get("title").getAsString());
        assertEquals("line one\nline two", embed.get("description").getAsString());
        assertEquals(0xE74C3C, embed.get("color").getAsInt());
        assertEquals("Steve", embed.getAsJsonObject("author").get("name").getAsString());
        assertEquals("https://example.com/Steve.png", embed.getAsJsonObject("thumbnail").get("url").getAsString());
        assertEquals("world_nether", embed.getAsJsonArray("fields").get(0).getAsJsonObject().get("value").getAsString());
        assertTrue(embed.getAsJsonArray("fields").get(0).getAsJsonObject().get("inline").getAsBoolean());
        assertEquals("​", embed.getAsJsonArray("fields").get(1).getAsJsonObject().get("value").getAsString(),
                "Discord refuses empty field values");
        assertEquals("Survival", embed.getAsJsonObject("footer").get("text").getAsString());
        assertTrue(embed.has("timestamp"));
    }

    @Test
    void valuesCannotBreakTheJson() throws InvalidConfigurationException {
        DiscordWebhook hook = DiscordWebhook.read(section("""
                hook:
                  url: "https://discord.com/api/webhooks/1/abc"
                  content: "{player}"
                """), new ArrayList<>());
        String nasty = "\"}],\"content\":\"@everyone\\";
        JsonObject json = JsonParser.parseString(hook.payload("player", nasty).orElseThrow()).getAsJsonObject();
        assertEquals(nasty, json.get("content").getAsString());
        assertEquals("[\"roles\",\"users\"]", json.getAsJsonObject("allowed_mentions").get("parse").toString(),
                "@everyone does not ping unless allowed");
    }

    @Test
    void longTextsAreCutToDiscordLimits() throws InvalidConfigurationException {
        DiscordWebhook hook = DiscordWebhook.read(section("""
                hook:
                  url: "https://discord.com/api/webhooks/1/abc"
                  content: "{long}"
                  embed:
                    title: "{long}"
                """), new ArrayList<>());
        JsonObject json = JsonParser.parseString(hook.payload("long", "x".repeat(5000)).orElseThrow()).getAsJsonObject();
        assertEquals(2000, json.get("content").getAsString().length());
        assertEquals(256, json.getAsJsonArray("embeds").get(0).getAsJsonObject().get("title").getAsString().length());
    }

    @Test
    void problemsAreReported() throws InvalidConfigurationException {
        List<String> problems = new ArrayList<>();
        DiscordWebhook hook = DiscordWebhook.read(section("""
                hook:
                  url: "https://discord.com/api/webhooks/1/abc"
                  allowed-mentions: [users, here]
                  embed:
                    color: sparkly
                    title: "t"
                """), problems);
        assertTrue(hook.isEnabled());
        assertEquals(Set.of("users"), hook.allowedMentions());
        assertEquals(2, problems.size(), problems.toString());

        problems.clear();
        assertSame(DiscordWebhook.DISABLED, DiscordWebhook.read(section("hook:\n  url: \"not a url\"\n"), problems));
        assertEquals(1, problems.size());
    }

    @Test
    void offOrEmptyHooksSendNothing() throws InvalidConfigurationException {
        Executor never = task -> {
            throw new AssertionError("nothing should be sent");
        };
        assertFalse(DiscordWebhook.read(section("hook:\n  url: \"\"\n"), new ArrayList<>()).isEnabled());
        assertSame(DiscordWebhook.DISABLED, DiscordWebhook.read(null, new ArrayList<>()));
        assertTrue(DiscordWebhook.DISABLED.send(never).isDone());

        DiscordWebhook empty = DiscordWebhook.read(section("""
                hook:
                  url: "https://discord.com/api/webhooks/1/abc"
                  embed:
                    color: red
                    timestamp: true
                """), new ArrayList<>());
        assertTrue(empty.payload().isEmpty(), "a colour and a time alone are not a message");
        assertTrue(empty.send(never).isDone());
    }

    @Test
    void markdownIsEscaped() {
        assertEquals("\\_\\_Steve\\_\\_", DiscordWebhook.escape("__Steve__"));
        assertEquals("a\\*b\\`c", DiscordWebhook.escape("a*b`c"));
        assertEquals("", DiscordWebhook.escape(null));
    }

    private static org.bukkit.configuration.ConfigurationSection section(String yaml) throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return config.getConfigurationSection("hook");
    }
}
