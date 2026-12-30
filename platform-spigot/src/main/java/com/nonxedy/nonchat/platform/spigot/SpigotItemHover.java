package com.nonxedy.nonchat.platform.spigot;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.event.HoverEvent.ShowItem;
import net.kyori.adventure.text.serializer.gson.GsonDataComponentValue;

/** Builds the display components available through Spigot's public item API. */
final class SpigotItemHover {
    private final Map<Key, GsonDataComponentValue> components = new HashMap<>();

    static @Nullable HoverEvent<ShowItem> create(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || meta.isHideTooltip()) {
            return null;
        }
        SpigotItemHover preview = new SpigotItemHover();
        preview.addDisplay(meta);
        Key type = Key.key(item.getType().getKey().toString());
        return HoverEvent.showItem(type, item.getAmount(), preview.components);
    }

    private void addDisplay(ItemMeta meta) {
        if (meta.hasDisplayName()) {
            put("custom_name", BungeeComponents.itemText(meta.getDisplayName()));
        }
        if (meta.hasItemName()) {
            put("item_name", BungeeComponents.itemText(meta.getItemName()));
        }
        if (meta.hasTooltipStyle()) {
            put("tooltip_style", new JsonPrimitive(meta.getTooltipStyle().toString()));
        }
        if (meta.hasRarity()) {
            put("rarity", new JsonPrimitive(meta.getRarity().name().toLowerCase(Locale.ROOT)));
        }
        if (meta.hasLore() && !meta.hasItemFlag(ItemFlag.HIDE_LORE)) {
            JsonArray lore = new JsonArray();
            meta.getLore().forEach(line -> lore.add(BungeeComponents.itemText(line)));
            put("lore", lore);
        }
        if (meta.hasEnchants() && !meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS)
                && !meta.hasItemFlag(ItemFlag.HIDE_ENCHANTMENTS)) {
            put("enchantments", enchantments(meta.getEnchants()));
        }
        if (meta instanceof EnchantmentStorageMeta book && book.hasStoredEnchants()
                && !meta.hasItemFlag(ItemFlag.HIDE_STORED_ENCHANTMENTS)) {
            put("stored_enchantments", enchantments(book.getStoredEnchants()));
        }
        if (meta.isUnbreakable() && !meta.hasItemFlag(ItemFlag.HIDE_UNBREAKABLE)) {
            put("unbreakable", new JsonObject());
        }
        // Avoid displaying vanilla stats in place of custom modifiers.
        if (meta.hasAttributeModifiers() || meta.hasItemFlag(ItemFlag.HIDE_ATTRIBUTES)
                || meta.hasItemFlag(ItemFlag.HIDE_ATTRIBUTE_MODIFIERS)) {
            JsonArray hidden = new JsonArray();
            hidden.add("minecraft:attribute_modifiers");
            JsonObject display = new JsonObject();
            display.add("hidden_components", hidden);
            put("tooltip_display", display);
        }
    }

    private static JsonObject enchantments(Map<Enchantment, Integer> enchantments) {
        JsonObject levels = new JsonObject();
        enchantments.forEach((enchantment, level) -> levels.addProperty(enchantment.getKey().toString(), level));
        return levels;
    }

    private void put(String key, JsonElement value) {
        components.put(Key.key(key), GsonDataComponentValue.gsonDataComponentValue(value));
    }
}