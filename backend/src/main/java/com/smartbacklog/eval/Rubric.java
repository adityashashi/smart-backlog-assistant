package com.smartbacklog.eval;

import java.nio.file.Path;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/** A {@code samples/rubrics/*.json} file: the sample header plus its checks (SDD §14.3). */
public record Rubric(String id, String input, String backlog, List<RubricCheck> checks) {

    static Rubric load(Path file, JsonMapper jsonMapper) {
        var root = jsonMapper.readTree(file.toFile());
        for (var field : List.of("id", "input", "backlog", "checks")) {
            if (!root.hasNonNull(field)) {
                throw new IllegalArgumentException("rubric " + file.getFileName() + ": missing '" + field + "'");
            }
        }
        return new Rubric(
                root.get("id").asString(),
                root.get("input").asString(),
                root.get("backlog").asString(),
                root.get("checks").valueStream().map(RubricCheck::from).toList());
    }
}
