package com.nonxedy.nonchat.platform;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.TabCompleteEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import com.nonxedy.nonchat.api.IMessageHandler;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;

/** Server APIs that differ between Paper and Spigot. Each distribution supplies one implementation. */
public interface ServerPlatform {
    String name();

    @Nullable String incompatibilityReason();

    void sendMessage(CommandSender to, Component message);

    void broadcast(Component message);

    void sendActionBar(Player to, Component message);

    void showTitle(Player to, Component title, Component subtitle, int fadeIn, int stay, int fadeOut);

    MentionBossBar showBossBar(Player to, Component name, float progress, BossBar.Color color, BossBar.Overlay overlay);

    void setJoinMessage(PlayerJoinEvent event, Component message);

    void setQuitMessage(PlayerQuitEvent event, Component message);

    void setDeathMessage(PlayerDeathEvent event, @Nullable Component message);

    void setDisplayText(TextDisplay display, Component text);

    @Nullable Component customName(Entity entity);

    @Nullable Component displayName(ItemMeta meta);

    @Nullable List<Component> lore(ItemMeta meta);

    @Nullable HoverEvent<HoverEvent.ShowItem> itemHover(ItemStack item);

    Locale locale(Player player);

    String pluginVersion(Plugin plugin);

    Listener createChatListener(IMessageHandler handler);

    Optional<Listener> createAsyncTabCompleteListener(BooleanSupplier enabled);

    boolean isCommandCompletion(TabCompleteEvent event);

    boolean supportsObjectComponents();
}
