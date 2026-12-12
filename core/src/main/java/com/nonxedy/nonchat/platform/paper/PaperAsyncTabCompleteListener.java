package com.nonxedy.nonchat.platform.paper;

import java.util.List;
import java.util.function.BooleanSupplier;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import com.nonxedy.nonchat.util.chat.MentionCompletionUtil;

final class PaperAsyncTabCompleteListener implements Listener {
    private final BooleanSupplier enabled;

    PaperAsyncTabCompleteListener(BooleanSupplier enabled) {
        this.enabled = enabled;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onAsyncTabComplete(AsyncTabCompleteEvent event) {
        if (!enabled.getAsBoolean() || event.isCommand() || !(event.getSender() instanceof Player player)) {
            return;
        }

        List<String> suggestions = MentionCompletionUtil.getMentionSuggestions(player, MentionCompletionUtil.extractLastToken(event.getBuffer()));
        if (suggestions.isEmpty()) {
            return;
        }

        event.setCompletions(suggestions);
        event.setHandled(true);
    }
}
