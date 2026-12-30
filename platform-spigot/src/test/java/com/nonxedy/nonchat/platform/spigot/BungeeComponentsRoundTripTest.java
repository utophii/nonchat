package com.nonxedy.nonchat.platform.spigot;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.json.JSONOptions;
import net.md_5.bungee.chat.ChatVersion;
import net.md_5.bungee.chat.VersionedComponentSerializer;

class BungeeComponentsRoundTripTest {
    private static final GsonComponentSerializer JSON = GsonComponentSerializer.builder()
            .options(JSONOptions.byDataVersion().at(4671)).build();
    private static final VersionedComponentSerializer BUNGEE =
            VersionedComponentSerializer.forVersion(ChatVersion.V1_21_5);

    @Test
    void detectsServerCapabilities() {
        assertEquals(!Boolean.getBoolean("spigot.legacyChat"), new SpigotPlatform().supportsObjectComponents());
    }

    @Test
    void preservesModernItemHoversInChatAndTranslationArguments() {
        Component helmet = JSON.deserialize("""
                {"text":"Helmet","hover_event":{"action":"show_item","id":"minecraft:netherite_helmet",
                  "components":{"minecraft:tooltip_style":"demo:fallen_angel",
                    "minecraft:custom_name":{"text":"Helmet","color":"red"},
                    "minecraft:lore":[{"text":"Armor +4","font":"demo:icons"}],
                    "minecraft:enchantments":{"demo:thrive":5,"minecraft:protection":10},
                    "minecraft:tooltip_display":{"hidden_components":["minecraft:attribute_modifiers"]}}}}
                """);
        Component stack = JSON.deserialize("""
                {"text":"Stone","hover_event":{"action":"show_item","id":"minecraft:stone","count":32}}
                """);
        roundTrips(helmet);
        roundTrips(Component.text("Look ").append(helmet).appendSpace().append(stack));
        roundTrips(Component.translatable("chat.type.text", Component.text("Sam"), helmet));
    }

    @Test
    void preservesRemoteHeadsOrSubstitutesTextOnOlderServers() {
        Component head = Component.object(ObjectContents.playerHead().name("Notch").build());
        Component incoming = messageWithHead(head);
        Component expected = Boolean.getBoolean("spigot.legacyChat")
                ? messageWithHead(Component.text("[Notch]", NamedTextColor.GOLD))
                : incoming;
        assertEquals(expected, JSON.deserialize(BUNGEE.toString(BungeeComponents.toBungee(incoming))));
    }

    private static Component messageWithHead(Component head) {
        return Component.text("From ").append(head).appendSpace().append(Component.text("hello"))
                .hoverEvent(head).clickEvent(ClickEvent.suggestCommand("/msg Notch "));
    }

    @Test
    void fallsBackForTexturesThatBungeeCannotCarry() {
        Component head = Component.object(ObjectContents.playerHead().texture(Key.key("custom", "skins/test")).build());
        assertEquals("§6[custom:skins/test]", BungeeComponents.toLegacy(head));
    }

    static Stream<Component> components() {
        Component text = Component.text("hello");
        Component rich = Component.text("link", TextColor.color(0x43abe1), TextDecoration.BOLD);
        Stream<Component> messages = Stream.of(
                text,
                rich,
                MiniMessage.miniMessage().deserialize("<gradient:red:blue>Chat</gradient>"),
                text.clickEvent(ClickEvent.openUrl("https://example.org")),
                text.clickEvent(ClickEvent.runCommand("/channel list")),
                text.clickEvent(ClickEvent.suggestCommand("/msg Bob ")),
                text.clickEvent(ClickEvent.copyToClipboard("copy me")),
                text.hoverEvent(Component.text("player", NamedTextColor.RED).append(rich)),
                Component.translatable("chat.type.text", text, rich),
                Component.translatable("item.minecraft.diamond"),
                text.shadowColor(ShadowColor.shadowColor(0x80445566)).font(Key.key("nonchat", "test")),
                text.insertion("insert this"),
                Component.keybind("key.jump"),
                text.append(rich.hoverEvent(text).clickEvent(ClickEvent.runCommand("/me hello")))
                        .append(Component.text("!", NamedTextColor.GREEN)));
        if (Boolean.getBoolean("spigot.legacyChat")) {
            return messages;
        }
        return Stream.concat(messages, Stream.of(
                Component.object(ObjectContents.playerHead().name("Notch").build()),
                Component.object(ObjectContents.playerHead().id(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")).build())));
    }

    @ParameterizedTest
    @MethodSource("components")
    void roundTrips(Component component) {
        String actual = BUNGEE.toString(BungeeComponents.toBungee(component));
        // MiniMessage gradients are virtual components until they are serialized.
        assertEquals(JSON.serializeToTree(component), JSON.serializeToTree(JSON.deserialize(actual)));
    }
}
