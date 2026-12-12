package com.nonxedy.nonchat.platform.spigot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.md_5.bungee.chat.ComponentSerializer;

class BungeeComponentsFallbackTest {
    @Test
    void fallsBackToColoredTextWhenBungeeRejectsAnInvalidPage() {
        assertThrows(IllegalArgumentException.class, () -> ComponentSerializer.deserialize(
                """
                {"text":"book","click_event":{"action":"change_page","page":-1}}
                """));
        Component invalid = Component.text("book", NamedTextColor.GOLD).clickEvent(ClickEvent.changePage(-1));
        var converted = BungeeComponents.toBungee(invalid);
        assertEquals("book", converted.toPlainText());
        assertTrue(converted.toLegacyText().contains("§6book"));
    }
}
