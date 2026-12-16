package com.nonxedy.nonchat.network;

import java.util.UUID;

import com.nonxedy.nonchat.util.special.mention.MentionNotifier.RenderedMention;

import net.kyori.adventure.text.Component;

// The origin is the proxy's name for the requesting backend, shared by a request and its response.
// Only a channel publication that needs no response can omit it.
public record ProxyPacket(UUID id, UUID source, UUID destination, long createdAt, String originServer, Payload payload) {
    public ProxyPacket response(UUID responder, Payload response) {
        return new ProxyPacket(id, responder, source, System.currentTimeMillis(), originServer, response);
    }

    public sealed interface Payload permits Lookup, Found, ChannelMessage, PrivateMessage, Receipt {}

    public record Lookup(String name) implements Payload {}
    public record Found(UUID playerId, String name) implements Payload {}
    public record ChannelMessage(UUID senderId, String senderName, String channelId,
                                 Component message, String text, RenderedMention mention) implements Payload {}
    public record PrivateMessage(UUID senderId, String senderName, UUID receiverId, String receiverName,
                                 Component message, boolean reply, boolean bypassToggle) implements Payload {}
    public record Receipt(String status, Component message) implements Payload {}
}
