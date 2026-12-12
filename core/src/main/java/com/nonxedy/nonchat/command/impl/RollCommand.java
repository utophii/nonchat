package com.nonxedy.nonchat.command.impl;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import com.nonxedy.nonchat.Nonchat;
import com.nonxedy.nonchat.config.PluginConfig;
import com.nonxedy.nonchat.config.PluginMessages;
import com.nonxedy.nonchat.util.core.colors.ColorUtil;
import com.nonxedy.nonchat.util.core.messages.MessageUtil;

import me.clip.placeholderapi.PlaceholderAPI;

/**
 * Handles dice rolling command functionality
 * Provides random number generation for roleplay
 */
public class RollCommand implements CommandExecutor, TabCompleter {
    
    // Random number generator
    private final Random random = new Random();
    private final Nonchat plugin;
    private final PluginConfig config;
    private final PluginMessages messages;

    public RollCommand(Nonchat plugin, PluginConfig config, PluginMessages messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
    }

    /**
     * Handles roll command execution
     * @param sender Command sender
     * @param command Command being executed
     * @param label Command label used
     * @param args Command arguments
     * @return true if command handled successfully
     */
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        plugin.logCommand(command.getName(), args);

        // Check if command is enabled in config
        if (!config.isRollCommandEnabled()) {
            MessageUtil.send(sender, ColorUtil.parseComponentCached(messages.getString("command-disabled")));
            plugin.logError("Player " + sender.getName() + " tried to use disabled roll command");
            return true;
        }

        // Check if sender is a player
        if (!(sender instanceof Player)) {
            MessageUtil.send(sender, ColorUtil.parseComponentCached(messages.getString("player-only")));
            plugin.logError("Roll command can only be used by players");
            return true;
        }

        // Check permission
        if (!sender.hasPermission("nonchat.roll")) {
            MessageUtil.send(sender, ColorUtil.parseComponentCached(messages.getString("no-permission")));
            plugin.logError("Player " + sender.getName() + " tried to use roll command without permission");
            return true;
        }

        // Validate arguments
        if (args.length != 1) {
            MessageUtil.send(sender, ColorUtil.parseComponentCached(messages.getString("invalid-usage-roll")));
            plugin.logError("Player " + sender.getName() + " tried to use roll command without max number");
            return true;
        }

        try {
            int maxNumber = Integer.parseInt(args[0]);
            if (maxNumber <= 0) {
                MessageUtil.send(sender, ColorUtil.parseComponentCached(messages.getString("invalid-number")));
                plugin.logError("Player " + sender.getName() + " tried to use roll command with invalid number");
                return true;
            }

            int rolledNumber = random.nextInt(maxNumber) + 1;
            String format = config.getRollFormat();

            // Parse placeholders ONLY on the format (admin-controlled), NEVER on user input
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                try {
                    format = PlaceholderAPI.setPlaceholders((Player) sender, format);
                } catch (Exception e) {
                    plugin.logError("Failed to process PlaceholderAPI placeholders for roll command: " + e.getMessage());
                }
            }

            // Insert the rolled number (no placeholder parsing on user-controlled parts)
            format = format.replace("{number}", String.valueOf(rolledNumber));

            MessageUtil.broadcast(ColorUtil.parseComponent(format));
            plugin.logResponse("Player " + sender.getName() + " used roll command");
            return true;

        } catch (NumberFormatException e) {
            MessageUtil.send(sender, ColorUtil.parseComponentCached(messages.getString("invalid-number")));
            plugin.logError("Player " + sender.getName() + " tried to use roll command with invalid number");
            return true;
        }
    }

    /**
     * Provides tab completion suggestions
     * @param sender Command sender
     * @param command Command being completed
     * @param label Command label used
     * @param args Current arguments
     * @return List of suggestions
     */
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                        @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("nonchat.roll")) {
            return Collections.emptyList();
        }

        if (args.length == 1) {
            List<String> suggestions = Arrays.asList(
                "100"
            );

            return suggestions.stream()
                    .filter(s -> s.startsWith(args[0]))
                    .collect(Collectors.toList());
        }

        return Collections.emptyList();
    }
}
