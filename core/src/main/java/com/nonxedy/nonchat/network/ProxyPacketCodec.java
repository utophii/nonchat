package com.nonxedy.nonchat.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;

import com.nonxedy.nonchat.network.ProxyPacket.ChannelMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Found;
import com.nonxedy.nonchat.network.ProxyPacket.Lookup;
import com.nonxedy.nonchat.network.ProxyPacket.Payload;
import com.nonxedy.nonchat.network.ProxyPacket.PrivateMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Receipt;
import com.nonxedy.nonchat.util.special.mention.MentionNotifier.RenderedMention;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

public final class ProxyPacketCodec {
    public static final String CHANNEL = "BungeeCord";
    public static final String SUBCHANNEL = "nonchat:messages";
    // Leave room for the proxy forwarding header within BungeeCord's packet limit.
    public static final int MAX_PAYLOAD_BYTES = 30_000;
    private static final int VERSION = 3;
    private static final String GET_SERVER = "GetServer";
    private static final GsonComponentSerializer JSON = GsonComponentSerializer.gson();

    private ProxyPacketCodec() {}

    public static byte[] getServer() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF(GET_SERVER);
        }
        return bytes.toByteArray();
    }

    public static String readServerName(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (!GET_SERVER.equals(in.readUTF())) {
                return null;
            }
            String name = requireServer(in.readUTF());
            if (in.available() != 0) {
                throw new IOException("Invalid GetServer response");
            }
            return name;
        }
    }

    private static String requireServer(String name) throws IOException {
        // Forward treats these names as broadcast instructions. Never use them as return addresses.
        if (name == null || name.isBlank() || "ALL".equalsIgnoreCase(name) || "ONLINE".equalsIgnoreCase(name)) {
            throw new IOException("Missing or reserved proxy server name");
        }
        return name;
    }

    public static byte[] encode(ProxyPacket packet) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(VERSION);
            writeUuid(out, packet.id());
            writeUuid(out, packet.source());
            writeUuid(out, packet.destination());
            out.writeLong(packet.createdAt());
            out.writeUTF(packet.originServer() == null && packet.payload() instanceof ChannelMessage
                    ? "" : requireServer(packet.originServer()));
            switch (packet.payload()) {
                case Lookup lookup -> {
                    out.writeByte(0);
                    out.writeUTF(lookup.name());
                }
                case Found found -> {
                    out.writeByte(1);
                    writeUuid(out, found.playerId());
                    out.writeUTF(found.name());
                }
                case ChannelMessage message -> {
                    out.writeByte(2);
                    writeUuid(out, message.senderId());
                    out.writeUTF(message.senderName());
                    out.writeUTF(message.channelId());
                    out.writeUTF(JSON.serialize(message.message()));
                    out.writeUTF(message.text());
                    out.writeBoolean(message.mention() != null);
                    if (message.mention() != null) {
                        out.writeUTF(message.mention().format());
                        out.writeUTF(JSON.serialize(message.mention().content()));
                        out.writeUTF(JSON.serialize(message.mention().subtitle()));
                    }
                }
                case PrivateMessage message -> {
                    out.writeByte(3);
                    writeUuid(out, message.senderId());
                    out.writeUTF(message.senderName());
                    writeUuid(out, message.receiverId());
                    out.writeUTF(message.receiverName());
                    out.writeUTF(JSON.serialize(message.message()));
                    out.writeBoolean(message.reply());
                    out.writeBoolean(message.bypassToggle());
                }
                case Receipt receipt -> {
                    out.writeByte(4);
                    out.writeUTF(receipt.status());
                    out.writeUTF(receipt.message() == null ? "" : JSON.serialize(receipt.message()));
                }
            }
        }
        if (bytes.size() > MAX_PAYLOAD_BYTES) {
            throw new IOException("Cross-server message exceeds " + MAX_PAYLOAD_BYTES + " bytes");
        }
        return bytes.toByteArray();
    }

    public static ProxyPacket decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_PAYLOAD_BYTES) {
            throw new IOException("Oversized cross-server message");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readUnsignedByte() != VERSION) {
                throw new IOException("Unsupported cross-server protocol version");
            }
            UUID id = readUuid(in);
            UUID source = readUuid(in);
            UUID destination = readUuid(in);
            long createdAt = in.readLong();
            String originServer = in.readUTF();
            Payload payload = switch (in.readUnsignedByte()) {
                case 0 -> new Lookup(in.readUTF());
                case 1 -> new Found(requiredUuid(in), in.readUTF());
                case 2 -> new ChannelMessage(requiredUuid(in), in.readUTF(), in.readUTF(), readComponent(in), in.readUTF(),
                        in.readBoolean() ? new RenderedMention(in.readUTF(), readComponent(in), readComponent(in)) : null);
                case 3 -> new PrivateMessage(readUuid(in), in.readUTF(), requiredUuid(in), in.readUTF(),
                        readComponent(in), in.readBoolean(), in.readBoolean());
                case 4 -> {
                    String status = in.readUTF();
                    String json = in.readUTF();
                    yield new Receipt(status, json.isEmpty() ? null : JSON.deserialize(json));
                }
                default -> throw new IOException("Unknown cross-server message type");
            };
            if (id == null || source == null || in.available() != 0) {
                throw new IOException("Invalid cross-server envelope");
            }
            if (originServer.isEmpty() && payload instanceof ChannelMessage) {
                originServer = null;
            } else {
                requireServer(originServer);
            }
            return new ProxyPacket(id, source, destination, createdAt, originServer, payload);
        } catch (RuntimeException ex) {
            throw new IOException("Invalid cross-server message", ex);
        }
    }

    public static byte[] forward(ProxyPacket packet) throws IOException {
        byte[] payload = encode(packet);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            if (packet.payload() instanceof Lookup lookup) {
                out.writeUTF("ForwardToPlayer");
                out.writeUTF(lookup.name());
            } else if (packet.payload() instanceof PrivateMessage message) {
                out.writeUTF("ForwardToPlayer");
                out.writeUTF(message.receiverName());
            } else {
                out.writeUTF("Forward");
                // Only channel messages are public. Every response goes to the requesting backend.
                out.writeUTF(packet.payload() instanceof ChannelMessage ? "ONLINE" : packet.originServer());
            }
            out.writeUTF(SUBCHANNEL);
            out.writeShort(payload.length);
            out.write(payload);
        }
        if (bytes.size() > Short.MAX_VALUE) {
            throw new IOException("Oversized proxy forwarding envelope");
        }
        return bytes.toByteArray();
    }

    /** Returns null for a subchannel owned by another plugin. */
    public static ProxyPacket receive(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (!SUBCHANNEL.equals(in.readUTF())) {
                return null;
            }
            int size = in.readUnsignedShort();
            if (size > MAX_PAYLOAD_BYTES || size != in.available()) {
                throw new IOException("Invalid forwarded message length");
            }
            return decode(in.readNBytes(size));
        }
    }

    private static void writeUuid(DataOutputStream out, UUID uuid) throws IOException {
        out.writeBoolean(uuid != null);
        if (uuid != null) {
            out.writeLong(uuid.getMostSignificantBits());
            out.writeLong(uuid.getLeastSignificantBits());
        }
    }

    private static UUID readUuid(DataInputStream in) throws IOException {
        return in.readBoolean() ? new UUID(in.readLong(), in.readLong()) : null;
    }

    private static UUID requiredUuid(DataInputStream in) throws IOException {
        UUID uuid = readUuid(in);
        if (uuid == null) {
            throw new IOException("Missing player identity");
        }
        return uuid;
    }

    private static Component readComponent(DataInputStream in) throws IOException {
        return JSON.deserialize(in.readUTF());
    }
}
