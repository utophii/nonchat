package com.nonxedy.nonchat.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.nonxedy.nonchat.network.ProxyPacket.ChannelMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Found;
import com.nonxedy.nonchat.network.ProxyPacket.Lookup;
import com.nonxedy.nonchat.network.ProxyPacket.Payload;
import com.nonxedy.nonchat.network.ProxyPacket.PrivateMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Receipt;
import com.nonxedy.nonchat.util.special.mention.MentionNotifier.RenderedMention;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

class ProxyPacketCodecTest {
    private static final UUID PLAYER = UUID.randomUUID();
    private static final Component MESSAGE = Component.text("Hello Привет 😀", TextColor.color(0x84ffb8))
            .decorate(TextDecoration.BOLD).hoverEvent(Component.text("Hover text"))
            .clickEvent(ClickEvent.suggestCommand("/msg Sender "))
            .append(Component.translatable("item.minecraft.diamond"));

    static Stream<Payload> payloads() {
        return Stream.of(new Lookup("Player"), new Found(PLAYER, "Player"),
                new ChannelMessage(PLAYER, "Sender", "staff", MESSAGE, "Hello Привет 😀", null),
                new ChannelMessage(PLAYER, "Sender", "global", MESSAGE, "Hello @Player",
                        new RenderedMention("title:%player_name%|subtitle:%player_world%|stay:40",
                                Component.text("Sender"), Component.text("survival"))),
                new PrivateMessage(PLAYER, "Sender", UUID.randomUUID(), "Target", MESSAGE, true, true),
                new PrivateMessage(null, "Console", PLAYER, "Target", MESSAGE, false, false),
                new Receipt("delivered", MESSAGE), new Receipt("ignored-by-target", null));
    }

    @ParameterizedTest
    @MethodSource("payloads")
    void preservesPayloadAndInteractiveComponents(Payload payload) throws IOException {
        ProxyPacket packet = packet(payload);
        assertEquals(packet, ProxyPacketCodec.decode(ProxyPacketCodec.encode(packet)));
    }

    @Test
    void wrapsTheDocumentedBungeeForwardProtocolWithoutOfflineQueuing() throws IOException {
        ProxyPacket packet = packet(new Lookup("Player"));
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(ProxyPacketCodec.forward(packet, null)));
        assertEquals("Forward", in.readUTF());
        assertEquals("ONLINE", in.readUTF());
        assertEquals(packet, ProxyPacketCodec.receive(in.readAllBytes()));
    }

    @Test
    void targetsPrivateTrafficToThePlayersBackend() throws IOException {
        ProxyPacket packet = packet(new Lookup("Player"));
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(ProxyPacketCodec.forward(packet, "Player")));
        assertEquals("ForwardToPlayer", in.readUTF());
        assertEquals("Player", in.readUTF());
        assertEquals(packet, ProxyPacketCodec.receive(in.readAllBytes()));
    }

    @Test
    void ignoresOtherPluginsSubchannels() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new DataOutputStream(bytes).writeUTF("another:plugin");
        assertNull(ProxyPacketCodec.receive(bytes.toByteArray()));
    }

    @Test
    void rejectsTruncatedAndTrailingBytes() throws IOException {
        byte[] valid = ProxyPacketCodec.encode(packet(new Receipt("delivered", MESSAGE)));
        for (int length = 0; length < valid.length; length++) {
            byte[] truncated = Arrays.copyOf(valid, length);
            assertThrows(IOException.class, () -> ProxyPacketCodec.decode(truncated));
        }
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(Arrays.copyOf(valid, valid.length + 1)));
    }

    @Test
    void rejectsUnknownVersionsTypesAndMissingIdentities() throws IOException {
        byte[] version = ProxyPacketCodec.encode(packet(new Lookup("Player")));
        version[0] = 100;
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(version));
        byte[] type = ProxyPacketCodec.encode(packet(new Lookup("Player")));
        type[60] = 100;
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(type));
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(ProxyPacketCodec.encode(
                packet(new Found(null, "Player")))));
    }

    @Test
    void rejectsMalformedForwardLengthAndOversizedComponents() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeUTF(ProxyPacketCodec.SUBCHANNEL);
        out.writeShort(100);
        out.writeByte(1);
        assertThrows(IOException.class, () -> ProxyPacketCodec.receive(bytes.toByteArray()));
        Component huge = Component.text("x".repeat(ProxyPacketCodec.MAX_PAYLOAD_BYTES));
        assertThrows(IOException.class, () -> ProxyPacketCodec.encode(packet(new Receipt("delivered", huge))));
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(new byte[ProxyPacketCodec.MAX_PAYLOAD_BYTES + 1]));
    }

    private static ProxyPacket packet(Payload payload) {
        return new ProxyPacket(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                System.currentTimeMillis(), payload);
    }
}
