package com.smartbacklog.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartbacklog.TestData;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BacklogParserTest {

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
}
