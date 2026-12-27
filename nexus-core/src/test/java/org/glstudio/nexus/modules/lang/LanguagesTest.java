package org.glstudio.nexus.modules.lang;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.glstudio.nexus.testing.FakePlugin;
import org.glstudio.nexus.utils.TextFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguagesTest {

    private static final String EN = """
            config-version: 1
            prefix: ""
            hello: "Hello {player}, you have no money"
            only-en: "English only"
            """;
    private static final String ES = """
            config-version: 1
            prefix: ""
            hello: "Hola {player}, no tienes dinero"
            """;
    private static final String MENU_EN = """
            config-version: 1
            title: "Shop"
            items:
              back:
                name: "Back to the previous page"
            """;
    private static final String MENU_ES = """
            config-version: 1
            title: "Tienda"
            items:
              back:
                name: "Volver a la página anterior"
            """;

    @TempDir
    Path folder;

    private final Map<String, List<String>> wants = new HashMap<>();
    private final AtomicReference<String> mode = new AtomicReference<>("en");

    private Map<String, String> jar() {
        Map<String, String> jar = new HashMap<>();
        jar.put("lang/lang_en.yml", EN);
        jar.put("lang/lang_es.yml", ES);
        jar.put("menus/en/shop.yml", MENU_EN);
        jar.put("menus/es/shop.yml", MENU_ES);
        return jar;
    }

    private Languages languages(Plugin plugin) {
        return new Languages(mode::get, () -> Languages.codesOf(plugin),
                player -> wants.getOrDefault(player.getName(), List.of("en")), () -> List.of("es", "en"));
    }

    private static Player player(String name, List<Component> received) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "sendMessage" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Component component) received.add(component);
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void oneLanguageForEverybody() {
        Plugin plugin = FakePlugin.create(folder.toFile(), jar());
        mode.set("es");
        Languages languages = languages(plugin);
        wants.put("Ana", List.of("en"));
        assertFalse(languages.perPlayer());
        assertEquals(Set.of("en", "es"), languages.available());
        assertEquals("es", languages.codeFor(player("Ana", new ArrayList<>())));
        assertEquals("es", languages.defaultCode());
    }

    @Test
    void aMissingLanguageFallsBackToEnglish() {
        Plugin plugin = FakePlugin.create(folder.toFile(), jar());
        mode.set("fr");
        assertEquals("en", languages(plugin).codeFor((CommandSender) null));
    }

    @Test
    void eachPlayerGetsTheirFirstLanguageThePluginHas() {
        Plugin plugin = FakePlugin.create(folder.toFile(), jar());
        mode.set("player");
        Languages languages = languages(plugin);
        wants.put("Ana", List.of("es_mx", "en"));
        wants.put("Bob", List.of("fr", "en"));
        wants.put("Eve", List.of("de"));
        assertTrue(languages.perPlayer());
        assertEquals("es", languages.codeFor(player("Ana", new ArrayList<>())));
        assertEquals("en", languages.codeFor(player("Bob", new ArrayList<>())));
        // Nothing matches: the server's default language.
        assertEquals("es", languages.codeFor(player("Eve", new ArrayList<>())));
        assertEquals("es", languages.codeFor((CommandSender) null));
    }

    @Test
    void messagesGoOutInTheLanguageOfWhoGetsThem() {
        Plugin plugin = FakePlugin.create(folder.toFile(), jar());
        mode.set("player");
        Languages languages = languages(plugin);
        LanguageFile messages = new LanguageFile(LocalizedFile.messages(plugin, languages), TextFormat.MINIMESSAGE);
        wants.put("Ana", List.of("es"));
        wants.put("Bob", List.of("en"));
        List<Component> ana = new ArrayList<>();
        List<Component> bob = new ArrayList<>();
        messages.send(player("Ana", ana), "hello", "{player}", "Ana");
        messages.send(player("Bob", bob), "hello", "{player}", "Bob");
        assertEquals("Hola Ana, no tienes dinero", plain(ana.getFirst()));
        assertEquals("Hello Bob, you have no money", plain(bob.getFirst()));
        // A key the Spanish file lacks comes from the jar's Spanish copy, which lacks it too: nothing.
        assertNull(messages.raw(player("Ana", ana), "only-en"));
        assertEquals("English only", messages.raw(player("Bob", bob), "only-en"));
        assertTrue(Files.isRegularFile(folder.resolve("lang/lang_en.yml")));
        assertTrue(Files.isRegularFile(folder.resolve("lang/lang_es.yml")));
    }

    @Test
    void menusStayInTheirFolderWithOneLanguageAndMoveWithPlayer() throws IOException {
        Plugin plugin = FakePlugin.create(folder.toFile(), jar());
        mode.set("es");
        Languages languages = languages(plugin);
        LocalizedFile shop = LocalizedFile.inFolder(plugin, languages, "menus", "shop.yml");
        // One language: menus/shop.yml, created from the jar's Spanish copy.
        assertTrue(shop.isSingle());
        assertEquals("Tienda", shop.of(null).getString("title"));
        assertTrue(Files.isRegularFile(folder.resolve("menus/shop.yml")));
        assertFalse(Files.exists(folder.resolve("menus/es")));

        // The server edits it, then turns on languages per player.
        Files.writeString(folder.resolve("menus/shop.yml"), MENU_ES.replace("Tienda", "Mi tienda"), StandardCharsets.UTF_8);
        mode.set("player");
        languages.refresh();
        shop.reload();
        assertFalse(shop.isSingle());
        assertFalse(Files.exists(folder.resolve("menus/shop.yml")));
        assertEquals("Mi tienda", Files.readString(folder.resolve("menus/es/shop.yml")).lines()
                .filter(line -> line.startsWith("title")).findFirst().orElseThrow().replace("title: ", "").replace("\"", ""));
        assertTrue(Files.isRegularFile(folder.resolve("menus/en/shop.yml")));
        wants.put("Bob", List.of("en"));
        wants.put("Ana", List.of("es"));
        assertEquals("Shop", shop.of(player("Bob", new ArrayList<>())).getString("title"));
        assertEquals("Mi tienda", shop.of(player("Ana", new ArrayList<>())).getString("title"));

        // Back to one language: the Spanish menu returns to menus/.
        mode.set("es");
        languages.refresh();
        shop.reload();
        assertTrue(shop.isSingle());
        assertEquals("Mi tienda", shop.of(null).getString("title"));
        assertTrue(Files.isRegularFile(folder.resolve("menus/shop.yml")));
        assertFalse(Files.exists(folder.resolve("menus/es")));
        assertTrue(Files.isRegularFile(folder.resolve("menus/en/shop.yml")));
    }

    @Test
    void anOldLanguageFileMovesWithItsLanguage() throws IOException {
        Files.writeString(folder.resolve("language.yml"), ES.replace("no tienes dinero", "no tienes nada de dinero"),
                StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("config.yml"), "# My server\r\nconfig-version: 3\r\ndebug: false\r\n",
                StandardCharsets.UTF_8);
        Map<String, String> jar = jar();
        List<String> log = LanguageMigration.moveLanguageFile(folder, jar::get, new LinkedHashSet<>(List.of("en", "es")));
        assertEquals(2, log.size(), log.toString());
        assertFalse(Files.exists(folder.resolve("language.yml")));
        assertTrue(Files.readString(folder.resolve("lang/lang_es.yml")).contains("no tienes nada de dinero"));
        String config = Files.readString(folder.resolve("config.yml"));
        assertTrue(config.startsWith("# My server\r\nconfig-version: 3\r\n\r\n# Language of the messages"), config);
        assertTrue(config.contains("\r\nlang: es\r\n\r\ndebug: false\r\n"), config);
        // Run again: nothing left to move.
        assertTrue(LanguageMigration.moveLanguageFile(folder, jar::get, List.of("en", "es")).isEmpty());
    }

    @Test
    void anUntouchedEnglishFileStaysEnglish() {
        assertEquals("en", LanguageMigration.detect(List.of(EN), List.of(Map.of("en", EN, "es", ES)), List.of("en", "es")));
        assertEquals("es", LanguageMigration.detect(List.of("a: \"<red>No puedes hacer eso ahora, jugador\""),
                List.of(Map.of()), List.of("en", "es")));
    }

    @Test
    void aLanguageFileLeftNextToLangGoesToBackups() throws IOException {
        Files.createDirectories(folder.resolve("lang"));
        Files.writeString(folder.resolve("lang/lang_en.yml"), EN, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("language.yml"), ES, StandardCharsets.UTF_8);
        List<String> log = LanguageMigration.moveLanguageFile(folder, jar()::get, List.of("en", "es"));
        assertEquals(1, log.size());
        assertTrue(Files.isRegularFile(folder.resolve("backups/language.yml")));
        assertFalse(Files.exists(folder.resolve("lang/lang_es.yml")));
    }

    @Test
    void languageCodesComeFromFileNames() {
        assertEquals("es", Languages.codeOfFile("lang_es.yml"));
        assertEquals("pt_br", Languages.codeOfFile("lang_pt_BR.yml"));
        assertNull(Languages.codeOfFile("language.yml"));
        assertEquals("es_mx", PlayerLanguages.normalize(" es-MX "));
    }

    @Test
    void theConfigTextKeepsAnExistingLang() {
        String config = "config-version: 1\nlang: en\n";
        assertEquals(config, LanguageMigration.withLang(config, "es"));
    }
}
