package com.nonxedy.nonchat.network;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitTask;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.nonxedy.nonchat.network.ProxyPacket.ChannelMessage;
import com.nonxedy.nonchat.network.ProxyPacket.Found;
import com.nonxedy.nonchat.network.ProxyPacket.Payload;
import com.nonxedy.nonchat.network.ProxyPacket.Receipt;

// All state and callbacks are confined to the server thread.
public final class ProxyTransport implements PluginMessageListener, AutoCloseable {
    private final JavaPlugin plugin;
    private final UUID instanceId = UUID.randomUUID();
    private final Consumer<ProxyPacket> handler;
    private final long timeoutMillis;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final ArrayList<Consumer<String>> awaitingServer = new ArrayList<>();
    private String localServer;
    private Player discoveryCarrier;
    private long discoveryDeadline;
    private final Cache<PacketKey, Boolean> seen = Caffeine.newBuilder()
            .maximumSize(10_000).expireAfterWrite(Duration.ofMinutes(1)).build();
    private final BukkitTask expiryTask;
    private boolean closed;

    private record PacketKey(UUID source, UUID id, Class<?> type) {}
    private record Pending(UUID destination, Class<? extends Payload> responseType,
                           long deadline, Consumer<ProxyPacket> callback) {}

    public ProxyTransport(JavaPlugin plugin, int timeoutSeconds, Consumer<ProxyPacket> handler) {
        this.plugin = plugin;
        this.handler = handler;
        this.timeoutMillis = Math.clamp(timeoutSeconds, 1, 15) * 1000L;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, ProxyPacketCodec.CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, ProxyPacketCodec.CHANNEL, this);
        expiryTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::expire, 20L, 20L);
    }

    public void request(Payload payload, UUID destination,
                        Class<? extends Payload> responseType, Consumer<ProxyPacket> callback) {
        if (closed || pending.size() + awaitingServer.size() >= 1024) {
            callback.accept(null);
            return;
        }
        resolveLocalServer(name -> {
            if (name == null || closed) {
                callback.accept(null);
                return;
            }
            ProxyPacket packet = new ProxyPacket(UUID.randomUUID(), instanceId, destination,
                    System.currentTimeMillis(), name, payload);
            pending.put(packet.id(), new Pending(destination, responseType, packet.createdAt() + timeoutMillis, callback));
            if (!send(packet)) {
                pending.remove(packet.id());
                callback.accept(null);
            }
        });
    }

    private void resolveLocalServer(Consumer<String> callback) {
        if (localServer != null) {
            callback.accept(localServer);
            return;
        }
        // GetServer has no request ID. Share one lookup and only accept a reply on its connection.
        if (awaitingServer.isEmpty()) {
            discoveryCarrier = send(ProxyPacketCodec::getServer);
            if (discoveryCarrier == null) {
                callback.accept(null);
                return;
            }
            discoveryDeadline = System.currentTimeMillis() + timeoutMillis;
        }
        awaitingServer.add(callback);
    }

    private void finishDiscovery(String name) {
        discoveryCarrier = null;
        localServer = name;
        ArrayList<Consumer<String>> waiting = new ArrayList<>(awaitingServer);
        awaitingServer.clear();
        waiting.forEach(callback -> callback.accept(name));
    }

    public void publish(ChannelMessage payload) {
        send(new ProxyPacket(UUID.randomUUID(), instanceId, null, System.currentTimeMillis(), null, payload));
    }

    public void respond(ProxyPacket request, Payload payload) {
        if (request.originServer() != null) {
            send(request.response(instanceId, payload));
        }
    }

    // Validate the full envelope before delivery, then send these exact bytes after delivery.
    Runnable prepareResponse(ProxyPacket request, Payload payload) throws IOException {
        byte[] bytes = ProxyPacketCodec.forward(request.response(instanceId, payload));
        return () -> send(() -> bytes);
    }

    private boolean send(ProxyPacket packet) {
        return send(() -> ProxyPacketCodec.forward(packet)) != null;
    }

    @FunctionalInterface
    private interface Encoder {
        byte[] encode() throws IOException;
    }

    private Player send(Encoder message) {
        if (closed) {
            return null;
        }
        Player carrier = plugin.getServer().getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null) {
            return null;
        }
        try {
            carrier.sendPluginMessage(plugin, ProxyPacketCodec.CHANNEL, message.encode());
            return carrier;
        } catch (IOException | IllegalArgumentException ex) {
            plugin.getLogger().warning("Could not relay cross-server message: " + ex.getMessage());
            return null;
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player carrier, byte[] bytes) {
        if (closed || !ProxyPacketCodec.CHANNEL.equals(channel)) {
            return;
        }
        try {
            if (discoveryCarrier == carrier && discoveryDeadline >= System.currentTimeMillis()) {
                String name = ProxyPacketCodec.readServerName(bytes);
                if (name != null) {
                    finishDiscovery(name);
                    return;
                }
            }
            ProxyPacket packet = ProxyPacketCodec.receive(bytes);
            if (packet == null || packet.source().equals(instanceId)
                    || (packet.destination() != null && !packet.destination().equals(instanceId))) {
                return;
            }
            long age = System.currentTimeMillis() - packet.createdAt();
            if (age < -30_000 || age > 30_000
                    || seen.asMap().putIfAbsent(new PacketKey(packet.source(), packet.id(),
                            packet.payload().getClass()), true) != null) {
                return;
            }
            if (packet.payload() instanceof Found || packet.payload() instanceof Receipt) {
                Pending request = pending.get(packet.id());
                if (request != null && instanceId.equals(packet.destination())
                        && request.deadline() >= System.currentTimeMillis()
                        && request.responseType().isInstance(packet.payload())
                        && (request.destination() == null || request.destination().equals(packet.source()))) {
                    pending.remove(packet.id());
                    request.callback().accept(packet);
                }
            } else {
                handler.accept(packet);
            }
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().warning("Could not handle cross-server message: " + ex.getMessage());
        }
    }

    private void expire() {
        long now = System.currentTimeMillis();
        if (discoveryCarrier != null && discoveryDeadline <= now) {
            finishDiscovery(null);
        }
        // Callbacks may create a new request, so remove expired entries first.
        ArrayList<Pending> expired = new ArrayList<>();
        pending.values().removeIf(request -> {
            if (request.deadline() <= now) {
                expired.add(request);
                return true;
            }
            return false;
        });
        expired.forEach(request -> request.callback().accept(null));
    }

    @Override
    public void close() {
        closed = true;
        expiryTask.cancel();
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, ProxyPacketCodec.CHANNEL, this);
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, ProxyPacketCodec.CHANNEL);
        ArrayList<Pending> abandoned = new ArrayList<>(pending.values());
        pending.clear();
        seen.invalidateAll();
        finishDiscovery(null);
        abandoned.forEach(request -> request.callback().accept(null));
    }
}
