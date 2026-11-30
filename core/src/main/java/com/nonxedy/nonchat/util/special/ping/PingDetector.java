package com.nonxedy.nonchat.util.special.ping;

import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import com.nonxedy.nonchat.Nonchat;
import com.nonxedy.nonchat.util.chat.filters.LinkDetector;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Utility for detecting and replacing ping placeholders in chat messages
 * Similar to ItemDetector but for [ping] placeholders
 */
public class PingDetector {
    // Pattern to match the [ping] placeholder
    private static final Pattern PING_PATTERN = Pattern.compile("\\[ping\\]", Pattern.CASE_INSENSITIVE);

    /**
     * Parses the whole text once, with formatting and link detection, and then
     * replaces [ping] placeholders with colored ping values.
     *
     * @param player The player whose ping to check
     * @param text The message text to process
     * @return Component with ping placeholders converted to colored values
     */
    public static Component processPingPlaceholders(Player player, String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        return replacePingPlaceholders(player, LinkDetector.makeLinksClickable(text, player));
    }

    /**
     * Replaces [ping] placeholders in an already parsed message.
     * Working on the parsed component keeps colors, decorations and MiniMessage tags
     * that span a placeholder intact, because the message is never split before parsing.
     *
     * @param player The player whose ping to check
     * @param message The parsed message
     * @return The message with ping placeholders replaced, or unchanged when ping placeholders are disabled
     */
    public static Component replacePingPlaceholders(Player player, Component message) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("nonchat");
        if (!(plugin instanceof Nonchat nonchatPlugin)) {
            return message;
        }

        boolean globalEnabled = nonchatPlugin.getConfig().getBoolean("interactive-placeholders.enabled", true);
        boolean pingEnabled = nonchatPlugin.getConfig().getBoolean("interactive-placeholders.ping-enabled", true);

        if (!globalEnabled || !pingEnabled) {
            return message;
        }

        String pingFormat = nonchatPlugin.getConfig().getString("interactive-placeholders.ping-format", "{ping}ms");
        Component pingComponent = createPingComponent(player.getPing(), pingFormat);

        return message.replaceText(TextReplacementConfig.builder()
                .match(PING_PATTERN)
                .replacement(pingComponent)
                .build());
    }

    private static Component createPingComponent(int ping, String pingFormat) {
        NamedTextColor color;
        if (ping < 100) {
            color = NamedTextColor.GREEN; // Good
        } else if (ping < 300) {
            color = NamedTextColor.GOLD; // Medium
        } else {
            color = NamedTextColor.RED; // Bad
        }

        return Component.text(pingFormat.replace("{ping}", String.valueOf(ping))).color(color);
    }
}
