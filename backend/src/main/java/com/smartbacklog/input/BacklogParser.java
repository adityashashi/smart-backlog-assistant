package com.smartbacklog.input;

import static com.smartbacklog.model.ProblemType.INPUT_TOO_LARGE;
import static com.smartbacklog.model.ProblemType.INVALID_BACKLOG;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogItem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Backlog JSON to {@link Backlog}, and the canonical JSON the prompt and the fixture key use (SDD §6.4). */
@Component
public class BacklogParser {

    /*
     * A fixed mapper instead of Spring's: canonical JSON is hashed into the mock fixture key (SDD §7.5), so no
     * spring.jackson.* setting or platform line separator may change a single byte of it.
     */
    private static final JsonMapper CANONICAL = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
            .defaultPrettyPrinter(new DefaultPrettyPrinter()
                    .withObjectIndenter(new DefaultIndenter("  ", "\n"))
                    .withArrayIndenter(new DefaultIndenter("  ", "\n")))
            .build();

    private final JsonMapper jsonMapper;
    private final AppProperties props;

    public BacklogParser(JsonMapper jsonMapper, AppProperties props) {
        this.jsonMapper = jsonMapper;
        this.props = props;
    }

    /** {@code null} (no backlog supplied) gives {@link Backlog#EMPTY}. */
    public Backlog parse(byte[] jsonOrNull) {
        if (jsonOrNull == null) {
            return Backlog.EMPTY;
        }
        long maxBytes = props.limits().maxBacklogBytes().toBytes();
        if (jsonOrNull.length > maxBytes) {
            throw tooLarge("Backlog file is %,d bytes; the limit is %,d.", jsonOrNull.length, maxBytes);
        }
        var root = readTree(jsonOrNull);
        var items = root.isArray() ? root : root.path("items");
        if (!items.isArray()) {
            throw new AppException(
                    INVALID_BACKLOG, "Backlog must be an array of items or an object with an 'items' array.");
        }
        int maxItems = props.limits().maxBacklogItems();
        if (items.size() > maxItems) {
            throw tooLarge("Backlog has %,d items; the limit is %,d.", items.size(), maxItems);
        }
        var parsed = new ArrayList<BacklogItem>();
        var ids = new HashSet<String>();
        for (var node : items) {
            var item = item(node, parsed.size() + 1);
            if (!ids.add(item.id())) {
                throw new AppException(INVALID_BACKLOG, "Backlog id '%s' appears twice.".formatted(item.id()));
            }
            parsed.add(item);
        }
        return new Backlog(text(root, "project", ""), List.copyOf(parsed));
    }

    private JsonNode readTree(byte[] json) {
        try {
            return jsonMapper.readTree(json);
        } catch (JacksonException e) {
            // The location only: the exception message quotes the offending content, which is untrusted input.
            var at = e.getLocation();
            throw new AppException(
                    INVALID_BACKLOG,
                    "Backlog is not valid JSON (line %d, column %d).".formatted(at.getLineNr(), at.getColumnNr()));
        }
    }

    /** Defaults from SDD §4.1; type, priority and status stay free text because exports disagree on values. */
    private static BacklogItem item(JsonNode node, int position) {
        var id = required(node, "id", position);
        var title = required(node, "title", position);
        var labels = node.path("labels")
                .valueStream()
                .map(label -> label.asString().strip())
                .toList();
        return new BacklogItem(
                id,
                title,
                text(node, "description", ""),
                text(node, "type", "story"),
                text(node, "priority", ""),
                text(node, "status", ""),
                labels);
    }

    private static String required(JsonNode node, String field, int position) {
        var value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new AppException(INVALID_BACKLOG, "Backlog item %d has no '%s'.".formatted(position, field));
        }
        return value.asString().strip();
    }

    private static String text(JsonNode node, String field, String fallback) {
        var value = node.get(field);
        return value == null || value.isNull() ? fallback : value.asString().strip();
    }

    private static AppException tooLarge(String template, Object... numbers) {
        return new AppException(INPUT_TOO_LARGE, String.format(Locale.ROOT, template, numbers));
    }

    /** Pretty-printed {@code {"project": …, "items": […]}} with fields in record order and {@code \n} line ends. */
    public static String canonicalJson(Backlog backlog) {
        return CANONICAL.writeValueAsString(backlog);
    }
}
