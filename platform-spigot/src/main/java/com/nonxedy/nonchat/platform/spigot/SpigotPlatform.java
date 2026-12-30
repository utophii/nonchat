package com.nonxedy.nonchat.platform.spigot;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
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
import com.nonxedy.nonchat.platform.MentionBossBar;
import com.nonxedy.nonchat.platform.Platforms;
import com.nonxedy.nonchat.platform.ServerPlatform;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.chat.ComponentSerializer;

public final class SpigotPlatform implements ServerPlatform {
    @Override
    public String name() {
        return "Spigot";
    }

    @Override
    public @Nullable String incompatibilityReason() {
        if (Platforms.isPaper()) {
            return "This jar is for Spigot. On Paper and its forks, install nonchat-<version>.jar.";
        }
        try {
            ComponentSerializer.class.getMethod("deserialize", String.class);
            return null;
        } catch (NoSuchMethodException | LinkageError e) {
            return "This server lacks the required Spigot chat API. Install a supported Spigot build.";
        }
    }

    @Override
    public void sendMessage(CommandSender to, Component message) {
        to.spigot().sendMessage(BungeeComponents.toBungee(message));
    }

    @Override
    public void broadcast(Component message) {
        BaseComponent converted = BungeeComponents.toBungee(message);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission(Server.BROADCAST_CHANNEL_USERS)) {
                player.spigot().sendMessage(converted);
            }
        }
        Bukkit.getConsoleSender().spigot().sendMessage(converted);
    }

    @Override
    public void sendActionBar(Player to, Component message) {
        to.spigot().sendMessage(ChatMessageType.ACTION_BAR, BungeeComponents.toBungee(message));
    }

    @Override
    public void showTitle(Player to, Component title, Component subtitle, int fadeIn, int stay, int fadeOut) {
        to.sendTitle(BungeeComponents.toLegacy(title), BungeeComponents.toLegacy(subtitle), fadeIn, stay, fadeOut);
    }

    @Override
    public MentionBossBar showBossBar(Player to, Component name, float progress, BossBar.Color color, BossBar.Overlay overlay) {
        var bar = Bukkit.createBossBar(BungeeComponents.toLegacy(name), mapColor(color), mapOverlay(overlay));
        bar.setProgress(progress);
        bar.addPlayer(to);
        return bar::removeAll;
    }

    static BarColor mapColor(BossBar.Color color) {
        return switch (color) {
            case PINK -> BarColor.PINK;
            case BLUE -> BarColor.BLUE;
            case RED -> BarColor.RED;
            case GREEN -> BarColor.GREEN;
            case YELLOW -> BarColor.YELLOW;
            case PURPLE -> BarColor.PURPLE;
            case WHITE -> BarColor.WHITE;
        };
    }

    static BarStyle mapOverlay(BossBar.Overlay overlay) {
        return switch (overlay) {
            case PROGRESS -> BarStyle.SOLID;
            case NOTCHED_6 -> BarStyle.SEGMENTED_6;
            case NOTCHED_10 -> BarStyle.SEGMENTED_10;
            case NOTCHED_12 -> BarStyle.SEGMENTED_12;
            case NOTCHED_20 -> BarStyle.SEGMENTED_20;
        };
    }

    @Override
    public void setJoinMessage(PlayerJoinEvent event, Component message) {
        event.setJoinMessage(BungeeComponents.toLegacy(message));
    }

    @Override
    public void setQuitMessage(PlayerQuitEvent event, Component message) {
        event.setQuitMessage(BungeeComponents.toLegacy(message));
    }

    @Override
    public void setDeathMessage(PlayerDeathEvent event, @Nullable Component message) {
        event.setDeathMessage(message == null ? null : BungeeComponents.toLegacy(message));
    }

    @Override
    public void setDisplayText(TextDisplay display, Component text) {
        display.setText(BungeeComponents.toLegacy(text));
    }

    @Override
    public @Nullable Component customName(Entity entity) {
        String name = entity.getCustomName();
        return name == null ? null : BungeeComponents.fromLegacy(name);
    }

    @Override
    public @Nullable Component displayName(ItemMeta meta) {
        if (meta.hasDisplayName()) {
            return BungeeComponents.fromLegacy(meta.getDisplayName());
        }
        return meta.hasItemName() ? BungeeComponents.fromLegacy(meta.getItemName()) : null;
    }

    @Override
    public @Nullable List<Component> lore(ItemMeta meta) {
        List<String> lore = meta.getLore();
        return lore == null ? null : lore.stream().map(BungeeComponents::fromLegacy).toList();
    }

    @Override
    public @Nullable HoverEvent<HoverEvent.ShowItem> itemHover(ItemStack item) {
        return SpigotItemHover.create(item);
    }

    @Override
    public Locale locale(Player player) {
        return Locale.forLanguageTag(player.getLocale().replace('_', '-'));
    }

    @Override
    public String pluginVersion(Plugin plugin) {
        return plugin.getDescription().getVersion();
    }

    @Override
    public Listener createChatListener(IMessageHandler handler) {
        return new SpigotChatListener(handler);
    }

    @Override
    public Optional<Listener> createAsyncTabCompleteListener(BooleanSupplier enabled) {
        return Optional.empty();
    }

    @Override
    public boolean isCommandCompletion(TabCompleteEvent event) {
        return event.getBuffer().startsWith("/");
    }

    @Override
    public boolean supportsObjectComponents() {
        return BungeeComponents.SUPPORTS_OBJECTS;
    }
}
