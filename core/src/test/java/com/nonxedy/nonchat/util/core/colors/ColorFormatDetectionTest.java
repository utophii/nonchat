package com.nonxedy.nonchat.util.core.colors;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
}
