package com.nonxedy.nonchat.api.event;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import com.nonxedy.nonchat.api.Channel;

import net.kyori.adventure.text.Component;

/**
 * Called on the receiving server before a remote channel message is delivered.
 * The recipients initially respect local permissions and ignore lists.
 * Listeners can edit the component and recipients or cancel delivery.
 */
public final class NonchatRemoteChannelMessageEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final UUID senderId;
    private final String senderName;
    private final Channel channel;
    private final Set<Player> recipients;
    private Component message;
    private boolean cancelled;

    public NonchatRemoteChannelMessageEvent(UUID senderId, String senderName, Channel channel,
                                          Component message, Set<Player> recipients) {
        this.senderId = Objects.requireNonNull(senderId);
        this.senderName = Objects.requireNonNull(senderName);
        this.channel = Objects.requireNonNull(channel);
        this.message = Objects.requireNonNull(message);
        this.recipients = Objects.requireNonNull(recipients);
    }

    public UUID getSenderId() { return senderId; }
    public String getSenderName() { return senderName; }
    public Channel getChannel() { return channel; }
    public Component getMessage() { return message; }
    public void setMessage(Component message) { this.message = Objects.requireNonNull(message); }
    public Set<Player> getRecipients() { return recipients; }
    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static @NotNull HandlerList getHandlerList() { return HANDLERS; }
}