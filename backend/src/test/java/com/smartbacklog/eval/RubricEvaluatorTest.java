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
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class RubricEvaluatorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final BacklogResult RESULT = TestData.RESULT;
    /** Two conditions on the same element, the SDD §14.3 lookahead idiom. */
    private static final String BOTH = "(?=[\\s\\S]*%s)(?=[\\s\\S]*%s)";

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
                arguments(RESULT, in("mentioned_in", "ARCHIVED", "openQuestions"), true),
                arguments(RESULT, in("mentioned_in", "timeout", "openQuestions"), false),
                // The SDD §14.3 idioms that replaced the old fixed-section types: full story text, an exact id line,
                // and lookaheads for two conditions on the same element.
                arguments(RESULT, in("absent_in", "pdf", "stories"), true),
                arguments(RESULT, in("absent_in", "header row", "stories"), false),
                arguments(RESULT, in("absent_in", BOTH.formatted("export", "minutes"), "stories"), true),
                arguments(RESULT, in("absent_in", BOTH.formatted("export", "\\b10 s\\b"), "stories"), false),
                arguments(WITH_FINDINGS, in("mentioned_in", "(?m:^LUM-8$)", "duplicates"), true),
                arguments(WITH_FINDINGS, in("mentioned_in", "(?m:^LUM-3$)", "duplicates"), false),
                arguments(RESULT, in("mentioned_in", "(?m:^LUM-3$)", "itemsToUpdate"), true),
                arguments(RESULT, in("mentioned_in", BOTH.formatted("(?m:^LUM-3$)", "button"), "itemsToUpdate"), true),
                arguments(RESULT, in("mentioned_in", BOTH.formatted("(?m:^LUM-3$)", "delete"), "itemsToUpdate"), false),
                arguments(RESULT, in("mentioned_in", "(?m:^LUM-8$)", "itemsToUpdate"), false),
                arguments(WITH_FINDINGS, in("mentioned_in", BOTH.formatted("6 s", "(?m:^LUM-8$)"), "conflicts"), true),
                arguments(WITH_FINDINGS, in("mentioned_in", BOTH.formatted("6 s", "(?m:^LUM-3$)"), "conflicts"), false),
                arguments(RESULT, in("mentioned_in", "seconds", "conflicts"), false),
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
            var rubrics = files.map(file -> JSON.readValue(file.toFile(), Rubric.class))
                    .toList();

            assertThat(rubrics).extracting(Rubric::id).containsExactlyInAnyOrder("sample-1", "sample-2", "sample-3");
            assertThat(rubrics).allSatisfy(rubric -> assertThat(rubric.checks()).isNotEmpty());
            assertThat(rubrics.stream().flatMap(r -> r.checks().stream()).map(RubricCheck::type))
                    .containsAll(List.of(
                            "story_count",
                            "story_present",
                            "story_priority",
                            "must_share_max",
                            "mentioned_in",
                            "absent_in"));
        }
    }

    @Test
    void requiredDefaultsToTrue() {
        var check = "{\"id\": \"A\", " + in("mentioned_in", "x", "gaps");
        assertThat(check(check + "}").required()).isTrue();
        assertThat(check(check + ", \"required\": false}").required()).isFalse();
    }

    /** A bad check is a harness bug: loading the rubric fails, naming the check (SDD §14.3). */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "\"type\": \"story_vibes\", \"pattern\": \"x\"                         | unknown type 'story_vibes'",
                "\"type\": \"open_question\", \"pattern\": \"x\"                       | unknown type 'open_question'",
                "\"type\": \"mentioned_in\", \"pattern\": \"x\"                        | needs pattern and sections",
                "\"type\": \"story_count\", \"min\": 1                                 | needs min and max",
                "\"type\": \"story_present\", \"pattern\": \"(\"                       | invalid regex",
                "\"type\": \"mentioned_in\", \"pattern\": \"x\", \"sections\": [\"epics\"] | unknown section 'epics'"
            })
    void aBadCheckFailsRubricLoadingWithTheCheckId(String params, String problem) {
        var rubric = """
                {"id": "sample-9", "title": "t", "useCase": "a", "input": "inputs/x.md", "backlog": "b.json",
                 "checks": [{"id": "S9-04", %s}]}
                """.formatted(params);

        assertThatThrownBy(() -> JSON.readValue(rubric, Rubric.class))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("rubric check S9-04: ")
                .hasMessageContaining(problem);
    }

    private static String detail(String params) {
        return RubricEvaluator.evaluate(check("{\"id\": \"X\", " + params + "}"), RESULT)
                .detail();
    }

    private static String in(String type, String pattern, String section) {
        return "\"type\": \"%s\", \"pattern\": %s, \"sections\": [\"%s\"]"
                .formatted(type, JSON.writeValueAsString(pattern), section);
    }

    private static RubricCheck check(String json) {
        return JSON.readValue(json, RubricCheck.class);
    }
}
