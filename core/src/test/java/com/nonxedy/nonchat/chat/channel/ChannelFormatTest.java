package com.nonxedy.nonchat.chat.channel;

import static com.nonxedy.nonchat.test.ComponentAssertions.assertColor;
import static com.nonxedy.nonchat.test.ComponentAssertions.plain;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

class ChannelFormatTest {
    @ParameterizedTest
    @ValueSource(strings = {"%essentials_nickname%", "%essentials_nickname_stripped%", "%player_name%",
            "%player_displayname%", "%PLAYER_NAME%"})
    void separatesTheSenderBeforeAdjacentRankPlaceholdersExpand(String name) {
        String prefix = "§r%luckperms_prefix%";
        String suffix = "§r%luckperms_suffix% §8[&#2b84fb%superior_island_level_format%&8] §8» &#00fbf0{message}";
        ChannelFormat split = ChannelFormat.splitSender(prefix + name + suffix);
        assertEquals(name, split.sender());
        assertEquals(prefix + "<nonchat_sender>" + suffix, split.template());
    }

    @Test
    void ignoresNamesInsideTagArguments() {
        String tags = "<head:%player_name%><hover:show_text:'<green>%player_displayname%'>"
                + "<click:suggest_command:\"/m %player_name% \">rank</click></hover>";
        assertEquals(new ChannelFormat(tags + "{message}", null), ChannelFormat.splitSender(tags + "{message}"));
        assertEquals(new ChannelFormat(tags + "<nonchat_sender> {message}", "%essentials_nickname%"),
                ChannelFormat.splitSender(tags + "%essentials_nickname% {message}"));
    }

    @Test
    void recognizesTheNameBetweenLiteralAngleBrackets() {
        assertEquals(new ChannelFormat("<<nonchat_sender>> {message}", "%essentials_nickname%"),
                ChannelFormat.splitSender("<%essentials_nickname%> {message}"));
    }

    @Test
    void coloredNicknameInAngleBracketsKeepsTheMessageInTheConsole() {
        ChannelFormat format = new ChannelFormat("<<nonchat_sender>> &f{message}", "§dNo§6va");
        Component result = format.renderForConsole(Component.text("hello"));
        assertEquals("<Nova> hello", plain(result));
        assertColor(result, "No", NamedTextColor.LIGHT_PURPLE);
        assertColor(result, "va", NamedTextColor.GOLD);
        assertColor(result, "hello", NamedTextColor.WHITE);
    }
}
