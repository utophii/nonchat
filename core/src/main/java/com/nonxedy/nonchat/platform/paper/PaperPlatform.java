package com.nonxedy.nonchat.platform.paper;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

import org.bukkit.Bukkit;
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
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ObjectComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.event.HoverEvent.ShowItem;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;

public final class PaperPlatform implements ServerPlatform {
    // Chat recipients can inspect the whole payload, including plugin data and container contents.
    private static final Set<Key> TOOLTIP_COMPONENTS = Set.of(
            Key.key("custom_name"), Key.key("item_name"), Key.key("lore"), Key.key("rarity"),
            Key.key("tooltip_style"), Key.key("tooltip_display"), Key.key("enchantments"),
            Key.key("stored_enchantments"), Key.key("attribute_modifiers"), Key.key("unbreakable"),
            Key.key("trim"), Key.key("dyed_color"), Key.key("potion_contents"), Key.key("potion_duration_scale"),
            Key.key("suspicious_stew_effects"), Key.key("instrument"), Key.key("jukebox_playable"));

    @Override
    public String name() {
        return "Paper";
    }

    @Override
    public @Nullable String incompatibilityReason() {
        return Platforms.isPaper() ? null : "This jar requires Paper. On Spigot, install nonchat-spigot-<version>.jar.";
    }

    @Override
    public void sendMessage(CommandSender to, Component message) {
        to.sendMessage(message);
    }

    @Override
    public void broadcast(Component message) {
        Bukkit.broadcast(message);
    }

    @Override
    public void sendActionBar(Player to, Component message) {
        to.sendActionBar(message);
    }

    @Override
    public void showTitle(Player to, Component title, Component subtitle, int fadeIn, int stay, int fadeOut) {
        // Paper 1.21.6 ships Adventure 4.23, before the overload taking three tick counts.
        Title.Times times = Title.Times.times(Ticks.duration(fadeIn), Ticks.duration(stay), Ticks.duration(fadeOut));
        to.showTitle(Title.title(title, subtitle, times));
    }

    @Override
    public MentionBossBar showBossBar(Player to, Component name, float progress, BossBar.Color color, BossBar.Overlay overlay) {
        BossBar bar = BossBar.bossBar(name, progress, color, overlay);
        to.showBossBar(bar);
        return () -> {
            if (to.isOnline()) {
                to.hideBossBar(bar);
            }
        };
    }

    @Override
    public void setJoinMessage(PlayerJoinEvent event, Component message) {
        event.joinMessage(message);
    }

    @Override
    public void setQuitMessage(PlayerQuitEvent event, Component message) {
        event.quitMessage(message);
    }

    @Override
    public void setDeathMessage(PlayerDeathEvent event, @Nullable Component message) {
        event.deathMessage(message);
    }

    @Override
    public void setDisplayText(TextDisplay display, Component text) {
        display.text(text);
    }

    @Override
    public @Nullable Component customName(Entity entity) {
        return entity.customName();
    }

    @Override
    public @Nullable Component displayName(ItemMeta meta) {
        return !meta.hasDisplayName() && meta.hasItemName() ? meta.itemName() : meta.displayName();
    }

    @Override
    public @Nullable List<Component> lore(ItemMeta meta) {
        return meta.lore();
    }

    @Override
    public HoverEvent<ShowItem> itemHover(ItemStack item) {
        return item.asHoverEvent(PaperPlatform::tooltipData);
    }

    static ShowItem tooltipData(ShowItem item) {
        var components = new HashMap<>(item.dataComponents());
        components.keySet().retainAll(TOOLTIP_COMPONENTS);
        return item.dataComponents(components);
    }

    @Override
    public Locale locale(Player player) {
        return player.locale();
    }

    @Override
    public String pluginVersion(Plugin plugin) {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public Listener createChatListener(IMessageHandler handler) {
        return new PaperChatListener(handler);
    }

    @Override
    public Optional<Listener> createAsyncTabCompleteListener(BooleanSupplier enabled) {
        return Optional.of(new PaperAsyncTabCompleteListener(enabled));
    }

    @Override
    public boolean isCommandCompletion(TabCompleteEvent event) {
        return event.isCommand();
    }

    @Override
    public boolean supportsObjectComponents() {
        try {
            MethodHandles.publicLookup().findStatic(Component.class, "object",
                    MethodType.methodType(ObjectComponent.class, ObjectContents.class));
            return true;
        } catch (NoClassDefFoundError | NoSuchMethodException | IllegalAccessException e) {
            return false;
        }
    }
}
