package com.nonxedy.nonchat.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.nonxedy.nonchat.Nonchat;
import com.nonxedy.nonchat.api.Channel;
import com.nonxedy.nonchat.api.ChannelAPI;
import com.nonxedy.nonchat.api.event.NonchatChannelMessageEvent;
import com.nonxedy.nonchat.chat.channel.BaseChannel;
import com.nonxedy.nonchat.chat.channel.ChannelManager;
import com.nonxedy.nonchat.chat.channel.ResolvedChannelMessage;
import com.nonxedy.nonchat.command.impl.IgnoreCommand;
import com.nonxedy.nonchat.config.PluginConfig;
import com.nonxedy.nonchat.config.PluginMessages;
import com.nonxedy.nonchat.moderation.SanctionsManager;
import com.nonxedy.nonchat.util.core.colors.ColorUtil;
import com.nonxedy.nonchat.util.core.messages.MessageUtil;
import com.nonxedy.nonchat.util.chat.MentionPatterns;
import com.nonxedy.nonchat.util.special.mention.MentionNotifier;
import com.nonxedy.nonchat.util.special.mention.MentionNotifier.RenderedMention;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public class ChatManager {

    private final Nonchat plugin;
    private final PluginConfig config;
    private final PluginMessages messages;
    private final ChannelManager channelManager;
    private final Map<UUID, List<?>> bubbles = new ConcurrentHashMap<>();
    private final Map<UUID, ReentrantLock> playerLocks = new ConcurrentHashMap<>();
    private IgnoreCommand ignoreCommand;
    private final SanctionsManager sanctionsManager;
    private final MentionNotifier mentionNotifier;

    public ChatManager(Nonchat plugin, PluginConfig config, PluginMessages messages) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.sanctionsManager = plugin.getSanctionsManager();
        this.mentionNotifier = new MentionNotifier(plugin, config);
        this.channelManager = new ChannelManager(plugin, config);
        this.ignoreCommand = plugin.getIgnoreCommand();
        startBubbleUpdater();
    }

    // Processes a player message on the server thread
    public void processChat(Player player, String messageContent) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> processChat(player, messageContent));
            return;
        }
        // The player may have disconnected before an async chat event reached
        // the server thread.
        if (!player.isOnline()) {
            return;
        }

        // Log incoming message
        plugin.logChatMessage("Incoming: Player=" + player.getName() + " Message=\"" + messageContent + "\"");

        // Get or create player-specific lock
        ReentrantLock lock = playerLocks.computeIfAbsent(player.getUniqueId(), p -> new ReentrantLock());
        lock.lock();
        try {
            ChatProcessingContext context = new ChatProcessingContext(player, messageContent);

            // Basic validation
            if (!validateBasicMessage(context)) {
                return;
            }

            // Apply filters
            if (!applyFilters(context)) {
                plugin.logChatMessage("Filtered: Player=" + player.getName() + " Message=\"" + messageContent + "\" Reason=filter_blocked");
                return;
            }

            // Handle channel logic
            if (!handleChannelLogic(context)) {
                return;
            }

            // Validate channel permissions and limits
            if (!validateChannelAccess(context)) {
                plugin.logChatMessage("Filtered: Player=" + player.getName() + " Message=\"" + messageContent + "\" Reason=channel_access_denied");
                return;
            }

            // Process message through API
            if (!processMessageThroughAPI(context)) {
                plugin.logChatMessage("Filtered: Player=" + player.getName() + " Message=\"" + messageContent + "\" Reason=api_blocked");
                return;
            }

            if (!processChannelMessageEvent(context)) {
                plugin.logChatMessage("Filtered: Player=" + player.getName() + " Channel="
                        + context.channel.getId() + " Reason=channel_event_cancelled");
                return;
            }

            // Handle mentions
            if (config.isMentionsEnabled()) {
                handleMentions(player, context.processedMessage, context.channel, context.recipients);
            }

            // Format and broadcast
            broadcastProcessedMessage(context);

            // Log delivered message
            plugin.logChatMessage("Delivered: Player=" + player.getName() + " Channel=" + context.channel.getId() + " Message=\"" + context.finalMessage + "\"");

            // Handle bubble creation if needed
            handleBubbleCreation(context);

        } finally {
            lock.unlock();

            // Clean up lock if player is offline
            if (!player.isOnline()) {
                playerLocks.remove(player.getUniqueId());
            }
        }
    }

    /**
     * Context class to hold chat processing state
     */
    private static class ChatProcessingContext {
        final Player player;
        String messageContent;
        Channel channel;
        String finalMessage;
        String processedMessage;
        Set<Player> recipients;
        boolean messageDelivered;
        boolean crossServerAllowed;

        ChatProcessingContext(Player player, String messageContent) {
            this.player = player;
            this.messageContent = messageContent;
        }
    }

    private boolean validateBasicMessage(ChatProcessingContext context) {
        // Check if the message is empty or contains only whitespace
        if (context.messageContent == null || context.messageContent.trim().isEmpty()) {
            return false; // Silently cancel empty messages
        }
        return true;
    }

    private boolean applyFilters(ChatProcessingContext context) {
        Player player = context.player;
        String message = context.messageContent;

        // Run detectors and apply sanctions
        if (sanctionsManager.process(player, message)) {
            return false;
        }

        // Handle color permissions
        if (!player.hasPermission("nonchat.color") && ColorUtil.hasColorCodes(message)) {
            message = ColorUtil.stripFormatting(message);
            if (message.trim().isEmpty()) {
                return false; // Silently cancel empty messages after stripping colors
            }
            context.messageContent = message;
        }

        return true;
    }

    private boolean handleChannelLogic(ChatProcessingContext context) {
        Player player = context.player;
        String message = context.messageContent;

        ResolvedChannelMessage resolvedMessage = channelManager.resolveChannelMessage(message, player);
        if (resolvedMessage == null) {
            return false;
        }

        if (resolvedMessage.updatePlayerChannel()) {
            channelManager.setPlayerChannel(player, resolvedMessage.channel().getId());
        }

        if (resolvedMessage.message().trim().isEmpty()) {
            return false;
        }

        context.channel = resolvedMessage.channel();
        context.finalMessage = resolvedMessage.message();
        return true;
    }

    private boolean validateChannelAccess(ChatProcessingContext context) {
        Player player = context.player;
        Channel channel = context.channel;
        String finalMessage = context.finalMessage;

        // Check if channel is enabled
        if (!channel.isEnabled()) {
            MessageUtil.send(player, ColorUtil.parseComponentCached(messages.getString("chat-disabled")));
            return false;
        }

        // Check permissions
        if (!channel.canSend(player)) {
            MessageUtil.send(player, ColorUtil.parseComponentCached(messages.getString("no-permission")));
            return false;
        }

        // Check message length
        String messageForLengthCheck = player.hasPermission("nonchat.color") ? finalMessage
                : ColorUtil.stripFormatting(finalMessage);
        if (messageForLengthCheck.length() < channel.getMinLength()) {
            MessageUtil.send(player, ColorUtil.parseComponentCached(messages.getString("message-too-short")
                    .replace("{min}", String.valueOf(channel.getMinLength()))));
            return false;
        }
        if (channel.getMaxLength() > 0 && messageForLengthCheck.length() > channel.getMaxLength()) {
            MessageUtil.send(player, ColorUtil.parseComponentCached(messages.getString("message-too-long")
                    .replace("{max}", String.valueOf(channel.getMaxLength()))));
            return false;
        }

        // Check cooldown
        if (!channelManager.canSendMessage(player, channel)) {
            int remainingSeconds = channelManager.getRemainingCooldown(player, channel);
            MessageUtil.send(player, ColorUtil.parseComponent(messages.getString("channel-cooldown")
                    .replace("{seconds}", String.valueOf(remainingSeconds))
                    .replace("{channel}", channel.getDisplayName())));
            return false;
        }

        // Record message sent
        channelManager.recordMessageSent(player);
        return true;
    }

    private boolean processMessageThroughAPI(ChatProcessingContext context) {
        Player player = context.player;
        Channel channel = context.channel;
        String finalMessage = context.finalMessage;

        // Check API filters
        if (ChannelAPI.shouldFilterMessage(player, finalMessage, channel.getId())) {
            MessageUtil.send(player, ColorUtil.parseComponentCached(messages.getString("message-filtered")));
            return false;
        }

        // Process through API processors
        String processedMessage = ChannelAPI.processMessage(player, finalMessage, channel.getId());
        if (processedMessage == null) {
            return false; // Message was cancelled by a processor
        }

        context.processedMessage = processedMessage;
        return true;
    }

    private boolean processChannelMessageEvent(ChatProcessingContext context) {
        NonchatChannelMessageEvent event = new NonchatChannelMessageEvent(context.player, context.channel,
                context.processedMessage, collectRecipients(context.player, context.channel));
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return false;
        }

        context.recipients = new LinkedHashSet<>(event.getRecipients());
        context.recipients.removeIf(recipient -> recipient == null || !recipient.isOnline());
        context.processedMessage = event.getMessage();
        context.crossServerAllowed = event.isCrossServerAllowed();
        context.finalMessage = (config.isMentionsEnabled() && config.isMentionColoringEnabled())
                ? processMentionColoring(context.processedMessage)
                : context.processedMessage;
        return true;
    }

    private Set<Player> collectRecipients(Player sender, Channel channel) {
        return Bukkit.getOnlinePlayers().stream()
                .filter(recipient -> ignoreCommand == null || !ignoreCommand.isIgnoring(recipient, sender))
                .filter(recipient -> recipient.hasPermission("nonchat.spy.all")
                        || (channel.canReceive(recipient)
                            && (channel.isGlobal() || channel.isInRange(sender, recipient))))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private void broadcastProcessedMessage(ChatProcessingContext context) {
        Player player = context.player;
        Channel channel = context.channel;
        String messageToSend = context.finalMessage;
        String processedMessage = context.processedMessage;

        // Native ChatColor receives the processed body before mention color/reset
        // strings are injected. The channel restores mention styling on components
        // after applying the selection, so resets cannot mask a color or gradient.
        boolean nativeChatColor = channel instanceof BaseChannel
                && plugin.getChatColorHook() != null && plugin.getChatColorHook().isEnabled();
        Component formattedMessage = channel.formatMessage(player,
                nativeChatColor ? processedMessage : messageToSend);
        context.messageDelivered = broadcastMessage(player, formattedMessage, channel, processedMessage,
                context.recipients);

        boolean relayed = context.crossServerAllowed && plugin.getCrossServerService() != null
                && plugin.getCrossServerService().relayChannel(player, channel, formattedMessage,
                        processedMessage, context.messageDelivered);

        // Notify if message wasn't delivered
        if (config.isUndeliveredMessageNotificationEnabled() && !context.messageDelivered && !relayed) {
            MessageUtil.send(player, ColorUtil.parseComponentCached(messages.getString("message-not-delivered")));
        }
    }

    private void handleBubbleCreation(ChatProcessingContext context) {
        Player player = context.player;
        Channel channel = context.channel;
        String messageToSend = context.finalMessage;

        // Only show chat bubbles for public channels with permission and if message was
        // delivered
        boolean shouldShowBubble = config.isChatBubblesEnabled()
                && player.hasPermission("nonchat.chatbubbles")
                && isPublicChannel(channel)
                && context.messageDelivered
                && plugin.getPlatformAdapter() != null
                && plugin.getPlatformAdapter().supportsChatBubbles();

        if (shouldShowBubble) {
            scheduleBubbleCreation(player, messageToSend);
        }
    }

    /**
     * Schedules bubble creation with robust error handling and fallbacks
     */
    private void scheduleBubbleCreation(Player player, String message) {
        String bubbleMessage = player.hasPermission("nonchat.color") ? message : ColorUtil.stripFormatting(message);

        try {
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    removeBubble(player);
                    createBubble(player, bubbleMessage);
                } catch (Exception e) {
                    plugin.logError(
                            "Error in bubble creation task for player " + player.getName() + ": " + e.getMessage());
                }
            });
        } catch (IllegalArgumentException e) {
            plugin.logError(
                    "Failed to schedule bubble creation for player " + player.getName() + ": " + e.getMessage());
            // Try immediate execution as fallback
            try {
                removeBubble(player);
                createBubble(player, bubbleMessage);
            } catch (Exception fallbackError) {
                plugin.logError("Fallback bubble creation also failed for player " + player.getName() + ": "
                        + fallbackError.getMessage());
            }
        }
    }

    /**
     * Checks if a channel is considered "public" (should show chat bubbles) A
     * channel is public if it doesn't require special permissions to receive
     * messages or if the config allows bubbles in private channels
     *
     * @param channel The channel to check
     * @return true if the channel should show bubbles, false otherwise
     */
    private boolean isPublicChannel(Channel channel) {
        // If channel has receive permission requirements, it's considered private
        String receivePermission = channel.getReceivePermission();
        if (receivePermission != null && !receivePermission.isEmpty()) {
            return false;
        }

        // If channel has send permission requirements, it's also considered private
        String sendPermission = channel.getSendPermission();
        // Channel is public if it doesn't require any special permissions
        return !(sendPermission != null && !sendPermission.isEmpty());
    }

    private void startBubbleUpdater() {
        try {
            Bukkit.getScheduler().runTaskTimer(plugin, this::updateBubbles, 1L, 1L);
            plugin.logResponse("Bubble updater scheduled");
        } catch (IllegalArgumentException e) {
            plugin.logError("Failed to schedule bubble updater: " + e.getMessage());
        }
    }

    /**
     * Updates bubble positions and cleans up offline players
     */
    private void updateBubbles() {
        try {
            // Update bubble positions for online players
            bubbles.entrySet().removeIf(entry -> {
                try {
                    Player player = Bukkit.getPlayer(entry.getKey());
                    if (player == null || !player.isOnline()) {
                        plugin.getPlatformAdapter().removeBubbles(entry.getValue());
                        return true;
                    }
                    if (!entry.getValue().isEmpty()) {
                        Location newLoc = player.getLocation().add(0, config.getChatBubblesHeight(), 0);
                        plugin.getPlatformAdapter().updateBubblesLocation(entry.getValue(), newLoc);
                    }
                } catch (Exception e) {
                    plugin.logError("Error updating chat bubbles for " + entry.getKey() + ": " + e.getMessage());
                    return true;
                }
                return false;
            });
        } catch (Exception e) {
            plugin.logError("Error in bubble updater: " + e.getMessage());
        }
    }

    private void createBubble(Player player, String message) {
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return; // Don't spawn bubble if player is in spectator mode
        }

        try {
            Location loc = player.getLocation().add(0, config.getChatBubblesHeight(), 0);

            List<?> playerBubbles = plugin.getPlatformAdapter().spawnMultilineBubble(player, message, loc,
                    config.getChatBubblesScale(), config.getChatBubblesScaleX(), config.getChatBubblesScaleY(),
                    config.getChatBubblesScaleZ(), config.getChatBubblesBackgroundColor());

            // Only add bubbles if they were successfully created
            if (playerBubbles != null && !playerBubbles.isEmpty()) {
                bubbles.put(player.getUniqueId(), playerBubbles);
                Runnable removeCreatedBubble = () -> {
                    // A newer message may have replaced this bubble before its timer expires
                    if (bubbles.get(player.getUniqueId()) == playerBubbles) {
                        removeBubble(player);
                    }
                };

                try {
                    Bukkit.getScheduler().runTaskLater(plugin, removeCreatedBubble,
                            config.getChatBubblesDuration() * 20L);
                } catch (IllegalArgumentException e) {
                    plugin.logError(
                            "Failed to schedule bubble removal for player " + player.getName() + ": " + e.getMessage());
                    // Schedule removal using global scheduler as fallback
                    try {
                        Bukkit.getScheduler().runTaskLater(plugin, removeCreatedBubble,
                                config.getChatBubblesDuration() * 20L);
                    } catch (IllegalArgumentException fallbackError) {
                        plugin.logError("Fallback bubble removal scheduling also failed for player " + player.getName()
                                + ": " + fallbackError.getMessage());
                        // Try to remove bubble immediately as last resort
                        try {
                            removeCreatedBubble.run();
                        } catch (Exception immediateError) {
                            plugin.logError("Immediate bubble removal also failed for player " + player.getName() + ": "
                                    + immediateError.getMessage());
                        }
                    }
                }
            } else {
                plugin.logError("Failed to create chat bubbles for player: " + player.getName());
            }
        } catch (Exception e) {
            plugin.logError("Error creating chat bubbles for player " + player.getName() + ": " + e.getMessage());
        }
    }

    private void removeBubble(Player player) {
        try {
            List<?> playerBubbles = bubbles.remove(player.getUniqueId());
            if (playerBubbles != null) {
                plugin.getPlatformAdapter().removeBubbles(playerBubbles);
            }
        } catch (Exception e) {
            plugin.logError("Error removing bubbles for player " + player.getName() + ": " + e.getMessage());
            // Try to clean up the map entry even if removal fails
            try {
                bubbles.remove(player.getUniqueId());
            } catch (Exception cleanupError) {
                plugin.logError("Error cleaning up bubble map for player " + player.getName() + ": "
                        + cleanupError.getMessage());
            }
        }
    }

    /**
     * Builds the matcher used to extract mention candidates from a message.
     * Both patterns are static and compiled once; candidates are always filtered
     * against currently online players afterward (see {@link #handleMentions} and
     * {@link #processMentionColoring}), so extraction never needs to depend on
     * who is online, avoiding per-message pattern compilation and the inconsistent
     * behavior that came from swapping patterns based on the online player count.
     */
    private Matcher getMentionMatcher(String message) {
        Pattern pattern = config.isMentionWithoutAtEnabled()
                ? MentionPatterns.bareMention()
                : MentionPatterns.atMention();
        return pattern.matcher(message);
    }

    private void handleMentions(Player sender, String message, Channel channel, Set<Player> recipients) {
        String messageToCheck = ColorUtil.stripFormatting(message);
        Matcher mentionMatcher = getMentionMatcher(messageToCheck);

        // Collect all the names found into a list and process with Stream API
        List<String> mentionedNames = new ArrayList<>();
        while (mentionMatcher.find()) {
            mentionedNames.add(mentionMatcher.group(1));
        }

        // Process the mentions using Stream API
        mentionedNames.stream()
                .map(Bukkit::getPlayerExact)
                .filter(Objects::nonNull)
                .filter(recipients::contains)
                .filter(mentioned -> ignoreCommand == null || !ignoreCommand.isIgnoring(mentioned, sender))
                .filter(mentioned -> channel.isGlobal() || channel.isInRange(sender, mentioned))
                .filter(mentioned -> channel.canReceive(mentioned))
                .forEach(mentioned -> notifyMentionedPlayer(mentioned, sender));
    }

    private void notifyMentionedPlayer(Player mentioned, Player sender) {
        // Where and how the player is notified comes from mentions.mention-message
        // (message, actionbar, title or bossbar); an empty value notifies nobody.
        mentionNotifier.notifyMentioned(mentioned, sender);

        // Play mention sound if enabled for mention events
        if (config.isMentionSoundEnabled()) {
            try {
                mentioned.playSound(mentioned.getLocation(),
                        config.getMentionSound(),
                        config.getMentionSoundVolume(), config.getMentionSoundPitch());
            } catch (Exception e) {
                plugin.logError("Error playing mention sound: " + e.getMessage());
            }
        }
    }

    public RenderedMention renderRemoteMention(Player sender, String text) {
        if (!config.isMentionsEnabled() || !getMentionMatcher(ColorUtil.stripFormatting(text)).find()) {
            return null;
        }
        try {
            return mentionNotifier.renderNotification(sender);
        } catch (Exception ex) {
            plugin.logError("Could not render remote mention: " + ex.getMessage());
            return null;
        }
    }

    public void notifyRemoteMentions(RenderedMention notification, String text, Channel channel, Set<Player> recipients) {
        if (!config.isMentionsEnabled()) {
            return;
        }
        Set<String> names = new HashSet<>();
        Matcher matcher = getMentionMatcher(ColorUtil.stripFormatting(text));
        while (matcher.find()) {
            names.add(matcher.group(1).toLowerCase(Locale.ROOT));
        }
        for (Player recipient : recipients) {
            if (channel.canReceive(recipient) && names.contains(recipient.getName().toLowerCase(Locale.ROOT))) {
                try {
                    mentionNotifier.showNotification(recipient, notification);
                    if (config.isMentionSoundEnabled()) {
                        recipient.playSound(recipient.getLocation(), config.getMentionSound(),
                                config.getMentionSoundVolume(), config.getMentionSoundPitch());
                    }
                } catch (Exception ex) {
                    plugin.logError("Could not notify remote mention: " + ex.getMessage());
                }
            }
        }
    }

    /**
     * Processes mention coloring in a message for the sender's view
     * 
     * @param message The message to process
     * @return The message with colored mentions
     */
    private String processMentionColoring(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }

        String mentionColor = config.getMentionColor();
        boolean bareNamesAllowed = config.isMentionWithoutAtEnabled();
        Matcher mentionMatcher = getMentionMatcher(message);

        // Use StringBuilder for efficient string manipulation
        StringBuilder coloredMessage = new StringBuilder(message.length() + 32); // Add some buffer for color codes
        int lastEnd = 0;

        while (mentionMatcher.find()) {
            // The bare-name pattern matches every word in the message, so unlike the
            // '@'-only pattern it needs an explicit online-player check here to avoid
            // coloring ordinary words.
            if (bareNamesAllowed && Bukkit.getPlayerExact(mentionMatcher.group(1)) == null) {
                continue;
            }
            // Add text before the mention
            coloredMessage.append(message, lastEnd, mentionMatcher.start());
            // Add the colored mention with reset after it
            coloredMessage.append(mentionColor).append(mentionMatcher.group(0)).append("&r");
            lastEnd = mentionMatcher.end();
        }

        // Add remaining text after the last mention
        coloredMessage.append(message.substring(lastEnd));

        return coloredMessage.toString();
    }

    /**
     * Broadcasts a message to all eligible recipients and returns whether it
     * was delivered to any players.
     *
     * @param sender          The player sending the message
     * @param message         The formatted message component
     * @param channel         The channel being used
     * @param originalMessage The original message content
     * @param recipients      The recipients selected by the channel-message event
     * @return true if the message was delivered to a player other than the sender
     */
    private boolean broadcastMessage(Player sender, Component message, Channel channel, String originalMessage,
                                     Set<Player> recipients) {
        // For console, create a simple message without our color modifications to avoid
        // &f appearing
        String consoleFormat = channel.getFormat();
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                consoleFormat = PlaceholderAPI.setPlaceholders(sender, consoleFormat);
            } catch (Exception e) {
                plugin.logError("Error processing format placeholders for console: " + e.getMessage());
            }
        }
        Component consoleMessage = ColorUtil.parseComponent(
                consoleFormat.replace("{message}", "<nonchat_message>"),
                Placeholder.component("nonchat_message", ColorUtil.parseComponent(originalMessage, sender)));

        // Send to console with processed format
        try {
            MessageUtil.send(Bukkit.getConsoleSender(), consoleMessage);
        } catch (IllegalStateException e) {
            // ANSI console renderer rejects components nested deeper than 128 styles
            MessageUtil.send(Bukkit.getConsoleSender(),
                    Component.text(PlainTextComponentSerializer.plainText().serialize(consoleMessage)));
        }

        boolean deliveredToOtherPlayer = false;
        for (Player recipient : recipients) {
            MessageUtil.send(recipient, message);
            if (!recipient.equals(sender)) {
                deliveredToOtherPlayer = true;
            }
        }
        return deliveredToOtherPlayer;
    }

    /**
     * Sets a player's active channel.
     *
     * @param player    The player
     * @param channelId The channel ID
     * @return true if successful, false if channel not found or not enabled
     */
    public boolean setPlayerChannel(Player player, String channelId) {
        return channelManager.setPlayerChannel(player, channelId);
    }

    /**
     * Gets a player's active channel.
     *
     * @param player The player
     * @return The player's channel
     */
    public Channel getPlayerChannel(Player player) {
        return channelManager.getPlayerChannel(player);
    }

    /**
     * Gets a channel by ID.
     *
     * @param id The channel ID
     * @return The channel, or null if not found
     */
    public Channel getChannel(String id) {
        return channelManager.getChannel(id);
    }

    /**
     * Gets all available channels.
     *
     * @return Collection of all channels
     */
    public java.util.Collection<Channel> getAllChannels() {
        return channelManager.getAllChannels();
    }

    /**
     * Gets all enabled channels.
     *
     * @return Collection of enabled channels
     */
    public java.util.Collection<Channel> getEnabledChannels() {
        return channelManager.getEnabledChannels();
    }

    /**
     * Reloads channels from config.
     */
    public void reloadChannels() {
        channelManager.loadChannels();
    }

    /**
     * Creates a new channel with the specified properties.
     *
     * @param channelId         The unique channel ID
     * @param displayName       The display name for the channel
     * @param format            The message format for the channel
     * @param character         The trigger character, or null for none
     * @param sendPermission    Permission to send to this channel, or empty for
     *                          everyone
     * @param receivePermission Permission to receive from this channel, or
     *                          empty for everyone
     * @param radius            Radius of the channel in blocks, or -1 for global
     * @param cooldown          Cooldown between messages in seconds
     * @param minLength         Minimum message length
     * @param maxLength         Maximum message length, or -1 for unlimited
     * @param switchMessage     Message to be sent when switching channel
     * @return The created channel, or null if the ID already exists
     */
    public Channel createChannel(String channelId, String displayName, String format,
            Character character, String sendPermission, String receivePermission,
            int radius, int cooldown, int minLength, int maxLength, String switchMessage) {
        String prefix = character != null ? String.valueOf(character) : "";
        return channelManager.createChannel(channelId, displayName, format, prefix,
                sendPermission, receivePermission, radius,
                cooldown, minLength, maxLength, switchMessage);
    }

    /**
     * Updates an existing channel with new properties, including Discord
     * channel ID.
     *
     * @param channelId         The channel ID to update
     * @param displayName       The display name for the channel (null to keep
     *                          existing)
     * @param format            The message format for the channel (null to keep
     *                          existing)
     * @param character         The trigger character (null to keep existing, '\0'
     *                          to
     *                          remove)
     * @param sendPermission    Permission to send to this channel (null to keep
     *                          existing)
     * @param receivePermission Permission to receive from this channel (null to
     *                          keep existing)
     * @param radius            Radius of the channel in blocks (-1 for global, null
     *                          to
     *                          keep existing)
     * @param enabled           Whether the channel is enabled (null to keep
     *                          existing)
     * @param cooldown          Cooldown between messages in seconds (null to keep
     *                          existing)
     * @param minLength         Minimum message length (null to keep existing)
     * @param maxLength         Maximum message length (null to keep existing)
     * @param switchMessage     Message to be sent when switching channel (null to keep
     *                          existing)
     * @return True if the channel was updated, false otherwise
     */
    public boolean updateChannel(String channelId, String displayName, String format,
            Character character, String sendPermission, String receivePermission,
            Integer radius, Boolean enabled, Integer cooldown,
            Integer minLength, Integer maxLength, String switchMessage) {
        String prefix = character != null ? String.valueOf(character) : null;
        return channelManager.updateChannel(channelId, displayName, format, prefix,
                sendPermission, receivePermission, radius, enabled,
                cooldown, minLength, maxLength, switchMessage);
    }

    /**
     * Deletes a channel.
     *
     * @param channelId The channel ID to delete
     * @return True if the channel was deleted, false otherwise
     */
    public boolean deleteChannel(String channelId) {
        return channelManager.deleteChannel(channelId);
    }

    /**
     * Sets a new default channel.
     *
     * @param channelId The channel ID to set as default
     * @return True if successful, false if channel doesn't exist or isn't
     *         enabled
     */
    public boolean setDefaultChannel(String channelId) {
        return channelManager.setDefaultChannel(channelId);
    }

    public ChannelManager getChannelManager() {
        return channelManager;
    }

    // Removes player-bound runtime state immediately when a player disconnects
    public void cleanupPlayer(Player player) {
        playerLocks.remove(player.getUniqueId());
        removeBubble(player);
        mentionNotifier.clear(player);
    }

    /**
     * Sets the ignore command instance.
     *
     * @param ignoreCommand The ignore command instance
     */
    public void setIgnoreCommand(IgnoreCommand ignoreCommand) {
        this.ignoreCommand = ignoreCommand;
    }

    /**
     * Cleanup method to remove all bubbles when plugin is disabled
     */
    public void cleanup() {
        if (plugin.getPlatformAdapter() != null) {
            bubbles.values().forEach(plugin.getPlatformAdapter()::removeBubbles);
        }
        bubbles.clear();
        playerLocks.clear();
        mentionNotifier.shutdown();
    }
}
