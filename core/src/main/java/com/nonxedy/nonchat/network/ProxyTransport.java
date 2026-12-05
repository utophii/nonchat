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

    public void request(Payload payload, String targetName, UUID destination,
                        Class<? extends Payload> responseType, Consumer<ProxyPacket> callback) {
        if (closed || pending.size() >= 1024) {
            callback.accept(null);
            return;
        }
        ProxyPacket packet = new ProxyPacket(UUID.randomUUID(), instanceId, destination,
                System.currentTimeMillis(), payload);
        pending.put(packet.id(), new Pending(destination, responseType,
                System.currentTimeMillis() + timeoutMillis, callback));
        if (!send(packet, targetName)) {
            pending.remove(packet.id());
            callback.accept(null);
        }
    }

    public void publish(Payload payload) {
        send(new ProxyPacket(UUID.randomUUID(), instanceId, null, System.currentTimeMillis(), payload), null);
    }

    public void respond(ProxyPacket request, Payload payload) {
        send(new ProxyPacket(request.id(), instanceId, request.source(), System.currentTimeMillis(), payload), null);
    }

    private boolean send(ProxyPacket packet, String targetName) {
        if (closed) {
            return false;
        }
        Player carrier = plugin.getServer().getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null) {
            return false;
        }
        try {
            carrier.sendPluginMessage(plugin, ProxyPacketCodec.CHANNEL, ProxyPacketCodec.forward(packet, targetName));
            return true;
        } catch (IOException | IllegalArgumentException ex) {
            plugin.getLogger().warning("Could not relay cross-server message: " + ex.getMessage());
            return false;
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player carrier, byte[] bytes) {
        if (closed || !ProxyPacketCodec.CHANNEL.equals(channel)) {
            return;
        }
        try {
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
        abandoned.forEach(request -> request.callback().accept(null));
    }
}