package com.nonxedy.nonchat.platform.spigot;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import net.kyori.adventure.bossbar.BossBar;

class BossBarMappingTest {
    @ParameterizedTest
    @EnumSource
    void mapsEveryColor(BossBar.Color color) {
        assertEquals(BarColor.valueOf(color.name()), SpigotPlatform.mapColor(color));
    }

    @ParameterizedTest
    @EnumSource
    void mapsEveryOverlay(BossBar.Overlay overlay) {
        String style = overlay == BossBar.Overlay.PROGRESS ? "SOLID" : overlay.name().replace("NOTCHED", "SEGMENTED");
        assertEquals(BarStyle.valueOf(style), SpigotPlatform.mapOverlay(overlay));
    }
}
