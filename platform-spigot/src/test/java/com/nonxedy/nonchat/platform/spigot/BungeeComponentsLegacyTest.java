package com.nonxedy.nonchat.platform.spigot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;

import org.junit.jupiter.api.Test;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.md_5.bungee.api.ChatColor;

class BungeeComponentsLegacyTest {
    @Test
    void preservesHexDecorationsAndLineBreaks() {
        Component text = Component.text("first\nsecond", TextColor.color(0xfa328e), TextDecoration.BOLD);
        String legacy = BungeeComponents.toLegacy(text);
        assertTrue(legacy.toLowerCase(Locale.ROOT).contains("§x§f§a§3§2§8§e§lfirst\nsecond"), legacy);
        assertEquals(text, BungeeComponents.fromLegacy(legacy));
    }

    @Test
    void translatesEntityAndItemNamesForDeathMessages() {
        Component text = Component.translatable("entity.minecraft.zombie").appendSpace()
                .append(Component.translatable("item.minecraft.diamond"));
        assertEquals("Zombie Diamond", ChatColor.stripColor(BungeeComponents.toLegacy(text)));
    }
}
