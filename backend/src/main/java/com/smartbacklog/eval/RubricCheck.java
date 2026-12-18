package com.smartbacklog.eval;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import tools.jackson.databind.JsonNode;

/**
 * One rubric check (SDD §14.3). The type-specific parameters stay as JSON: eleven types share a dozen optional
 * fields, and a typed record per type would cost more lines than the evaluator itself.
 */
public record RubricCheck(String id, Type type, String description, boolean required, JsonNode params) {

    // A misspelt section would make absent_in pass vacuously, so the names are checked at load time.
    private static final List<String> SECTIONS = List.of(
            "stories keyRequirements openQuestions assumptions outOfScope duplicates conflicts gaps itemsToUpdate"
                    .split(" "));

    /** Each type with the parameters it cannot do without. */
    public enum Type {
        STORY_COUNT("min", "max"),
        STORY_PRESENT("pattern"),
        STORY_ABSENT("pattern"),
        STORY_PRIORITY("pattern", "priorityIn"),
        MUST_SHARE_MAX("max"),
        DUPLICATE_FLAGGED("backlogId"),
        ITEM_UPDATE_FLAGGED("backlogId"),
        CONFLICT_FLAGGED("pattern"),
        OPEN_QUESTION("pattern"),
        MENTIONED_IN("pattern", "sections"),
        ABSENT_IN("pattern", "sections");

        private final List<String> params;

        Type(String... params) {
            this.params = List.of(params);
        }

        public String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A bad check is a harness bug, so it fails loading (exit 1) instead of scoring as a model failure. */
    static RubricCheck from(JsonNode node) {
        var id = node.path("id").asString("");
        var typeName = node.path("type").asString("");
        var type = List.of(Type.values()).stream()
                .filter(t -> t.wire().equals(typeName))
                .findFirst()
                .orElseThrow(() -> invalid(id, "unknown type '" + typeName + "'"));
        type.params.stream().filter(p -> !node.has(p)).findFirst().ifPresent(p -> {
            throw invalid(id, "missing parameter '" + p + "'");
        });
        var check = new RubricCheck(
                id,
                type,
                node.path("description").asString(""),
                node.path("required").asBoolean(true),
                node);
        for (var name : List.of("pattern", "andPattern", "roleMatches")) {
            try {
                check.regex(name);
            } catch (PatternSyntaxException e) {
                throw invalid(id, "invalid " + name + ": " + e.getDescription());
            }
        }
        check.list("sections").stream()
                .filter(s -> !SECTIONS.contains(s))
                .findFirst()
                .ifPresent(s -> {
                    throw invalid(id, "unknown section '" + s + "'");
                });
        return check;
    }

    /** Case-insensitive and applied with {@code find()}, as SDD §14.3 fixes it; null when the parameter is absent. */
    Pattern regex(String name) {
        var text = text(name);
        return text == null ? null : Pattern.compile(text, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    String text(String name) {
        return params.hasNonNull(name) ? params.get(name).asString() : null;
    }

    List<String> list(String name) {
        return params.path(name).valueStream().map(JsonNode::asString).toList();
    }

    double number(String name) {
        return params.path(name).asDouble();
    }

    boolean flag(String name, boolean defaultValue) {
        return params.path(name).asBoolean(defaultValue);
    }

    private static IllegalArgumentException invalid(String id, String problem) {
        return new IllegalArgumentException("rubric check " + id + ": " + problem);
    }
}
