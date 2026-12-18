package com.smartbacklog.input;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartbacklog.TestData;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogItem;
import com.smartbacklog.model.ProblemType;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

class BacklogParserTest {

    private final BacklogParser parser = parser(1_000_000, 200);

    @Test
    void absentBacklogIsEmpty() {
        assertThat(parser.parse(null)).isSameAs(Backlog.EMPTY);
    }

    @Test
    void parsesAnObjectRoot() {
        assertThat(parse(TestData.BACKLOG_JSON)).isEqualTo(TestData.BACKLOG);
    }

    @Test
    void parsesABareArrayAsItems() {
        assertThat(parse("[{\"id\": \"A-1\", \"title\": \"T\"}]").items())
                .extracting(BacklogItem::id)
                .containsExactly("A-1");
    }

    @Test
    void appliesDefaultsTrimsStringsAndIgnoresUnknownFields() {
        var backlog = parse("""
                {"exported_at": "2026-12-01", "extra": {"x": 1},
                 "items": [{"id": " A-1 ", "title": " Title ", "estimate": 3, "labels": [" ui "]}]}""");

        assertThat(backlog)
                .isEqualTo(
                        new Backlog("", List.of(new BacklogItem("A-1", "Title", "", "story", "", "", List.of("ui")))));
    }

    @Test
    void rejectsItemsWithoutIdOrTitle() {
        assertInvalid("[{\"id\": \"A-1\", \"title\": \"T\"}, {\"title\": \"T\"}]", "item 2 has no 'id'");
        assertInvalid("[{\"id\": \"A-1\", \"title\": \"  \"}]", "item 1 has no 'title'");
        assertInvalid("[{\"id\": 7, \"title\": \"T\"}]", "item 1 has no 'id'");
    }

    @Test
    void rejectsDuplicateIdsNamingTheId() {
        assertInvalid(
                "[{\"id\": \"PKT-112\", \"title\": \"A\"}, {\"id\": \"PKT-112\", \"title\": \"B\"}]",
                "Backlog id 'PKT-112' appears twice.");
    }

    @Test
    void rejectsInvalidJsonWithLineAndColumnButNoContent() {
        assertThatThrownBy(() -> parse("{\n  \"items\": [\n    {\"id\": secret-token}\n  ]\n}"))
                .isInstanceOfSatisfying(AppException.class, e -> {
                    assertThat(e.type()).isEqualTo(ProblemType.INVALID_BACKLOG);
                    assertThat(e.detail()).matches("Backlog is not valid JSON \\(line 3, column \\d+\\)\\.");
                });
    }

    @Test
    void rejectsOtherRootsAndAMissingItemsArray() {
        assertInvalid("\"text\"", "'items' array");
        assertInvalid("{\"project\": \"P\"}", "'items' array");
    }

    @Test
    void rejectsMoreItemsThanTheLimit() {
        var items = IntStream.rangeClosed(1, 3)
                .mapToObj(i -> "{\"id\": \"A-" + i + "\", \"title\": \"T\"}")
                .collect(Collectors.joining(",", "[", "]"));

        assertThatThrownBy(() -> parser(1_000_000, 2).parse(items.getBytes(UTF_8)))
                .isInstanceOfSatisfying(AppException.class, e -> {
                    assertThat(e.type()).isEqualTo(ProblemType.INPUT_TOO_LARGE);
                    assertThat(e.detail()).contains("3").contains("2");
                });
    }

    @Test
    void rejectsOversizeBytesBeforeParsing() {
        assertThatThrownBy(() -> parser(10, 200).parse("not even json!".getBytes(UTF_8)))
                .isInstanceOfSatisfying(AppException.class, e -> {
                    assertThat(e.type()).isEqualTo(ProblemType.INPUT_TOO_LARGE);
                    assertThat(e.detail()).contains("14").contains("10");
                });
    }

    @Test
    void canonicalJsonOfTheSameBacklogParsedTwiceIsByteIdentical() {
        assertThat(BacklogParser.canonicalJson(parse(TestData.BACKLOG_JSON)))
                .isEqualTo(BacklogParser.canonicalJson(parse(TestData.BACKLOG_JSON)));
    }

    @Test
    void canonicalJsonIsDeterministic() {
        var copy = new Backlog(TestData.BACKLOG.project(), new ArrayList<>(TestData.BACKLOG.items()));

        assertThat(BacklogParser.canonicalJson(copy))
                .isEqualTo(BacklogParser.canonicalJson(TestData.BACKLOG))
                .doesNotContain("\r");
    }

    @Test
    void canonicalJsonKeepsRecordOrderAndPrettyPrints() {
        var backlog =
                new Backlog("P", List.of(new BacklogItem("A-1", "T", "D", "story", "high", "todo", List.of("x"))));

        assertThat(BacklogParser.canonicalJson(backlog)).isEqualTo("""
                        {
                          "project" : "P",
                          "items" : [
                            {
                              "id" : "A-1",
                              "title" : "T",
                              "description" : "D",
                              "type" : "story",
                              "priority" : "high",
                              "status" : "todo",
                              "labels" : [
                                "x"
                              ]
                            }
                          ]
                        }""");
    }

    @Test
    void canonicalJsonOfTheEmptyBacklog() {
        assertThat(BacklogParser.canonicalJson(Backlog.EMPTY)).isEqualTo("""
                        {
                          "project" : "",
                          "items" : [ ]
                        }""");
    }

    static BacklogParser parser(long maxBacklogBytes, int maxBacklogItems) {
        return new BacklogParser(
                JsonMapper.builder().build(),
                new AppProperties(
                        null,
                        new AppProperties.Limits(
                                DataSize.ofMegabytes(5), DataSize.ofBytes(maxBacklogBytes), 150_000, maxBacklogItems),
                        ""));
    }

    private Backlog parse(String json) {
        return parser.parse(json.getBytes(UTF_8));
    }

    private void assertInvalid(String json, String detailPart) {
        assertThatThrownBy(() -> parse(json)).isInstanceOfSatisfying(AppException.class, e -> {
            assertThat(e.type()).isEqualTo(ProblemType.INVALID_BACKLOG);
            assertThat(e.detail()).contains(detailPart);
        });
    }
}
