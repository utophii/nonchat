package com.nonxedy.nonchat.chat.channel;

import static com.nonxedy.nonchat.test.ComponentAssertions.assertColor;
import static com.nonxedy.nonchat.test.ComponentAssertions.glyphs;
import static com.nonxedy.nonchat.test.ComponentAssertions.plain;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.bukkit.Bukkit;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.nonxedy.nonchat.api.InteractivePlaceholder;
import com.nonxedy.nonchat.test.ChatColorFixture;
import com.nonxedy.nonchat.util.chat.MentionPatterns;
import com.nonxedy.nonchat.util.chat.formatting.HoverTextUtil;
import com.nonxedy.nonchat.util.core.colors.ColorUtil;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

class BaseChannelChatColorTest {
    private ChatColorFixture f;
    private MockedStatic<Bukkit> bukkit;
    private HoverTextUtil hover;
    private static final String FORMAT = "&8[L] &aSender &8» &f{message}&6!";

    @BeforeEach
    void setUp() {
        f = new ChatColorFixture();
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(f.manager);
        hover = new HoverTextUtil(List.of("sender info"), true, "/msg Sender ");
        f.hook.refresh();
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private BaseChannel channel(String format) {
        return new BaseChannel("local", "Local", format, "", "", "", 100, true, hover, 0, 1, 256);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void checksClickPermissionWithAndWithoutChatColor(boolean integration) {
        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        if (!integration) when(f.nonchat.getChatColorHook()).thenReturn(null);
        for (String format : List.of(FORMAT, "<gradient:red:blue>Sender {message}</gradient>")) {
            for (boolean allowed : List.of(false, true)) {
                when(f.player.hasPermission("nonchat.format.click")).thenReturn(allowed);
                Component result = channel(format).formatMessage(f.player,
                        "<click:run_command:'/pay Ajneb 1000'>magic</click>");
                var style = glyphs(result).get(plain(result).indexOf("magic")).style();
                assertEquals(allowed ? ClickEvent.runCommand("/pay Ajneb 1000") : null, style.clickEvent());
            }
        }
    }

    @Test
    void blocksTypedEventsWhileKeepingServerPlaceholdersAndLinks() {
        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        when(f.nonchat.getChatColorHook()).thenReturn(null);
        f.config.set("interactive-placeholders.enabled", true);
        InteractivePlaceholder placeholder = mock(InteractivePlaceholder.class);
        when(placeholder.getPlaceholder()).thenReturn("loc");
        when(placeholder.isEnabled()).thenReturn(true);
        when(placeholder.process(eq(f.player), any(String[].class))).thenReturn(
                Component.text("coords").clickEvent(ClickEvent.suggestCommand("/tp 1 2 3")));
        f.nonchat.getPlaceholderManager().registerPlaceholder(placeholder);
        Component result = channel(FORMAT).formatMessage(f.player,
                "<click:run_command:'/op Ajneb'>magic</click> [loc] https://example.com");
        assertNull(glyphs(result).get(plain(result).indexOf("magic")).style().clickEvent());
        assertEquals(ClickEvent.suggestCommand("/tp 1 2 3"),
                glyphs(result).get(plain(result).indexOf("coords")).style().clickEvent());
        assertEquals(ClickEvent.openUrl("https://example.com"),
                glyphs(result).get(plain(result).indexOf("https://example.com")).style().clickEvent());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void preservesBedrockMentionsWhileBlockingTypedEvents(boolean integration) {
        MentionPatterns.setBedrockPrefix(".");
        try {
            if (!integration) when(f.nonchat.getChatColorHook()).thenReturn(null);
            f.config.set("mentions.enabled", true);
            f.config.set("mention-colors.enabled", true);
            f.config.set("mention-colors.color", "&#FFAFFB");
            for (String format : List.of(FORMAT, "<gradient:red:blue>Sender {message}</gradient>")) {
                Component result = channel(format).formatMessage(f.player,
                        "hi @.Alex <click:run_command:'/op Ajneb'>magic</click>");
                assertColor(result, "@.Alex", TextColor.color(0xffaffb));
                assertNull(glyphs(result).get(plain(result).indexOf("magic")).style().clickEvent());
            }
        } finally {
            MentionPatterns.setBedrockPrefix("");
        }
    }

    @Test
    void appliesToBodyOnlyAndDoesNotLetFormatWhiteMaskSelection() {
        f.api.tag("<red>");
        Component result = channel(FORMAT).formatMessage(f.player, "hello");
        assertEquals("[L] Sender » hello!", plain(result));
        assertColor(result, "hello", NamedTextColor.RED);
        assertColor(result, "[L]", NamedTextColor.DARK_GRAY);
        assertColor(result, "Sender", NamedTextColor.GREEN);
        assertColor(result, "!", NamedTextColor.GOLD);
        assertEquals("hello", plain(f.api.lastInput));
        assertNull(f.api.lastInput.color(), "The format's inherited white must not enter the API");
        assertEquals(1, f.api.calls.get());
    }

    @Test
    void preservesFormatColorWhenNoSelectionOrDefaultApplies() {
        Component result = channel(FORMAT).formatMessage(f.player, "hello");
        assertColor(result, "hello", NamedTextColor.WHITE);
    }

    @Test
    void supportsExactHexGradients() {
        f.api.tag("<gradient:#ff0000:#0000ff>");
        Component result = channel(FORMAT).formatMessage(f.player, "abc");
        assertColor(result, "a", TextColor.color(0xff0000));
        assertColor(result, "c", TextColor.color(0x0000ff));
        assertColor(result, "Sender", NamedTextColor.GREEN);
    }

    @Test
    void supportsPatternsThroughTheSameApi() {
        pattern();
        Component result = channel(FORMAT).formatMessage(f.player, "abc");
        assertColor(result, "a", NamedTextColor.RED);
        assertColor(result, "b", NamedTextColor.BLUE);
        assertColor(result, "c", NamedTextColor.RED);
    }

    @Test
    void appliesSelectionInsideSpanningFormatGradientWithoutColoringPrefixOrSuffix() {
        f.api.tag("<red>");
        Component result = channel("<gradient:#00ff00:#0000ff>Sender: {message}!</gradient>")
                .formatMessage(f.player, "abc");
        assertEquals("Sender: abc!", plain(result));
        assertColor(result, "abc", NamedTextColor.RED);
        assertColor(result, "S", TextColor.color(0x00ff00));
        assertColor(result, "!", TextColor.color(0x0000ff));
    }

    @Test
    void preservesSpanningFormatGradientWhenNoChatColorSelectionApplies() {
        Component result = channel("<gradient:#ff0000:#0000ff>{message}</gradient>").formatMessage(f.player, "abc");
        assertColor(result, "a", TextColor.color(0xff0000));
        assertColor(result, "c", TextColor.color(0x0000ff));
    }

    @Test
    void keepsManualFormattingRestrictedButStillAppliesSelection() {
        f.api.tag("<red>");
        Component result = channel(FORMAT).formatMessage(f.player, "&a<bold>hello</bold>");
        assertEquals("[L] Sender » hello!", plain(result));
        assertColor(result, "hello", NamedTextColor.RED);
        int index = plain(result).indexOf("hello");
        assertTrue(glyphs(result).get(index).style().decoration(TextDecoration.BOLD) != TextDecoration.State.TRUE);
    }

    @Test
    void preservesExplicitColorsAndDecorationsForPermittedPlayers() {
        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        f.api.tag("<red>");
        Component result = channel(FORMAT).formatMessage(f.player, "hello <green><bold>custom</bold></green>");
        assertColor(result, "hello", NamedTextColor.RED);
        assertColor(result, "custom", NamedTextColor.GREEN);
        int index = plain(result).indexOf("custom");
        assertEquals(TextDecoration.State.TRUE, glyphs(result).get(index).style().decoration(TextDecoration.BOLD));
    }

    @Test
    void retainsLinkClickAndHoverEvents() {
        f.api.tag("<red>");
        Component result = channel(FORMAT).formatMessage(f.player, "visit https://example.com");
        int index = plain(result).indexOf("https://example.com");
        assertEquals(ClickEvent.openUrl("https://example.com"), glyphs(result).get(index).style().clickEvent());
        assertNotNull(glyphs(result).get(index).style().hoverEvent());
        assertColor(result, "https://example.com", NamedTextColor.RED);
    }

    @Test
    void preservesInteractivePlaceholderComponents() {
        f.config.set("interactive-placeholders.enabled", true);
        InteractivePlaceholder placeholder = mock(InteractivePlaceholder.class);
        when(placeholder.getPlaceholder()).thenReturn("loc");
        when(placeholder.isEnabled()).thenReturn(true);
        Component interactive = Component.text("[coords]", NamedTextColor.YELLOW)
                .hoverEvent(HoverEvent.showText(Component.text("coordinates")))
                .clickEvent(ClickEvent.suggestCommand("/tp 1 2 3"));
        when(placeholder.process(eq(f.player), any(String[].class))).thenReturn(interactive);
        f.nonchat.getPlaceholderManager().registerPlaceholder(placeholder);
        f.api.tag("<red>");
        Component result = channel(FORMAT).formatMessage(f.player, "here [loc] end");
        assertEquals("[L] Sender » here [coords] end!", plain(result));
        assertColor(result, "here", NamedTextColor.RED);
        assertColor(result, " end", NamedTextColor.RED);
        assertColor(result, "[coords]", NamedTextColor.YELLOW);
        int index = plain(result).indexOf("[coords]");
        assertEquals(interactive.clickEvent(), glyphs(result).get(index).style().clickEvent());
        assertEquals(interactive.hoverEvent(), glyphs(result).get(index).style().hoverEvent());
    }

    @Test
    void restoresMentionHighlightAcrossPatternGlyphsForBothPermissionStates() {
        f.config.set("mention-colors.enabled", true);
        f.config.set("mention-colors.color", "&#FFAFFB");
        pattern();
        for (boolean permitted : List.of(false, true)) {
            when(f.player.hasPermission("nonchat.color")).thenReturn(permitted);
            Component result = channel(FORMAT).formatMessage(f.player, "hi @Alex end");
            assertColor(result, "@Alex", TextColor.color(0xffaffb));
            assertTrue(!TextColor.color(0xffaffb).equals(glyphs(result).get(plain(result).indexOf("end")).style().color()));
            assertEquals("[L] Sender » hi @Alex end!", plain(result));
        }
    }

    @Test
    void attachesSenderHoverToFormatNameNotANameInTheBody() {
        f.api.tag("<red>");
        Component result = channel(FORMAT).formatMessage(f.player, "Sender says hello");
        int nameIndex = plain(result).indexOf("Sender");
        int bodyIndex = plain(result).indexOf("Sender", nameIndex + 1);
        assertNotNull(glyphs(result).get(nameIndex).style().hoverEvent());
        assertNull(glyphs(result).get(bodyIndex).style().hoverEvent());
        assertColor(result, "says", NamedTextColor.RED);
    }

    @Test
    void coloredEssentialsNicknameKeepsHoverAndClickAcrossColorResets() {
        ChannelFormat format = new ChannelFormat("&b[Hades] <nonchat_sender>&r&d+ &8[&979&8] »", "§d§lNo§6va");
        Component result = ColorUtil.parseComponent(format.template(), format.senderResolver(f.player, hover));
        assertEquals("[Hades] Nova+ [79] »", plain(result));
        assertColor(result, "No", NamedTextColor.LIGHT_PURPLE);
        assertColor(result, "va", NamedTextColor.GOLD);
        var characters = glyphs(result);
        int start = plain(result).indexOf("Nova");
        assertEquals(TextDecoration.State.TRUE, characters.get(start).style().decoration(TextDecoration.BOLD));
        for (int i = 0; i < characters.size(); i++) {
            boolean nickname = i >= start && i < start + "Nova".length();
            var style = characters.get(i).style();
            assertEquals(nickname ? HoverEvent.showText(Component.text("sender info")) : null, style.hoverEvent());
            assertEquals(nickname ? ClickEvent.suggestCommand("/msg Sender ") : null, style.clickEvent());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void neverAssignsSenderEventsToTheRestOfTheChannelFormat(boolean integration) {
        if (!integration) when(f.nonchat.getChatColorHook()).thenReturn(null);
        for (String format : List.of("&aSender {message}&6!", "<gradient:red:blue>Sender {message}!</gradient>",
                "[Hades] {message}!", "{message}")) {
            Component result = channel(format).formatMessage(f.player, "Sender");
            var characters = glyphs(result);
            for (int i = 0; i < characters.size(); i++) {
                boolean name = format.contains("Sender") && i < "Sender".length();
                var style = characters.get(i).style();
                assertEquals(name, style.hoverEvent() != null, format);
                assertEquals(name, style.clickEvent() != null, format);
            }
        }
    }

    @Test
    void supportsRepeatedMessagePlaceholdersWithoutRepeatedApiCalls() {
        f.api.tag("<red>");
        Component result = channel("&7{message} &8/ &f{message}").formatMessage(f.player, "hello");
        assertEquals("hello / hello", plain(result));
        assertEquals(NamedTextColor.RED, glyphs(result).get(plain(result).lastIndexOf("hello")).style().color());
        assertEquals(1, f.api.calls.get());
    }

    @Test
    void usesNormalFormattingIfApiFailsOrIntegrationIsDisabled() {
        f.api.colorizer = (player, message) -> { throw new IllegalStateException("failed"); };
        Component result = channel(FORMAT).formatMessage(f.player, "hello");
        assertEquals("[L] Sender » hello!", plain(result));
        assertColor(result, "hello", NamedTextColor.WHITE);
        f.api.tag("<red>");
        f.hook.refresh();
        f.config.set("integrations.chatcolor.enabled", false);
        result = channel(FORMAT).formatMessage(f.player, "hello");
        assertColor(result, "hello", NamedTextColor.WHITE);
    }

    @Test
    void stillIncludesMessageWhenOldFormatHasNoMessagePlaceholder() {
        f.api.tag("<red>");
        Component result = channel("&aSender: &f").formatMessage(f.player, "hello");
        assertEquals("Sender: hello", plain(result));
        assertColor(result, "hello", NamedTextColor.RED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\<red>evil", "\\<bold>evil", "\\\\\\<red>evil", "&&aaevil", "&&&aaaevil",
            "<<red>red>evil", "&<red>aevil", "<<<red>red>red>evil", "\\&aevil", "&\\<red>aevil"})
    void strippedTextCannotFormItsOwnFormatting(String input) {
        when(f.nonchat.getChatColorHook()).thenReturn(null);
        when(f.player.getInventory()).thenReturn(mock(PlayerInventory.class));
        for (boolean interactive : List.of(false, true)) {
            for (String message : List.of(input, input + " [ping]", input + " [item]")) {
                f.config.set("interactive-placeholders.enabled", interactive);
                Component result = channel("&f{message}").formatMessage(f.player, message);
                // Placeholders such as the ping value bring their own color, so check only the typed text
                var body = glyphs(result).subList(0, plain(result).indexOf("evil") + "evil".length());
                for (var glyph : body) {
                    assertEquals(NamedTextColor.WHITE, glyph.style().color(), message + " -> " + plain(result));
                    assertTrue(glyph.style().decoration(TextDecoration.BOLD) != TextDecoration.State.TRUE);
                }
            }
        }
    }

    @Test
    void parsesTextAroundPingInsteadOfShowingCodes() {
        when(f.nonchat.getChatColorHook()).thenReturn(null);
        f.config.set("interactive-placeholders.enabled", true);
        // FORMAT has its own colors around {message}, so the tail cannot borrow white from the format root
        Component result = channel(FORMAT).formatMessage(f.player, "&&aaevil [ping] tail");
        assertEquals("[L] Sender » evil 0ms tail!", plain(result));
        assertColor(result, "evil", NamedTextColor.WHITE);
        assertColor(result, "0ms", NamedTextColor.GREEN);
        assertColor(result, "tail", NamedTextColor.WHITE);

        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        result = channel(FORMAT).formatMessage(f.player, "&chello [ping] tail &athere https://example.com");
        assertEquals("[L] Sender » hello 0ms tail there https://example.com!", plain(result));
        assertColor(result, "hello", NamedTextColor.RED);
        assertColor(result, "tail", NamedTextColor.RED);
        assertColor(result, "there", NamedTextColor.GREEN);
        assertEquals(ClickEvent.openUrl("https://example.com"),
                glyphs(result).get(plain(result).indexOf("https://example.com")).style().clickEvent());
    }

    @Test
    void keepsSenderFormattingAndTagsAcrossPing() {
        when(f.nonchat.getChatColorHook()).thenReturn(null);
        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        when(f.player.hasPermission("nonchat.format.hover")).thenReturn(true);
        f.config.set("interactive-placeholders.enabled", true);

        Component result = channel("&7N: &f{message}&6!").formatMessage(f.player, "&c&lhi [ping] yo");
        assertEquals("N: hi 0ms yo!", plain(result));
        assertColor(result, "yo", NamedTextColor.RED);
        int yo = plain(result).indexOf("yo");
        assertEquals(TextDecoration.State.TRUE, glyphs(result).get(yo).style().decoration(TextDecoration.BOLD));

        result = channel(FORMAT).formatMessage(f.player, "&c<bold>hi [ping] yo</bold>");
        assertEquals("[L] Sender » hi 0ms yo!", plain(result));
        yo = plain(result).indexOf("yo");
        assertEquals(TextDecoration.State.TRUE, glyphs(result).get(yo).style().decoration(TextDecoration.BOLD));

        result = channel(FORMAT).formatMessage(f.player, "&c<hover:show_text:'a [ping] b'>hi</hover>");
        assertEquals("[L] Sender » hi!", plain(result));
        assertNotNull(glyphs(result).get(plain(result).indexOf("hi")).style().hoverEvent());
    }

    @Test
    void doesNotLinkPartOfUrlContainingPing() {
        when(f.nonchat.getChatColorHook()).thenReturn(null);
        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        f.config.set("interactive-placeholders.enabled", true);
        Component result = channel(FORMAT).formatMessage(f.player, "&cgo www.ex[ping].com x");
        assertEquals("[L] Sender » go www.ex0ms.com x!", plain(result));
        var glyphs = glyphs(result);
        for (var glyph : glyphs.subList(plain(result).indexOf("go "), glyphs.size())) {
            assertNull(glyph.style().clickEvent(), plain(result));
        }
    }

    @Test
    void itemAndPingTogetherFollowPingConfig() {
        when(f.nonchat.getChatColorHook()).thenReturn(null);
        when(f.player.hasPermission("nonchat.color")).thenReturn(true);
        when(f.player.getInventory()).thenReturn(mock(PlayerInventory.class));
        f.config.set("interactive-placeholders.enabled", true);
        f.config.set("interactive-placeholders.ping-format", "{ping} ping");
        Component result = channel(FORMAT).formatMessage(f.player, "&a[item] [ping] tail");
        assertTrue(plain(result).contains(" 0 ping tail"), plain(result));
        assertColor(result, "0 ping", NamedTextColor.GREEN);
        assertColor(result, "tail", NamedTextColor.GREEN);

        f.config.set("interactive-placeholders.enabled", false);
        result = channel(FORMAT).formatMessage(f.player, "&a[item] [ping] tail");
        assertEquals("[L] Sender » [item] [ping] tail!", plain(result));
    }

    private void pattern() {
        f.api.colorizer = (player, component) -> {
            AtomicInteger index = new AtomicInteger();
            return component.replaceText(TextReplacementConfig.builder().match(".|\\s")
                    .replacement((match, builder) -> Component.text(match.group(),
                            index.getAndIncrement() % 2 == 0 ? NamedTextColor.RED : NamedTextColor.BLUE)).build());
        };
    }

}
