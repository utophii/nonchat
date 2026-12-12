package com.nonxedy.nonchat.platform.spigot;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ObjectComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.object.PlayerHeadObjectContents;
import net.kyori.adventure.text.renderer.TranslatableComponentRenderer;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.json.JSONOptions;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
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
