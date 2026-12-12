package com.nonxedy.nonchat.platform.spigot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.bukkit.entity.Player;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SpigotLocaleTest {
    @ParameterizedTest
    @CsvSource({"en_us,en_US", "pt_br,pt_BR", "zh_cn,zh_CN", "'',''"})
    void parsesClientLocale(String input, String expected) {
        Player player = mock(Player.class);
        when(player.getLocale()).thenReturn(input);
        assertEquals(expected, new SpigotPlatform().locale(player).toString());
    }
}
