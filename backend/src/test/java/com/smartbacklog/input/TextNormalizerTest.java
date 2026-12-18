package com.smartbacklog.input;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextNormalizerTest {

    @Test
    void dropsTheLeadingBom() {
        assertThat(TextNormalizer.forModel("﻿Hello")).isEqualTo("Hello");
    }

    @Test
    void convertsCrLfAndCrToLf() {
        assertThat(TextNormalizer.forModel("a\r\nb\rc")).isEqualTo("a\nb\nc");
    }

    @Test
    void removesControlCharactersButKeepsNewlinesAndTabs() {
        assertThat(TextNormalizer.forModel("a\u0000b\u0007c\u007Fd\u0085e\tf\ng"))
                .isEqualTo("abcde\tf\ng");
    }

    @Test
    void stripsTrailingWhitespaceOnEachLine() {
        assertThat(TextNormalizer.forModel("one  \t\ntwo \nthree")).isEqualTo("one\ntwo\nthree");
    }

    @Test
    void collapsesThreeOrMoreNewlinesToTwo() {
        assertThat(TextNormalizer.forModel("a\n\n\n\n\nb\n\n\nc\n\nd")).isEqualTo("a\n\nb\n\nc\n\nd");
    }

    @Test
    void whitespaceOnlyLinesCountAsBlank() {
        assertThat(TextNormalizer.forModel("a\n  \n\t\n \nb")).isEqualTo("a\n\nb");
    }

    @Test
    void stripsTheWholeTextButChangesNothingElse() {
        assertThat(TextNormalizer.forModel("\n\n  “Quoted” **Bold** – Ünïcode  \n\n"))
                .isEqualTo("“Quoted” **Bold** – Ünïcode");
    }
}
