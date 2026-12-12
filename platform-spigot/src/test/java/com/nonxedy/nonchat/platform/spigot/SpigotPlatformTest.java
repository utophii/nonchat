package com.nonxedy.nonchat.platform.spigot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.TabCompleteEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;

class SpigotPlatformTest {
    private final SpigotPlatform platform = new SpigotPlatform();
    private final Player player = mock(Player.class);
    private final Component message = Component.text("hello", NamedTextColor.GOLD);

    @Test
    void acceptsSpigotAndUsesSynchronousCompletion() {
        assertNull(platform.incompatibilityReason());
        assertTrue(platform.createAsyncTabCompleteListener(() -> true).isEmpty());
        assertTrue(platform.isCommandCompletion(new TabCompleteEvent(player, "/msg ", List.of())));
        assertFalse(platform.isCommandCompletion(new TabCompleteEvent(player, "hello @", List.of())));
    }

    @Test
    void cancelsAndForwardsTheCurrentChatMessage() {
        List<String> messages = new ArrayList<>();
        var listener = (SpigotChatListener) platform.createChatListener((sender, text) -> {
            assertEquals(player, sender);
            messages.add(text);
        });
        var event = new AsyncPlayerChatEvent(true, player, "initial", Set.of(player));
        event.setMessage("edited");
        listener.onPlayerChat(event);
        assertTrue(event.isCancelled());
        assertEquals(List.of("edited"), messages);
    }

    @Test
    void sendsConvertedMessagesAndActionBars() {
        Player.Spigot connection = mock(Player.Spigot.class);
        when(player.spigot()).thenReturn(connection);
        platform.sendMessage(player, message);
        platform.sendActionBar(player, message);
        BaseComponent expected = BungeeComponents.toBungee(message);
        verify(connection).sendMessage(expected);
        verify(connection).sendMessage(ChatMessageType.ACTION_BAR, expected);
    }

    @Test
    void broadcastsOnceToPermittedPlayersAndConsole() {
        Player denied = mock(Player.class);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        Player.Spigot connection = mock(Player.Spigot.class);
        Player.Spigot excluded = mock(Player.Spigot.class);
        CommandSender.Spigot output = mock(CommandSender.Spigot.class);
        when(player.spigot()).thenReturn(connection);
        when(denied.spigot()).thenReturn(excluded);
        when(console.spigot()).thenReturn(output);
        when(player.hasPermission(Server.BROADCAST_CHANNEL_USERS)).thenReturn(true);

        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player, denied));
            bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
            platform.broadcast(message);
        }
        var sent = ArgumentCaptor.forClass(BaseComponent.class);
        verify(connection).sendMessage(sent.capture());
        assertEquals("§6hello", sent.getValue().toLegacyText());
        verify(output).sendMessage(same(sent.getValue()));
        verifyNoInteractions(excluded);
    }

    @Test
    void preservesLegacyEventMessagesAndAllowsHiddenDeaths() {
        var join = new PlayerJoinEvent(player, null);
        var quit = new PlayerQuitEvent(player, null);
        var death = new PlayerDeathEvent(player, mock(DamageSource.class), new ArrayList<>(), 0, null);
        platform.setJoinMessage(join, message);
        platform.setQuitMessage(quit, message);
        platform.setDeathMessage(death, message);
        assertEquals("§6hello", join.getJoinMessage());
        assertEquals("§6hello", quit.getQuitMessage());
        assertEquals("§6hello", death.getDeathMessage());
        platform.setDeathMessage(death, null);
        assertNull(death.getDeathMessage());
    }
}
