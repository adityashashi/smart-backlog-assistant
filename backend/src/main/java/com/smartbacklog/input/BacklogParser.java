package com.smartbacklog.input;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.Backlog;
import org.springframework.stereotype.Component;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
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
        throw new UnsupportedOperationException("T-02");
    }

    /** Pretty-printed {@code {"project": …, "items": […]}} with fields in record order and {@code \n} line ends. */
    public static String canonicalJson(Backlog backlog) {
        return CANONICAL.writeValueAsString(backlog);
    }
}
