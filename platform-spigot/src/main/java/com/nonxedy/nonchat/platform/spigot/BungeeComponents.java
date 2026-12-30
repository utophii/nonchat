package com.nonxedy.nonchat.platform.spigot;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ObjectComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.object.PlayerHeadObjectContents;
import net.kyori.adventure.text.renderer.TranslatableComponentRenderer;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.json.JSONOptions;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.TranslatableComponent;
import net.md_5.bungee.api.chat.hover.content.Content;
import net.md_5.bungee.chat.ComponentSerializer;

final class BungeeComponents {
    static final boolean SUPPORTS_OBJECTS = supportsObjects();
    // Both supported BungeeCord serializers understand the 1.21.11 event format.
    private static final GsonComponentSerializer JSON = GsonComponentSerializer.builder()
            .options(JSONOptions.byDataVersion().at(4671)).build();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('§').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final Set<Class<?>> REPORTED = ConcurrentHashMap.newKeySet();
    private static final Logger LOGGER = Logger.getLogger(BungeeComponents.class.getName());
    private static final HeadFallback HEAD_FALLBACK = new HeadFallback();

    private BungeeComponents() {}

    private static boolean supportsObjects() {
        try {
            Class.forName("net.md_5.bungee.api.chat.ObjectComponent", false, BungeeComponents.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    static BaseComponent toBungee(Component component) {
        try {
            String json = JSON.serialize(component);
            // Remote messages can contain heads even when the local tag resolver uses text.
            // R0.3 drops player objects and R0.4 discards texture keys in player profiles.
            if ((!SUPPORTS_OBJECTS && json.contains("\"player\":")) || json.contains("\"texture\":")) {
                json = JSON.serialize(HEAD_FALLBACK.render(component, SUPPORTS_OBJECTS));
            }
            if (json.contains("\"show_item\"")) {
                JsonElement tree = JsonParser.parseString(json);
                BaseComponent result = ComponentSerializer.deserialize(tree);
                restoreItemHovers(tree, result);
                return result;
            }
            return ComponentSerializer.deserialize(json);
        } catch (RuntimeException e) {
            if (REPORTED.add(e.getClass())) {
                LOGGER.log(Level.FINE, "Could not convert a chat component, using legacy text", e);
            }
            return TextComponent.fromLegacy(LEGACY.serialize(component));
        }
    }

    static String toLegacy(Component component) {
        // BungeeCord resolves translatable names using the server's English language file.
        return toBungee(component).toLegacyText();
    }

    static Component fromLegacy(String text) {
        return LEGACY.deserialize(text);
    }

    static JsonElement itemText(String text) {
        return JSON.serializeToTree(fromLegacy(text));
    }

    private static void restoreItemHovers(JsonElement source, BaseComponent target) {
        if (!source.isJsonObject()) return;
        JsonObject object = source.getAsJsonObject();
        JsonObject hover = object.getAsJsonObject("hover_event");
        if (hover != null && "show_item".equals(hover.get("action").getAsString())) {
            target.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new ItemContent(hover)));
        }
        restoreItemHovers(object.getAsJsonArray("extra"), target.getExtra());
        if (target instanceof TranslatableComponent translation) {
            restoreItemHovers(object.getAsJsonArray("with"), translation.getWith());
        }
    }

    private static void restoreItemHovers(JsonArray source, List<BaseComponent> targets) {
        if (source == null || targets == null || source.size() != targets.size()) return;
        for (int i = 0; i < targets.size(); i++) {
            restoreItemHovers(source.get(i), targets.get(i));
        }
    }

    // Bungee's built-in Item reads only legacy Count and tag. Its 1.21.5+ event writer
    // serializes the fields of a Content object directly into the hover event.
    private static final class ItemContent extends Content {
        private final String id;
        private final int count;
        private final JsonObject components;

        ItemContent(JsonObject hover) {
            id = hover.get("id").getAsString();
            count = hover.has("count") ? hover.get("count").getAsInt() : 1;
            components = hover.getAsJsonObject("components");
        }

        @Override
        public HoverEvent.Action requiredAction() {
            return HoverEvent.Action.SHOW_ITEM;
        }
    }

    /** Render children, translation arguments and hover text without translating the message. */
    private static final class HeadFallback extends TranslatableComponentRenderer<Boolean> {
        @Override
        protected Component renderObject(ObjectComponent component, Boolean supportsProfiles) {
            if (!(component.contents() instanceof PlayerHeadObjectContents head)
                    || (supportsProfiles && head.texture() == null)) {
                return super.renderObject(component, supportsProfiles);
            }
            String target = head.name();
            if (target == null && head.id() != null) {
                target = head.id().toString();
            }
            if (target == null) {
                target = head.texture() == null ? "?" : head.texture().asString();
            }
            Component text = Component.text("[" + target + "]").style(component.style())
                    .color(NamedTextColor.GOLD).children(component.children());
            return optionallyRenderChildrenAndStyle(text, supportsProfiles);
        }
    }
}
