package com.nonxedy.nonchat.network;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.nonxedy.nonchat.Nonchat;
import com.nonxedy.nonchat.api.Channel;
import com.nonxedy.nonchat.api.event.NonchatRemoteChannelMessageEvent;
import com.nonxedy.nonchat.api.event.NonchatRemotePrivateMessageEvent;
import com.nonxedy.nonchat.config.PluginConfig;
import com.nonxedy.nonchat.network.ProxyPacket.ChannelMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Found;
import com.nonxedy.nonchat.network.ProxyPacket.Lookup;
import com.nonxedy.nonchat.network.ProxyPacket.PrivateMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Receipt;
import com.nonxedy.nonchat.util.chat.formatting.PrivateMessageUtil;
import com.nonxedy.nonchat.util.core.colors.ColorUtil;
import com.nonxedy.nonchat.util.core.messages.MessageUtil;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

// Connects proxy packets to the local chat policy and server-thread APIs
public final class CrossServerService implements AutoCloseable {
    private final Nonchat plugin;
    private final PluginConfig config;
    private final ProxyTransport transport;
    private final Set<CommandSender> sending = new HashSet<>();
    private boolean closed;

    public record RemotePlayer(UUID id, String name, UUID server) {}

    public CrossServerService(Nonchat plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigService().getConfig();
        this.transport = new ProxyTransport(plugin, config.getInt("cross-server.timeout-seconds", 5), this::receive);
    }

    public boolean isChannelEnabled(Channel channel) {
        return !closed && channel != null && channel.isEnabled() && channel.isGlobal() && !channel.isWorldSpecific()
                && config.getBoolean("channels." + channel.getId() + ".cross-server", false);
    }

    public boolean isPrivateEnabled() {
        // A world on another server is a different scope, even when its name matches.
        return !closed && config.getBoolean("cross-server.private-messages", true)
                && config.isPrivateChatEnabled() && !config.isPrivateChatWorldSeparationEnabled();
    }

    public boolean relayChannel(Player sender, Channel channel, Component message, String text, boolean deliveredLocally) {
        if (!isChannelEnabled(channel)) {
            return false;
        }
        ChannelMessage payload = new ChannelMessage(sender.getUniqueId(), sender.getName(), channel.getId(), message, text,
                plugin.getChatManager().renderRemoteMention(sender, text));
        if (deliveredLocally || !config.isUndeliveredMessageNotificationEnabled()) {
            transport.publish(payload);
        } else {
            transport.request(payload, null, null, Receipt.class, response -> {
                if (response == null && sender.isOnline()) {
                    feedback(sender, "cross-server-unconfirmed", "");
                }
            });
        }
        return true;
    }

    public void findPlayer(String name, Consumer<RemotePlayer> callback) {
        if (closed || name.isBlank() || name.length() > 64) {
            callback.accept(null);
            return;
        }
        transport.request(new Lookup(name), name, null, Found.class, response -> {
            if (response != null && response.payload() instanceof Found found && found.name().equalsIgnoreCase(name)) {
                callback.accept(new RemotePlayer(found.playerId(), found.name(), response.source()));
            } else {
                callback.accept(null);
            }
        });
    }

    public void sendPrivate(CommandSender sender, String targetName, UUID expectedId, String text, boolean reply) {
        if (!isPrivateEnabled()) {
            feedback(sender, "player-not-found", targetName);
            return;
        }
        if (!sending.add(sender)) {
            feedback(sender, "cross-server-pending", targetName);
            return;
        }
        findPlayer(targetName, target -> {
            if (sender instanceof Player player && !player.isOnline()) {
                sending.remove(sender);
                return;
            }
            if (target == null || (expectedId != null && !expectedId.equals(target.id()))) {
                sending.remove(sender);
                feedback(sender, reply ? "player-offline" : "player-not-found", targetName);
                return;
            }
            sendResolvedPrivate(sender, target, text, reply);
        });
    }

    private void sendResolvedPrivate(CommandSender sender, RemotePlayer target, String text, boolean reply) {
        Player player = sender instanceof Player p ? p : null;
        boolean bypass = player != null && player.hasPermission("nonchat.msgtoggle.bypass");
        if (!isPrivateEnabled()) {
            sending.remove(sender);
            feedback(sender, "player-not-found", target.name());
            return;
        }
        if (player != null) {
            if (!bypass && !plugin.getMsgToggleCommand().isEnabled(player)) {
                sending.remove(sender);
                feedback(sender, "msgtoggle-sender-disabled", target.name());
                return;
            }
            if (plugin.getIgnoreCommand().isIgnoring(player, target.id())) {
                sending.remove(sender);
                feedback(sender, "you-are-ignoring-player", target.name());
                return;
            }
            if (plugin.getSanctionsManager().process(player, text)) {
                sending.remove(sender);
                return;
            }
        }
        String processed = sender.hasPermission("nonchat.color") ? text : ColorUtil.stripFormatting(text);
        Component body = ColorUtil.parseComponent(processed, player);
        NonchatRemotePrivateMessageEvent event = new NonchatRemotePrivateMessageEvent(
                sender, target.id(), target.name(), body, false, reply);
        plugin.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            sending.remove(sender);
            return;
        }
        UUID senderId = player == null ? null : player.getUniqueId();
        String senderName = player == null ? "Console" : player.getName();
        PrivateMessage payload = new PrivateMessage(senderId, senderName, target.id(), target.name(),
                event.getMessage(), reply, bypass);
        transport.request(payload, target.name(), target.server(), Receipt.class, response -> {
            sending.remove(sender);
            if (player != null && !player.isOnline()) {
                return;
            }
            if (response == null) {
                feedback(sender, "cross-server-unconfirmed", target.name());
                return;
            }
            Receipt receipt = (Receipt) response.payload();
            if (!receipt.status().equals("delivered")) {
                if (!receipt.status().equals("cancelled")) {
                    feedback(sender, receipt.status(), target.name());
                }
                return;
            }
            Component deliveredBody = receipt.message() == null ? event.getMessage() : receipt.message();
            MessageUtil.send(sender, PrivateMessageUtil.createRemoteMessage(config, player, senderName,
                    target.name(), deliveredBody, false));
            if (player != null) {
                plugin.getMessageManager().setReplyTarget(player, target.id(), target.name());
                plugin.getSpyCommand().onRemotePrivateMessage(player, senderId, senderName, target.id(),
                        target.name(), deliveredBody);
            }
        });
    }

    private void receive(ProxyPacket packet) {
        switch (packet.payload()) {
            case Lookup lookup -> {
                Player target = plugin.getServer().getPlayerExact(lookup.name());
                if (target != null && target.isOnline()) {
                    transport.respond(packet, new Found(target.getUniqueId(), target.getName()));
                }
            }
            case ChannelMessage message -> receiveChannel(packet, message);
            case PrivateMessage message -> receivePrivate(packet, message);
            default -> { }
        }
    }

    private void receiveChannel(ProxyPacket packet, ChannelMessage message) {
        Channel channel = plugin.getChatManager().getChannel(message.channelId());
        if (!isChannelEnabled(channel)) {
            return;
        }
        Set<Player> recipients = plugin.getServer().getOnlinePlayers().stream()
                .filter(player -> !player.getUniqueId().equals(message.senderId()))
                .filter(player -> !plugin.getIgnoreCommand().isIgnoring(player, message.senderId()))
                .filter(player -> channel.canReceive(player) || player.hasPermission("nonchat.spy.all"))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        NonchatRemoteChannelMessageEvent event = new NonchatRemoteChannelMessageEvent(message.senderId(),
                message.senderName(), channel, message.message(), recipients);
        plugin.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }
        recipients.removeIf(player -> player == null || !player.isOnline());
        plugin.getChatManager().notifyRemoteMentions(message.mention(), message.text(), channel, recipients);
        for (Player recipient : recipients) {
            MessageUtil.send(recipient, event.getMessage());
        }
        try {
            MessageUtil.send(plugin.getServer().getConsoleSender(), event.getMessage());
        } catch (IllegalStateException ex) {
            MessageUtil.send(plugin.getServer().getConsoleSender(),
                    Component.text(PlainTextComponentSerializer.plainText().serialize(event.getMessage())));
        }
        if (!recipients.isEmpty()) {
            transport.respond(packet, new Receipt("delivered", null));
        }
    }

    private void receivePrivate(ProxyPacket packet, PrivateMessage message) {
        Player receiver = plugin.getServer().getPlayer(message.receiverId());
        String failure = privateFailure(receiver, message);
        if (failure != null) {
            transport.respond(packet, new Receipt(failure, null));
            return;
        }
        NonchatRemotePrivateMessageEvent event = new NonchatRemotePrivateMessageEvent(receiver,
                message.senderId(), message.senderName(), message.message(), true, message.reply());
        plugin.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            transport.respond(packet, new Receipt("cancelled", null));
            return;
        }
        failure = privateFailure(receiver, message);
        if (failure != null) {
            transport.respond(packet, new Receipt(failure, null));
            return;
        }
        // Ensure the edited component fits the receipt before delivering it.
        Receipt receipt = new Receipt("delivered", event.getMessage());
        try {
            ProxyPacketCodec.encode(new ProxyPacket(packet.id(), packet.source(), packet.source(),
                    System.currentTimeMillis(), receipt));
        } catch (IOException ex) {
            transport.respond(packet, new Receipt("cross-server-unconfirmed", null));
            return;
        }
        MessageUtil.send(receiver, PrivateMessageUtil.createRemoteMessage(config, receiver,
                message.senderName(), receiver.getName(), event.getMessage(), true));
        plugin.getMessageManager().playPrivateMessageSound(receiver);
        if (message.senderId() != null) {
            plugin.getMessageManager().setReplyTarget(receiver, message.senderId(), message.senderName());
            plugin.getSpyCommand().onRemotePrivateMessage(receiver, message.senderId(), message.senderName(),
                    receiver.getUniqueId(), receiver.getName(), event.getMessage());
        }
        transport.respond(packet, receipt);
    }

    private String privateFailure(Player receiver, PrivateMessage message) {
        if (!isPrivateEnabled() || receiver == null || !receiver.isOnline()
                || !receiver.getName().equalsIgnoreCase(message.receiverName())) {
            return "player-not-found";
        }
        if (message.senderId() != null) {
            if (!message.bypassToggle() && !plugin.getMsgToggleCommand().isEnabled(receiver)) {
                return "msgtoggle-target-disabled";
            }
            if (plugin.getIgnoreCommand().isIgnoring(receiver, message.senderId())) {
                return "ignored-by-target";
            }
        }
        return null;
    }

    private void feedback(CommandSender sender, String key, String targetName) {
        MessageUtil.send(sender, ColorUtil.parseComponent(plugin.getConfigService().getMessages()
                .getString(key).replace("{player}", targetName)));
    }

    @Override
    public void close() {
        closed = true;
        transport.close();
        sending.clear();
    }
}