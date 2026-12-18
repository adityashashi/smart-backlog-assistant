package com.smartbacklog.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.smartbacklog.TestData;
import com.smartbacklog.model.BacklogAnalysis;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.Conflict;
import com.smartbacklog.model.Duplicate;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class RubricEvaluatorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final BacklogResult RESULT = TestData.RESULT;

    /** TestData's result plus one duplicate and one conflict, which TestData leaves empty. */
    private static final BacklogResult WITH_FINDINGS = new BacklogResult(
            RESULT.summary(),
            RESULT.stories(),
            new BacklogAnalysis(
                    List.of(new Duplicate("R2", "LUM-8", "Both are about slow loading.")),
                    List.of(new Conflict(
                            "Ten seconds for export vs 6 s to open the library.", List.of("R2"), List.of("LUM-8"))),
                    RESULT.backlogAnalysis().gaps(),
                    RESULT.backlogAnalysis().itemsToUpdate()),
            RESULT.openQuestions(),
            RESULT.assumptions());

    private static final BacklogResult NO_STORIES = new BacklogResult(
            RESULT.summary(), List.of(), RESULT.backlogAnalysis(), RESULT.openQuestions(), RESULT.assumptions());

    static Stream<Arguments> checks() {
        return Stream.of(
                arguments(RESULT, "\"type\": \"story_count\", \"min\": 1, \"max\": 2", true),
                arguments(RESULT, "\"type\": \"story_count\", \"min\": 3, \"max\": 6", false),
                arguments(RESULT, "\"type\": \"story_present\", \"pattern\": \"CSV\"", true),
                arguments(RESULT, "\"type\": \"story_present\", \"pattern\": \"pause|cancel\"", false),
                // "header row" appears only in an acceptance criterion, which core text leaves out.
                arguments(
                        RESULT, "\"type\": \"story_present\", \"pattern\": \"header row\", \"scope\": \"full\"", true),
                arguments(RESULT, "\"type\": \"story_present\", \"pattern\": \"header row\"", false),
                arguments(
                        RESULT,
                        "\"type\": \"story_present\", \"pattern\": \"ten seconds\", \"categoryIn\": [\"PERFORMANCE\"]",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"story_present\", \"pattern\": \"ten seconds\", \"categoryIn\": [\"UX\"]",
                        false),
                arguments(
                        RESULT,
                        "\"type\": \"story_present\", \"pattern\": \"export\", \"roleMatches\": \"large library\"",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"story_present\", \"pattern\": \"export\", \"roleMatches\": \"librarian\"",
                        false),
                arguments(
                        RESULT,
                        "\"type\": \"story_present\", \"pattern\": \"csv\", \"relatedBacklogIdsInclude\": [\"LUM-3\"]",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"story_present\", \"pattern\": \"csv\", \"relatedBacklogIdsInclude\": [\"LUM-3\", \"LUM-8\"]",
                        false),
                arguments(RESULT, "\"type\": \"story_absent\", \"pattern\": \"pdf\"", true),
                arguments(RESULT, "\"type\": \"story_absent\", \"pattern\": \"header row\"", false),
                arguments(
                        RESULT,
                        "\"type\": \"story_absent\", \"pattern\": \"export\", \"andPattern\": \"minutes\"",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"story_absent\", \"pattern\": \"export\", \"andPattern\": \"\\\\b10 s\\\\b\"",
                        false),
                arguments(
                        RESULT, "\"type\": \"story_priority\", \"pattern\": \"csv\", \"priorityIn\": [\"MUST\"]", true),
                arguments(
                        RESULT,
                        "\"type\": \"story_priority\", \"pattern\": \"ten seconds\", \"priorityIn\": [\"MUST\"]",
                        false),
                arguments(
                        RESULT,
                        "\"type\": \"story_priority\", \"pattern\": \"insurance\", \"priorityIn\": [\"SHOULD\"], \"requireMatch\": false",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"story_priority\", \"pattern\": \"insurance\", \"priorityIn\": [\"SHOULD\"]",
                        false),
                arguments(RESULT, "\"type\": \"must_share_max\", \"max\": 0.5", true),
                arguments(RESULT, "\"type\": \"must_share_max\", \"max\": 0.4", false),
                arguments(NO_STORIES, "\"type\": \"must_share_max\", \"max\": 1.0", false),
                arguments(WITH_FINDINGS, "\"type\": \"duplicate_flagged\", \"backlogId\": \"LUM-8\"", true),
                arguments(WITH_FINDINGS, "\"type\": \"duplicate_flagged\", \"backlogId\": \"LUM-3\"", false),
                arguments(RESULT, "\"type\": \"item_update_flagged\", \"backlogId\": \"LUM-3\"", true),
                arguments(
                        RESULT,
                        "\"type\": \"item_update_flagged\", \"backlogId\": \"LUM-3\", \"pattern\": \"button\"",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"item_update_flagged\", \"backlogId\": \"LUM-3\", \"pattern\": \"delete\"",
                        false),
                arguments(RESULT, "\"type\": \"item_update_flagged\", \"backlogId\": \"LUM-8\"", false),
                arguments(
                        WITH_FINDINGS,
                        "\"type\": \"conflict_flagged\", \"pattern\": \"6 s\", \"backlogIdsInclude\": [\"LUM-8\"]",
                        true),
                arguments(
                        WITH_FINDINGS,
                        "\"type\": \"conflict_flagged\", \"pattern\": \"6 s\", \"backlogIdsInclude\": [\"LUM-3\"]",
                        false),
                arguments(RESULT, "\"type\": \"conflict_flagged\", \"pattern\": \"seconds\"", false),
                arguments(RESULT, "\"type\": \"open_question\", \"pattern\": \"ARCHIVED\"", true),
                arguments(RESULT, "\"type\": \"open_question\", \"pattern\": \"timeout\"", false),
                arguments(
                        RESULT,
                        "\"type\": \"mentioned_in\", \"pattern\": \"column layout\", \"sections\": [\"gaps\"]",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"mentioned_in\", \"pattern\": \"column layout\", \"sections\": [\"openQuestions\", \"assumptions\"]",
                        false),
                arguments(
                        RESULT,
                        "\"type\": \"absent_in\", \"pattern\": \"delet|remov\", \"sections\": [\"itemsToUpdate\"]",
                        true),
                arguments(
                        RESULT,
                        "\"type\": \"absent_in\", \"pattern\": \"button\", \"sections\": [\"itemsToUpdate\"]",
                        false));
    }

    @ParameterizedTest
    @MethodSource
    void checks(BacklogResult result, String params, boolean passed) {
        var check = check("{\"id\": \"X-01\", \"description\": \"d\", " + params + "}");

        var outcome = RubricEvaluator.evaluate(check, result);

        assertThat(outcome.passed()).as(outcome.detail()).isEqualTo(passed);
        assertThat(outcome.id()).isEqualTo("X-01");
        assertThat(outcome.detail()).isNotBlank().doesNotContain("\n");
    }

    /** Each section's element text, including ids and joined id lists, is searchable (SDD §14.3). */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "stories:header row",
                "keyRequirements:five thousand books",
                "openQuestions:archived books",
                "assumptions:reading-list view",
                "outOfScope:PDF export",
                "duplicates:slow loading",
                "duplicates:(?m)^LUM-8$",
                "conflicts:(?m)^R2$",
                "gaps:(?m)^S1$",
                "itemsToUpdate:Export button"
            })
    void everySectionIsSearchable(String sectionAndPattern) {
        var section = sectionAndPattern.substring(0, sectionAndPattern.indexOf(':'));
        var pattern = sectionAndPattern.substring(section.length() + 1);
        var check = check("{\"id\": \"X-02\", \"type\": \"mentioned_in\", \"description\": \"d\", \"sections\": [\""
                + section + "\"], \"pattern\": " + JSON.writeValueAsString(pattern) + "}");

        assertThat(RubricEvaluator.evaluate(check, WITH_FINDINGS).passed()).isTrue();
    }

    @Test
    void detailsNameWhatFailed() {
        assertThat(detail("\"type\": \"story_present\", \"pattern\": \"pause|cancel\""))
                .isEqualTo("no story core text matched /pause|cancel/");
        assertThat(detail("\"type\": \"story_priority\", \"pattern\": \"ten seconds\", \"priorityIn\": [\"MUST\"]"))
                .isEqualTo("matched S2 but priority SHOULD not in [MUST]");
        assertThat(detail("\"type\": \"story_count\", \"min\": 3, \"max\": 6")).isEqualTo("2 stories, expected 3-6");
        assertThat(detail("\"type\": \"must_share_max\", \"max\": 0.4")).isEqualTo("MUST share 0.50 (1/2), max 0.40");
    }

    @Test
    void sampleRubricsLoad() throws IOException {
        try (var files = Files.list(EvalRunnerTest.realSamplesDir().resolve("rubrics"))) {
            var rubrics = files.map(file -> Rubric.load(file, JSON)).toList();

            assertThat(rubrics).extracting(Rubric::id).containsExactlyInAnyOrder("sample-1", "sample-2", "sample-3");
            assertThat(rubrics).allSatisfy(rubric -> assertThat(rubric.checks()).isNotEmpty());
            assertThat(rubrics.stream().flatMap(r -> r.checks().stream()).map(RubricCheck::type))
                    .containsAll(List.of(RubricCheck.Type.values()));
        }
    }

    @Test
    void requiredDefaultsToTrue() {
        assertThat(check("{\"id\": \"A\", \"type\": \"open_question\", \"pattern\": \"x\"}")
                        .required())
                .isTrue();
        assertThat(check("{\"id\": \"A\", \"type\": \"open_question\", \"pattern\": \"x\", \"required\": false}")
                        .required())
                .isFalse();
    }

    @Test
    void unknownTypeFailsLoadingWithTheCheckId(@TempDir Path dir) throws IOException {
        assertThatThrownBy(() -> load(dir, "{\"id\": \"S9-04\", \"type\": \"story_vibes\", \"pattern\": \"x\"}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("S9-04")
                .hasMessageContaining("story_vibes");
    }

    @Test
    void missingParameterFailsLoadingWithTheCheckId(@TempDir Path dir) throws IOException {
        assertThatThrownBy(() -> load(dir, "{\"id\": \"S9-05\", \"type\": \"mentioned_in\", \"pattern\": \"x\"}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("S9-05")
                .hasMessageContaining("sections");
    }

    @Test
    void invalidPatternFailsLoadingWithTheCheckId(@TempDir Path dir) throws IOException {
        assertThatThrownBy(() -> load(dir, "{\"id\": \"S9-06\", \"type\": \"open_question\", \"pattern\": \"(\"}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("S9-06");
    }

    @Test
    void unknownSectionFailsLoadingWithTheCheckId(@TempDir Path dir) throws IOException {
        assertThatThrownBy(
                        () -> load(
                                dir,
                                "{\"id\": \"S9-07\", \"type\": \"mentioned_in\", \"pattern\": \"x\", \"sections\": [\"epics\"]}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("S9-07")
                .hasMessageContaining("epics");
    }

    private static String detail(String params) {
        return RubricEvaluator.evaluate(check("{\"id\": \"X\", " + params + "}"), RESULT)
                .detail();
    }

    private static RubricCheck check(String json) {
        return RubricCheck.from(JSON.readTree(json));
    }

    private static Rubric load(Path dir, String checkJson) throws IOException {
        var file = dir.resolve("sample-9.json");
        Files.writeString(file, """
                {"id": "sample-9", "title": "t", "useCase": "a", "description": "d",
                 "input": "inputs/x.md", "backlog": "backlogs/x.json", "checks": [%s]}
                """.formatted(checkJson));
        return Rubric.load(file, JSON);
    }
}
