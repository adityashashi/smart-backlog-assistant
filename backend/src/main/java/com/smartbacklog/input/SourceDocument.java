package com.smartbacklog.input;

import java.util.regex.Pattern;

/**
 * A document after type detection, extraction and normalization (SDD §6): {@code text} is exactly what the model
 * sees and what quotes are verified against. {@code pages} is null unless the document is a PDF.
 */
public record SourceDocument(String name, DocumentFormat format, String text, Integer pages) {

    private static final Pattern UNSAFE_NAME_CHAR = Pattern.compile("[^A-Za-z0-9._ -]");

    /** SDD §8.2: a client-chosen file name could otherwise forge a log line or break out of a prompt attribute. */
    public static String safeName(String name) {
        var safe = UNSAFE_NAME_CHAR.matcher(name).replaceAll("_");
        return safe.length() > 100 ? safe.substring(0, 100) : safe;
    }
}
