package com.nonxedy.nonchat.util.items.display;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import com.nonxedy.nonchat.platform.Platforms;
import com.nonxedy.nonchat.util.items.localization.ItemLocalizationUtil;
import com.nonxedy.nonchat.util.lang.TranslationUtil;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * Utility class for creating item displays in chat with client-side localization
 */
public class ItemDisplayUtil {

    /**
     * Creates a component with item display attached
     * @param item The item to display
     * @param format The format string to use
     * @return Component with hover event containing item information
     */
    public static Component createItemComponent(ItemStack item, String format) {
        if (item == null) {
            return Component.text("No item");
        }
        
        Component itemComponent = ItemLocalizationUtil.createTranslatableItemComponent(item);
        return itemComponent.hoverEvent(createItemHoverEvent(item));
    }
    
    /**
     * Creates a formatted item component with brackets for chat display
     * Uses client-side translation for proper localization
     * @param item The item to display
     * @return Component with item name in brackets and hover event
     */
    public static Component createBracketedItemComponent(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            // Use translation utility for "No item" text
            Component noItemComponent = TranslationUtil.getNoItemComponent();
            return Component.text("[")
                .append(noItemComponent)
                .append(Component.text("]"))
                .color(NamedTextColor.GRAY);
        }
        
        // Check if item has custom display name with formatting
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            // Use the original item display name component (preserving custom colors)
            Component displayNameComponent = Platforms.current().displayName(item.getItemMeta());
            
            // Create bracketed component with custom name
            Component itemComponent = Component.text("[")
                .append(displayNameComponent)
                .append(Component.text("]"))
                .hoverEvent(createItemHoverEvent(item));
            
            return itemComponent;
        } else {
            // Use translatable component for automatic client-side localization
            Component translatableComponent = ItemLocalizationUtil.createTranslatableItemComponent(item);
            
            Component itemComponent = Component.text("[")
                .append(translatableComponent)
                .append(Component.text("]"))
                .color(NamedTextColor.WHITE)
                .hoverEvent(createItemHoverEvent(item));
            
            return itemComponent;
        }
    }
    
    public static @Nullable HoverEvent<HoverEvent.ShowItem> createItemHoverEvent(ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return null;
        }
        // Minecraft limits hover stacks to 1..99 items, even if a plugin allows larger stacks.
        if (item.getAmount() > 99) {
            item = item.clone();
            item.setAmount(1);
        }
        return Platforms.current().itemHover(item);
    }

    /**
     * Gets the display name of an item (fallback method)
     * @param item The item to get name for
     * @return Item display name or formatted material name if no display name
     */
    public static String getItemName(ItemStack item) {
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return PlainTextComponentSerializer.plainText()
                .serialize(Platforms.current().displayName(item.getItemMeta()));
        } else {
            return formatMaterialName(item.getType().name());
        }
    }
    
    /**
     * Formats a material name to be more readable (fallback)
     * @param materialName The material name to format
     * @return Formatted material name
     */
    private static String formatMaterialName(String materialName) {
        String[] words = materialName.toLowerCase().split("_");
        StringBuilder result = new StringBuilder();
        
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                result.append(" ");
            }
            // Capitalize first letter of each word
            if (words[i].length() > 0) {
                result.append(Character.toUpperCase(words[i].charAt(0)));
                if (words[i].length() > 1) {
                    result.append(words[i].substring(1));
                }
            }
        }
        
        return result.toString();
    }
    
    /**
     * Extracts item information for display
     * @param player The player to get held item from
     * @return The formatted item text for display
     */
    public static Component getHeldItemInfo(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        return createItemComponent(item, "&6[Item: &r{item}&6]");
    }
}
