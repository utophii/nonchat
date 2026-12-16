package com.nonxedy.nonchat.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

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
    // Version, three present UUIDs and the timestamp precede the origin string.
    private static final int ORIGIN_OFFSET = 1 + 3 * (1 + 2 * Long.BYTES) + Long.BYTES;
    private static final String ORIGIN = "lobby-1";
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
    void discoversTheBackendThroughGetServer() throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(ProxyPacketCodec.getServer()));
        assertEquals("GetServer", in.readUTF());
        assertEquals(0, in.available());
        assertEquals(ORIGIN, ProxyPacketCodec.readServerName(serverResponse(ORIGIN)));
        assertNull(ProxyPacketCodec.receive(serverResponse(ORIGIN)));
        assertNull(ProxyPacketCodec.readServerName(ProxyPacketCodec.forward(packet(new Lookup("Player")))));
        byte[] response = serverResponse(ORIGIN);
        assertThrows(IOException.class, () -> ProxyPacketCodec.readServerName(Arrays.copyOf(response, response.length + 1)));
        assertThrows(IOException.class, () -> ProxyPacketCodec.readServerName(ProxyPacketCodec.getServer()));
    }

    @Test
    void broadcastsChannelMessagesAndTargetsRequestedAcknowledgements() throws IOException {
        ChannelMessage channel = new ChannelMessage(PLAYER, "Sender", "global", MESSAGE, "hello", null);
        assertForwarded(packet(channel, null), "Forward", "ONLINE");
        ProxyPacket request = assertForwarded(packet(channel), "Forward", "ONLINE");
        assertForwarded(request.response(UUID.randomUUID(), new Receipt("delivered", null)), "Forward", ORIGIN);
    }

    @Test
    void targetsBothLegsOfPlayerLookup() throws IOException {
        ProxyPacket request = assertForwarded(packet(new Lookup("Player")), "ForwardToPlayer", "Player");
        assertForwarded(request.response(UUID.randomUUID(), new Found(PLAYER, "Player")), "Forward", ORIGIN);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void returnsEditedPrivateMessagesOnlyToTheOriginatingBackend(boolean console) throws IOException {
        PrivateMessage message = new PrivateMessage(console ? null : PLAYER, console ? "Console" : "Sender",
                UUID.randomUUID(), "Target", Component.text("Before edit"), false, false);
        ProxyPacket request = assertForwarded(packet(message), "ForwardToPlayer", "Target");
        ProxyPacket response = request.response(request.destination(), new Receipt("delivered", MESSAGE));
        ProxyPacket received = assertForwarded(response, "Forward", ORIGIN);
        assertEquals(request.id(), received.id());
        assertEquals(request.destination(), received.source());
        assertEquals(request.source(), received.destination());
        assertEquals(MESSAGE, ((Receipt) received.payload()).message());
        assertForwarded(request.response(request.destination(), new Receipt("cancelled", null)), "Forward", ORIGIN);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "ALL", "ONLINE", "all", "OnLiNe"})
    void neverFallsBackToBroadcastForMissingOrReservedOrigins(String origin) {
        if (origin != null) {
            assertThrows(IOException.class, () -> ProxyPacketCodec.readServerName(serverResponse(origin)));
        }
        assertThrows(IOException.class, () -> ProxyPacketCodec.forward(packet(new Receipt("delivered", MESSAGE), origin)));
        assertThrows(IOException.class, () -> ProxyPacketCodec.forward(packet(new PrivateMessage(
                null, "Console", PLAYER, "Target", MESSAGE, false, false), origin)));
    }

    @Test
    void rejectsBroadcastRoutesOnIncomingPrivateMessages() throws IOException {
        PrivateMessage message = new PrivateMessage(null, "Console", PLAYER, "Target", MESSAGE, false, false);
        byte[] bytes = ProxyPacketCodec.encode(packet(message, "lobby1"));
        byte[] broadcast = "ONLINE".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(broadcast, 0, bytes, ORIGIN_OFFSET + Short.BYTES, broadcast.length);
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(bytes));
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
        version[0] = 2;
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(version));
        byte[] type = ProxyPacketCodec.encode(packet(new Lookup("Player")));
        type[ORIGIN_OFFSET + Short.BYTES + ORIGIN.length()] = 100;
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
        ProxyPacket longRoute = packet(new Receipt("delivered", MESSAGE), "x".repeat(17_000));
        assertThrows(IOException.class, () -> ProxyPacketCodec.forward(longRoute));
        assertThrows(IOException.class, () -> ProxyPacketCodec.decode(new byte[ProxyPacketCodec.MAX_PAYLOAD_BYTES + 1]));
    }

    private static ProxyPacket packet(Payload payload) {
        return packet(payload, ORIGIN);
    }

    private static ProxyPacket packet(Payload payload, String origin) {
        return new ProxyPacket(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                System.currentTimeMillis(), origin, payload);
    }

    private static byte[] serverResponse(String name) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeUTF("GetServer");
        out.writeUTF(name);
        return bytes.toByteArray();
    }

    private static ProxyPacket assertForwarded(ProxyPacket packet, String command, String target) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(ProxyPacketCodec.forward(packet)));
        assertEquals(command, in.readUTF());
        assertEquals(target, in.readUTF());
        ProxyPacket received = ProxyPacketCodec.receive(in.readAllBytes());
        assertEquals(packet, received);
        return received;
    }
}
