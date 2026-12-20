package com.nonxedy.nonchat.chat.channel;

import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.nonxedy.nonchat.util.chat.formatting.HoverTextUtil;
import com.nonxedy.nonchat.util.core.colors.ColorUtil;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** Keeps the visible sender separate from the rank, suffix and message during expansion. */
public record ChannelFormat(String template, String sender) {
    private static final Pattern NAME = Pattern.compile(
            "%(?:player_name|player_displayname|essentials_nickname(?:_stripped)?)%", Pattern.CASE_INSENSITIVE);
    private static final Pattern NON_TEXT = Pattern.compile(
            "\\{message\\}|[&§](?:#[0-9a-f]{6}|[0-9a-fk-orx])|<(?=[!#/a-z])(?:[^'\"<>]++|'[^']*'|\"[^\"]*\")*+>",
            Pattern.CASE_INSENSITIVE);

    static ChannelFormat forPlayer(String format, Player player) {
        ChannelFormat resolved = resolve(format, player);
        if (resolved.sender != null) return resolved;
        // Literal names and other expansions can still show the account name.
        return splitSender(resolved.template, Pattern.compile(Pattern.quote(player.getName())));
    }

    public static ChannelFormat resolve(String format, Player player) {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                ChannelFormat parts = splitSender(format);
                String sender = parts.sender == null ? null : PlaceholderAPI.setPlaceholders(player, parts.sender);
                return new ChannelFormat(PlaceholderAPI.setPlaceholders(player, parts.template), sender);
            } catch (Exception e) {
                Bukkit.getLogger().log(Level.WARNING, "Error processing format placeholders: {0}", e.getMessage());
            }
        }
        return new ChannelFormat(format, null);
    }

    static ChannelFormat splitSender(String format) {
        return splitSender(format, NAME);
    }

    private static ChannelFormat splitSender(String format, Pattern name) {
        Matcher tags = NON_TEXT.matcher(format);
        Matcher names = name.matcher(format);
        int start = 0;
        // A name in a head, command or tooltip argument must remain part of that tag.
        while (true) {
            boolean hasTag = tags.find();
            if (names.region(start, hasTag ? tags.start() : format.length()).find()) {
                String template = format.substring(0, names.start()) + "<nonchat_sender>" + format.substring(names.end());
                return new ChannelFormat(template, names.group());
            }
            if (!hasTag) return new ChannelFormat(format, null);
            start = tags.end();
        }
    }

    TagResolver senderResolver(Player player, HoverTextUtil hover) {
        if (sender == null) return TagResolver.empty();
        Component label = sender.equals(player.getName())
                ? hover.createHoverableText(sender, player)
                : hover.addHoverToComponent(ColorUtil.parseComponent(sender), player);
        return Placeholder.component("nonchat_sender", label);
    }

    public Component renderForConsole(Component body) {
        TagResolver name = sender == null ? TagResolver.empty()
                : Placeholder.component("nonchat_sender", ColorUtil.parseComponent(sender));
        return render(name, body);
    }

    Component render(TagResolver name, Component body) {
        String withBody = template.contains("{message}")
                ? template.replace("{message}", "<nonchat_message>") : template + "<nonchat_message>";
        return ColorUtil.parseComponent(withBody, name, Placeholder.component("nonchat_message", body));
    }
}
