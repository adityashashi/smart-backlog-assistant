package com.smartbacklog.input;

import java.util.regex.Pattern;

/** The SDD §6.2 normalization every document goes through before the model, the validator and the fixture key. */
public final class TextNormalizer {

    private static final Pattern LINE_BREAK = Pattern.compile("\r\n?");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\n\t]]");
    private static final Pattern TRAILING_SPACE = Pattern.compile("\\h+$", Pattern.MULTILINE);
    private static final Pattern BLANK_LINES = Pattern.compile("\n{3,}");

    private TextNormalizer() {}

    /** Whitespace and control characters only: no case folding or Unicode normalization, so quotes stay verbatim. */
    public static String forModel(String text) {
        var noBom = text.startsWith("﻿") ? text.substring(1) : text;
        var lf = LINE_BREAK.matcher(noBom).replaceAll("\n");
        var visible = CONTROL.matcher(lf).replaceAll("");
        var trimmed = TRAILING_SPACE.matcher(visible).replaceAll("");
        return BLANK_LINES.matcher(trimmed).replaceAll("\n\n").strip();
    }
}
