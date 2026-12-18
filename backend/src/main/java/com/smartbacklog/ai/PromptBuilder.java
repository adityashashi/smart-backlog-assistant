package com.smartbacklog.ai;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.input.BacklogParser;
import com.smartbacklog.input.SourceDocument;
import com.smartbacklog.model.Backlog;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Loads the versioned prompt files and renders the user message by single-pass substitution (SDD §8.2). */
@Component
public class PromptBuilder {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([A-Z_]+)}}");
    private static final Pattern UNSAFE_NAME_CHAR = Pattern.compile("[^A-Za-z0-9._ -]");
    private static final int MAX_NAME_CHARS = 100;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String system;
    private final String userTemplate;

    public PromptBuilder(AppProperties props) {
        var version = props.ai().promptVersion();
        system = load("prompts/system-" + version + ".txt");
        userTemplate = load("prompts/user-" + version + ".txt");
    }

    public AiRequest build(SourceDocument doc, Backlog backlog, String fixtureKey) {
        // Fresh unguessable ids per request: a document cannot forge a closing tag whose id it never saw.
        var docId = tagId();
        var backlogId = tagId();
        while (backlogId.equals(docId)) {
            backlogId = tagId();
        }
        var values = Map.of(
                "DOC_ID", docId,
                "DOC_NAME", sanitizeName(doc.name()),
                "DOC_FORMAT", doc.format().wire(),
                "DOCUMENT_TEXT", doc.text(),
                "BACKLOG_ID", backlogId,
                "ITEM_COUNT", String.valueOf(backlog.items().size()),
                "BACKLOG_JSON", BacklogParser.canonicalJson(backlog));
        // One pass over the template only, so placeholder-like text inside the document is never expanded.
        var user = PLACEHOLDER.matcher(userTemplate).replaceAll(match -> {
            var value = values.get(match.group(1));
            if (value == null) {
                throw new IllegalStateException("unknown prompt placeholder " + match.group());
            }
            return Matcher.quoteReplacement(value);
        });
        return new AiRequest(system, user, fixtureKey);
    }

    /** Keeps the name from breaking out of its {@code name="…"} attribute. */
    static String sanitizeName(String name) {
        var safe = UNSAFE_NAME_CHAR.matcher(name).replaceAll("_");
        return safe.length() > MAX_NAME_CHARS ? safe.substring(0, MAX_NAME_CHARS) : safe;
    }

    private static String tagId() {
        var bytes = new byte[3];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String load(String path) {
        var resource = new ClassPathResource(path);
        if (!resource.exists()) {
            throw new IllegalStateException("prompt file not found on the classpath: " + path);
        }
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read prompt file " + path, e);
        }
    }
}
