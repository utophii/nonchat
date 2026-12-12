package com.nonxedy.nonchat.platform.spigot;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import com.nonxedy.nonchat.api.IMessageHandler;

final class SpigotChatListener implements Listener {
    private final IMessageHandler handler;

    SpigotChatListener(IMessageHandler handler) {
        this.handler = handler;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        event.setCancelled(true);
        handler.handleChat(event.getPlayer(), event.getMessage());
    }
}
