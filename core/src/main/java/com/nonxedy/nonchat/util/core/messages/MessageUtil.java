package com.nonxedy.nonchat.util.core.messages;

import org.bukkit.command.CommandSender;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.nonxedy.nonchat.platform.Platforms;

import net.kyori.adventure.text.Component;

/** Sends components through the active server platform. */
public final class MessageUtil {

    private MessageUtil() {
    }

    public static void send(@NotNull CommandSender sender, @NotNull Component message) {
        Platforms.current().sendMessage(sender, message);
    }

    public static void broadcast(@NotNull Component message) {
        Platforms.current().broadcast(message);
    }

    public static void joinMessage(@NotNull PlayerJoinEvent event, @NotNull Component message) {
        Platforms.current().setJoinMessage(event, message);
    }

    public static void quitMessage(@NotNull PlayerQuitEvent event, @NotNull Component message) {
        Platforms.current().setQuitMessage(event, message);
    }

    public static void deathMessage(@NotNull PlayerDeathEvent event, @Nullable Component message) {
        Platforms.current().setDeathMessage(event, message);
    }
}
