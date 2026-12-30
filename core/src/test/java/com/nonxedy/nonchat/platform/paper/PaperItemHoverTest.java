package com.nonxedy.nonchat.platform.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;
import com.nonxedy.nonchat.network.ProxyPacket;
import com.nonxedy.nonchat.network.ProxyPacket.ChannelMessage;
import com.nonxedy.nonchat.network.ProxyPacketCodec;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.DataComponentValue;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.event.HoverEvent.ShowItem;
import net.kyori.adventure.text.serializer.gson.GsonDataComponentValue;

class PaperItemHoverTest {
    @Test
    void keepsTooltipComponentsAcrossServersWithoutSharingPrivateDataOrWear() throws IOException {
        Map<Key, DataComponentValue> tooltip = Map.of(
                Key.key("custom_name"), value("""
                        {"text":"Helmet","color":"red","italic":false}"""),
                Key.key("lore"), value("""
                        [{"text":"Armor +4","font":"demo:icons"}]"""),
                Key.key("enchantments"), value("""
                        {"demo:thrive":5,"minecraft:protection":10}"""),
                Key.key("tooltip_style"), value("\"demo:fallen_angel\""),
                Key.key("tooltip_display"), value("""
                        {"hidden_components":["minecraft:attribute_modifiers"]}"""));
        var data = new HashMap<>(tooltip);
        data.put(Key.key("custom_data"), value("""
                {"PublicBukkitValues":{"demo:private":"secret"}}"""));
        data.put(Key.key("container"), value("[]"));
        data.put(Key.key("damage"), value("12"));
        data.put(Key.key("max_damage"), value("407"));
        ShowItem original = ShowItem.showItem(Key.key("netherite_helmet"), 1, data);
        ShowItem preview = PaperPlatform.tooltipData(original);
        assertEquals(tooltip, preview.dataComponents());
        assertEquals(data, original.dataComponents());

        Component message = Component.text("[Helmet]").hoverEvent(HoverEvent.showItem(preview));
        ChannelMessage payload = new ChannelMessage(UUID.randomUUID(), "Player", "global", message, "[item]", null);
        ProxyPacket packet = new ProxyPacket(UUID.randomUUID(), UUID.randomUUID(), null, 0, "lobby", payload);
        assertEquals(packet, ProxyPacketCodec.decode(ProxyPacketCodec.encode(packet)));
    }

    @Test
    void keepsStoredEnchantmentsAndRemovedDefaultAttributes() {
        ShowItem book = ShowItem.showItem(Key.key("enchanted_book"), 2, Map.of(
                Key.key("stored_enchantments"), value("""
                        {"minecraft:mending":1}"""),
                Key.key("attribute_modifiers"), DataComponentValue.removed(),
                Key.key("written_book_content"), value("{}")));
        ShowItem preview = PaperPlatform.tooltipData(book);
        assertEquals(book.item(), preview.item());
        assertEquals(2, preview.count());
        assertTrue(preview.dataComponents().containsKey(Key.key("stored_enchantments")));
        assertEquals(DataComponentValue.removed(), preview.dataComponents().get(Key.key("attribute_modifiers")));
        assertFalse(preview.dataComponents().containsKey(Key.key("written_book_content")));
    }

    private static DataComponentValue value(String json) {
        return GsonDataComponentValue.gsonDataComponentValue(JsonParser.parseString(json));
    }
}
