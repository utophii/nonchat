package com.nonxedy.nonchat.util.core.colors;

import static com.nonxedy.nonchat.test.ComponentAssertions.glyphs;
import static com.nonxedy.nonchat.test.ComponentAssertions.plain;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.kyori.adventure.text.Component;

class ColorFormatDetectionTest {

    @ParameterizedTest
    @ValueSource(strings = {"<red>hi", "hi</red>", "<bold>hi", "<gradient:red:blue>hi", "<#FFAFFB>hi",
            "<click:run_command:'/op'>hi", "<newline>", "<br>"})
    void detectsMiniMessageTags(String input) {
        assertEquals(ColorFormat.MINI_MESSAGE, ColorUtil.detectFormat(input));
        assertTrue(ColorUtil.hasColorCodes(input));
        assertTrue(ColorUtil.containsMiniMessageTags(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hi", "a < b > c", "<3", "<>", "1 <= 2"})
    void ignoresTextWithoutTags(String input) {
        assertEquals(ColorFormat.NONE, ColorUtil.detectFormat(input));
        assertFalse(ColorUtil.hasColorCodes(input));
        assertFalse(ColorUtil.containsMiniMessageTags(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<red>hi</red>", "<gradient:red:blue>hi</gradient>", "<bold>hi"})
    void stripsMiniMessageTagsOnly(String input) {
        assertEquals("hi", ColorUtil.stripFormatting(input, ColorFormat.MINI_MESSAGE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\<red>hi", "\\\\\\<red>hi", "&&aahi", "<<red>red>hi", "&<red>ahi", "&&#123456#123456hi"})
    void fullStripRemovesFormattingLeftByOnePass(String input) {
        assertNotEquals("hi", ColorUtil.stripFormatting(input));
        assertEquals("hi", ColorUtil.stripFormattingFully(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a < b > c", "<newline> stays", "\\ alone", "& alone", "5 &z", "<3", "[item] <lol>"})
    void fullStripKeepsInertText(String input) {
        assertEquals(input, ColorUtil.stripFormattingFully(input));
    }

    @Test
    void fullyStrippedTextIsInertWhenParsedAgain() {
        String[] pieces = {"<", ">", "/", "\\", "&", "§", "#", "x", "a", "l", "r", "1", "f", ":", "'", " ",
                "red", "bold", "gradient", "reset", "#123456", "newline"};
        Random random = new Random(83);
        for (int run = 0; run < 20_000; run++) {
            StringBuilder input = new StringBuilder();
            for (int i = random.nextInt(24); i >= 0; i--) input.append(pieces[random.nextInt(pieces.length)]);
            String stripped = ColorUtil.stripFormattingFully(input.toString());
            assertEquals(stripped, ColorUtil.stripFormatting(stripped), input::toString);
            Component parsed = ColorUtil.parseMessageComponent(stripped, null);
            assertEquals(stripped, plain(parsed), input::toString);
            assertTrue(glyphs(parsed).stream().allMatch(g -> g.style().isEmpty()), input::toString);
        }
    }
}
