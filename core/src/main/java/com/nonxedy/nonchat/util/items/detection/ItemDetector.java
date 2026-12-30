package com.nonxedy.nonchat.util.items.detection;

import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import com.nonxedy.nonchat.Nonchat;
import com.nonxedy.nonchat.api.InteractivePlaceholder;
import com.nonxedy.nonchat.util.InteractivePlaceholderManager;
import com.nonxedy.nonchat.util.chat.filters.LinkDetector;
import com.nonxedy.nonchat.util.items.display.ItemDisplayUtil;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;

/**
 * Utility for detecting and replacing item placeholders in chat messages
 * Uses client-side localization for proper translation
 */
public class ItemDetector {
    // Pattern to match the [item] placeholder
    private static final Pattern ITEM_PATTERN = Pattern.compile("\\[item\\]", Pattern.CASE_INSENSITIVE);

    /**
     * Parses the whole text once, with formatting and link detection, and then
     * replaces [item] placeholders with clickable, hoverable item information
     * with client-side localization.
     *
     * @param player The player who sent the message
     * @param text The message text to process
     * @return Component with item placeholders converted to hoverable text
     */
    public static Component processItemPlaceholders(Player player, String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        return replaceItemPlaceholders(player, LinkDetector.makeLinksClickable(text, player));
    }

    /**
     * Replaces [item] placeholders in an already parsed message.
     * Working on the parsed component keeps colors, decorations and MiniMessage tags
     * that span a placeholder intact, because the message is never split before parsing.
     *
     * @param player The player who sent the message
     * @param message The parsed message
     * @return The message with item placeholders replaced, or unchanged when item placeholders are disabled
     */
    public static Component replaceItemPlaceholders(Player player, Component message) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("nonchat");
        if (plugin instanceof Nonchat nonchatPlugin) {
            boolean globalEnabled = nonchatPlugin.getConfig().getBoolean("interactive-placeholders.enabled", true);
            boolean itemEnabled = nonchatPlugin.getConfig().getBoolean("interactive-placeholders.item-enabled", true);

            if (!globalEnabled || !itemEnabled) {
                return message;
            }

            InteractivePlaceholderManager manager = nonchatPlugin.getPlaceholderManager();
            if (manager != null) {
                String name = nonchatPlugin.getConfig()
                        .getString("interactive-placeholders.custom-placeholders.item.placeholder", "item");
                InteractivePlaceholder placeholder = manager.getUsablePlaceholder(player, name);
                if (placeholder == null) {
                    return message;
                }
                Pattern pattern = name.equalsIgnoreCase("item") ? ITEM_PATTERN
                        : Pattern.compile("\\[" + Pattern.quote(name) + "\\]", Pattern.CASE_INSENSITIVE);
                return message.replaceText(TextReplacementConfig.builder()
                        .match(pattern)
                        .replacement(matched -> placeholder.process(player))
                        .build());
            }
        }

        // Built per match, so messages without [item] never touch the inventory
        return message.replaceText(TextReplacementConfig.builder()
                .match(ITEM_PATTERN)
                .replacement(matched -> ItemDisplayUtil.createBracketedItemComponent(
                        player.getInventory().getItemInMainHand()))
                .build());
    }
}
