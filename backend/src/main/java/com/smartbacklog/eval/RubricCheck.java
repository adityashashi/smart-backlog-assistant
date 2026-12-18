package com.smartbacklog.eval;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * One rubric check (SDD §14.3), mapped straight from the rubric JSON. One flat record: the six types share a handful
 * of optional parameters, and a record per type would cost more lines than the evaluator.
 */
public record RubricCheck(
        String id,
        String type,
        String description,
        Boolean required,
        String pattern,
        String scope,
        List<String> categoryIn,
        String roleMatches,
        List<String> relatedBacklogIdsInclude,
        List<String> priorityIn,
        Boolean requireMatch,
        Double min,
        Double max,
        List<String> sections) {

    // A misspelt section would make absent_in pass vacuously, so the names are checked at load time.
    private static final List<String> SECTIONS = List.of(
            "stories keyRequirements openQuestions assumptions outOfScope duplicates conflicts gaps itemsToUpdate"
                    .split(" "));

    /** A bad check is a harness bug, so it fails rubric loading (exit 1) instead of scoring as a model failure. */
    public RubricCheck {
        required = !Boolean.FALSE.equals(required);
        requireMatch = !Boolean.FALSE.equals(requireMatch);
        categoryIn = Objects.requireNonNullElse(categoryIn, List.of());
        relatedBacklogIdsInclude = Objects.requireNonNullElse(relatedBacklogIdsInclude, List.of());
        priorityIn = Objects.requireNonNullElse(priorityIn, List.of());
        sections = Objects.requireNonNullElse(sections, List.of());
        var missing = switch (String.valueOf(type)) {
            case "story_count" -> min == null || max == null ? "min and max" : null;
            case "story_present" -> pattern == null ? "pattern" : null;
            case "story_priority" -> pattern == null || priorityIn.isEmpty() ? "pattern and priorityIn" : null;
            case "must_share_max" -> max == null ? "max" : null;
            case "mentioned_in", "absent_in" -> pattern == null || sections.isEmpty() ? "pattern and sections" : null;
            default -> throw invalid(id, "unknown type '" + type + "'");
        };
        if (missing != null) throw invalid(id, type + " needs " + missing);
        try {
            regex(pattern);
            regex(roleMatches);
        } catch (PatternSyntaxException e) {
            throw invalid(id, "invalid regex: " + e.getDescription());
        }
        for (var section : sections) {
            if (!SECTIONS.contains(section)) throw invalid(id, "unknown section '" + section + "'");
        }
    }

    /** Case-insensitive and applied with {@code find()}, as SDD §14.3 fixes it; null when the parameter is absent. */
    static Pattern regex(String text) {
        return text == null ? null : Pattern.compile(text, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private static IllegalArgumentException invalid(String id, String problem) {
        return new IllegalArgumentException("rubric check " + id + ": " + problem);
    }
}
