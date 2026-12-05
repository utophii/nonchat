package com.nonxedy.nonchat.api.event;

import java.util.Objects;
import java.util.UUID;

import org.bukkit.command.CommandSender;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import net.kyori.adventure.text.Component;

/**
 * Called before sending or receiving a cross-server private message.
 * The local participant is the sender when outgoing, and the recipient when incoming.
 * The component is the message body, before the private-chat format is applied.
 * A null remote UUID identifies the console. Cancelling prevents delivery.
 */
public final class NonchatRemotePrivateMessageEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final CommandSender localParticipant;
    private final UUID remoteId;
    private final String remoteName;
    private final boolean incoming;
    private final boolean reply;
    private Component message;
    private boolean cancelled;

    public NonchatRemotePrivateMessageEvent(CommandSender localParticipant, @Nullable UUID remoteId,
                                           String remoteName, Component message, boolean incoming, boolean reply) {
        this.localParticipant = Objects.requireNonNull(localParticipant);
        this.remoteId = remoteId;
        this.remoteName = Objects.requireNonNull(remoteName);
        this.message = Objects.requireNonNull(message);
        this.incoming = incoming;
        this.reply = reply;
    }

    public CommandSender getLocalParticipant() { return localParticipant; }
    public @Nullable UUID getRemoteId() { return remoteId; }
    public String getRemoteName() { return remoteName; }
    public boolean isIncoming() { return incoming; }
    public boolean isReply() { return reply; }
    public Component getMessage() { return message; }
    public void setMessage(Component message) { this.message = Objects.requireNonNull(message); }
    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static @NotNull HandlerList getHandlerList() { return HANDLERS; }
}