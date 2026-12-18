package com.smartbacklog.input;

import com.smartbacklog.config.AppProperties;
import org.springframework.stereotype.Component;

/** Type detection, UTF-8 decoding, PDF extraction, normalization and size limits (SDD §6.1–§6.3). */
@Component
public class DocumentReader {

    private final AppProperties props;

    public DocumentReader(AppProperties props) {
        this.props = props;
    }

    /** An uploaded or CLI file; {@code name} is the original file name. */
    public SourceDocument read(String name, byte[] bytes) {
        throw new UnsupportedOperationException("T-02");
    }

    /** Pasted text: format {@code TEXT}, name {@code pasted-text}. */
    public SourceDocument readText(String text) {
        throw new UnsupportedOperationException("T-02");
    }
}
