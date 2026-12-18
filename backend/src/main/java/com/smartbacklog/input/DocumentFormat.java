package com.smartbacklog.input;

import java.util.Locale;

public enum DocumentFormat {
    MARKDOWN,
    TEXT,
    PDF;

    /** The lowercase value used in {@code InputInfo.format} and the prompt's {@code format} attribute. */
    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }
}
