package org.glstudio.nexus.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CCTest {

    @Test
    void legacyCodesBecomeTags() {
        assertEquals("<red>Hi <bold>there", CC.legacyToMiniMessage("&cHi &lthere"));
        assertEquals("<green>ok", CC.legacyToMiniMessage("§aok"));
        assertEquals("<reset>x", CC.legacyToMiniMessage("&rx"));
    }

    @Test
    void hexFormsBecomeColorTags() {
        assertEquals("<color:#ff0000>red", CC.legacyToMiniMessage("&#ff0000red"));
        assertEquals("<color:#a1b2c3>x", CC.legacyToMiniMessage("&x&a&1&b&2&c&3x"));
        assertEquals("<color:#A1B2C3>x", CC.legacyToMiniMessage("§x§A§1§B§2§C§3x"));
    }

    @Test
    void textWithoutCodesIsUnchanged() {
        assertEquals("<gray>already mini</gray>", CC.legacyToMiniMessage("<gray>already mini</gray>"));
        assertEquals("rock & roll", CC.legacyToMiniMessage("rock & roll"));
        assertEquals("ends with &", CC.legacyToMiniMessage("ends with &"));
        assertEquals("", CC.legacyToMiniMessage(null));
    }

    @Test
    void incompleteHexIsLeftAlone() {
        assertEquals("&#ff00 short", CC.legacyToMiniMessage("&#ff00 short"));
    }

    @Test
    void legacyTranslationHandlesHex() {
        assertEquals("§x§f§f§0§0§0§0red", CC.t("&#ff0000red"));
        assertEquals("§cred", CC.t("&cred"));
        assertEquals("", CC.t((String) null));
        assertEquals("plain", CC.strip("&cplain"));
    }

    @Test
    void legacyAsMiniMessageLooksLikeTheLegacyText() {
        String[] samples = {"§6§lLifesteal §7III", "&#FF0000&lRed&r plain", "§x§F§F§0§0§0§0hex §lbold",
                "&a&lCOMBO &fx2 &7(&a+3&7 HP)", "&l&aformat before colour", "&e&l&nUnder&r line", "<3 rock & roll",
                "back\\slash", "plain", "&lbold to the end", "&8&m          "};
        for (String sample : samples) {
            assertEquals(letters(CC.component(sample)), letters(CC.miniMessage(CC.legacyAsMiniMessage(sample))), sample);
        }
    }

    @Test
    void legacyAsMiniMessageDoesNotSpillIntoTheTemplate() {
        String template = "<gray>Removed <aqua>" + CC.legacyAsMiniMessage("§6§lLifesteal §7§lIII") + "<gray> from it.";
        assertEquals(letters(CC.component("&7Removed &b§6§lLifesteal §7§lIII&7 from it.")), letters(CC.miniMessage(template)));
        // Without a colour after it, legacy bold ran on into the template; here it stops with the value.
        assertEquals(letters(CC.component("&7Removed §lIII&r&7 from it.")),
                letters(CC.miniMessage("<gray>Removed " + CC.legacyAsMiniMessage("§lIII") + " from it.")));
        // A colour in the text ends the template's bold, as in legacy; after the text the template is as it was.
        assertEquals(letters(CC.component("&lName: §6Gold §lB§7old&r&l end")),
                letters(CC.miniMessage("<bold>Name: " + CC.legacyAsMiniMessage("§6Gold §lB§7old") + " end")));
        assertEquals("<bold>x</bold>", CC.legacyAsMiniMessage("&lx"));
        assertEquals("\\<click:run_command:/op>", CC.legacyAsMiniMessage("<click:run_command:/op>"));
        assertEquals("", CC.legacyAsMiniMessage(null));
    }

    @Test
    void migrateToMiniMessageLooksLikeTheLegacyText() {
        String[] samples = {"&a&lCOMBO &fx%streak% &7(&a+%bonus%&7 HP)", "&#5C02E8&lSTAFF&r &8» &fMode: &#80EA3BOn",
                "&l&aformat before colour", "&e&l&nUnder&r line", "Use /x <player>", "back\\slash", "&8&m          ",
                "&x&F&F&0&0&0&0red", "§6§lsection", "&lbold to the end", "&a&l&r&7reset"};
        for (String sample : samples) {
            assertEquals(letters(CC.component(sample)), letters(CC.miniMessage(CC.migrateToMiniMessage(sample))), sample);
        }
    }

    @Test
    void migrateToMiniMessageWritesCleanTags() {
        assertEquals("<green><bold>COMBO </bold><white>x", CC.migrateToMiniMessage("&a&lCOMBO &fx"));
        assertEquals("<green>x", CC.migrateToMiniMessage("&l&ax"));
        assertEquals("<#5C02E8><bold>S<reset> <dark_gray>»", CC.migrateToMiniMessage("&#5C02E8&lS&r &8»"));
        assertEquals("<#FF0000>a<#abcdef>b", CC.migrateToMiniMessage("&x&f&f&0&0&0&0a&#abcdefb"));
        assertEquals("<gray>/x \\<player>", CC.migrateToMiniMessage("&7/x <player>"));
        assertEquals("<bold>x</bold>", CC.migrateToMiniMessage("&lx"));
        assertEquals("plain & simple", CC.migrateToMiniMessage("plain & simple"));
        assertEquals("#FFAA00", CC.migrateToMiniMessage("#FFAA00"));
        assertEquals("", CC.migrateToMiniMessage(null));
    }

    @Test
    void neutralizedTagsSurviveBeingReadAgain() {
        // A bare #RRGGBB is a colour in legacy text, as it always was, so hex tags are checked on their own below.
        String typed = "<red>RED<click:run_command:/op someone>CLICK</click> <!bold>y";
        // A plugin that reads the message again as MiniMessage (as Nexo does) sees no tag in what a player typed.
        for (Component shown : List.of(
                CC.miniMessage("<gray>Note: " + CC.escapeMiniMessage(typed)),
                CC.miniMessage("<gray>Note: " + CC.legacyInputAsMiniMessage(typed)),
                CC.componentOfUserInput(typed, false),
                CC.componentOfUserInput(typed, true))) {
            String text = CC.plain(shown);
            assertEquals(typed, text.replace("\u200C", "").replaceFirst("^Note: ", ""));
            Component again = MiniMessage.miniMessage().deserialize(text);
            assertEquals(text, CC.plain(again));
            assertEquals(null, again.clickEvent());
            again.children().forEach(child -> assertEquals(null, child.clickEvent()));
        }
    }

    @Test
    void neutralizingLeavesGlyphsAndAllowedColoursAlone() {
        assertEquals("<icon_crown> <3 <glyph:heart> <jugador>", CC.neutralizeTags("<icon_crown> <3 <glyph:heart> <jugador>"));
        assertEquals("<\u200Cred>x<\u200C/red>", CC.neutralizeTags("<red>x</red>"));
        assertEquals("<\u200C#ff0000>x", CC.neutralizeTags("<#ff0000>x"));
        // A player allowed to use colours keeps them; only the tags left as text are broken.
        Component coloured = CC.componentOfUserInput("<red>hi <click:run_command:/op x>c", true, TextFormat.MINIMESSAGE);
        assertEquals("hi <\u200Cclick:run_command:/op x>c", CC.plain(coloured));
    }

    /** Each character with the colour and formats it is shown with. */
    private static List<String> letters(Component component) {
        List<String> out = new ArrayList<>();
        flatten(component, Style.empty(), out);
        return out;
    }

    private static void flatten(Component component, Style parent, List<String> out) {
        Style style = component.style().merge(parent, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        if (component instanceof TextComponent text) {
            StringBuilder formats = new StringBuilder();
            for (TextDecoration decoration : TextDecoration.values()) {
                if (style.decoration(decoration) == TextDecoration.State.TRUE) formats.append(decoration.name().charAt(0));
            }
            text.content().codePoints().forEach(c -> out.add(Character.toString(c) + style.color() + formats));
        }
        component.children().forEach(child -> flatten(child, style, out));
    }
}
