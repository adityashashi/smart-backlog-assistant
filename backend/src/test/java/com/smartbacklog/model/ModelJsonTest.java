package com.smartbacklog.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartbacklog.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "app.ai.mode=mock")
class ModelJsonTest {

    // Written by hand (camelCase, uppercase enums) as the model would return it; mirrors TestData.RESULT.
    private static final String RESULT_JSON = """
            {
              "summary": {
                "overview": "The sprint adds a CSV export of the reading list with a ten-second performance target.",
                "keyRequirements": [
                  {"id": "R1", "statement": "Users can export their reading list as CSV from the settings page.",
                   "sourceQuote": "Users must be able to export their reading list as a CSV file from the settings page",
                   "kind": "FUNCTIONAL"},
                  {"id": "R2", "statement": "An export of 5,000 books finishes within ten seconds.",
                   "sourceQuote": "The export has to finish within ten seconds for a list of five thousand books",
                   "kind": "NON_FUNCTIONAL"}
                ],
                "outOfScope": ["PDF export"]
              },
              "stories": [
                {"id": "S1", "title": "Export the reading list as CSV", "role": "reader",
                 "goal": "to export my reading list as a CSV file", "benefit": "I can use my list in other tools",
                 "description": "The export is started from the settings page.",
                 "acceptanceCriteria": [
                   {"given": "a reader with books in their list", "when": "they choose Export on the settings page",
                    "then": "a CSV file with one row per book downloads"},
                   {"given": "a reader with an empty list", "when": "they choose Export",
                    "then": "a CSV file with only the header row downloads"}
                 ],
                 "priority": "MUST", "priorityRationale": "Customers keep asking for it.",
                 "category": "FEATURE", "estimate": "M", "sourceRefs": ["R1"], "relatedBacklogIds": ["LUM-3"]},
                {"id": "S2", "title": "Keep large exports under ten seconds", "role": "reader with a large library",
                 "goal": "my export to finish quickly", "benefit": "I do not give up waiting",
                 "description": "Lists of up to five thousand books must export within ten seconds.",
                 "acceptanceCriteria": [
                   {"given": "a list of 5,000 books", "when": "the reader exports it",
                    "then": "the file is ready within 10 s"},
                   {"given": "an export in progress", "when": "it is still running after 10 s",
                    "then": "the run is logged as slow"}
                 ],
                 "priority": "SHOULD", "priorityRationale": "The notes state a time limit but no release date.",
                 "category": "PERFORMANCE", "estimate": "S", "sourceRefs": ["R2"], "relatedBacklogIds": []}
              ],
              "backlogAnalysis": {
                "duplicates": [],
                "conflicts": [],
                "gaps": [{"description": "Nobody owns the CSV column layout.", "relatedIds": ["R1", "S1"]}],
                "itemsToUpdate": [{"backlogId": "LUM-3", "suggestedChange": "Add an Export button to the settings page.",
                                   "reason": "R1 places the export there."}]
              },
              "openQuestions": [
                {"id": "Q1", "question": "Should the export include archived books?",
                 "sourceQuote": "Should the export include archived books?", "storyIds": ["S1"]}
              ],
              "assumptions": [{"statement": "CSV columns follow the reading-list view.", "storyIds": ["S1"]}]
            }
            """;

    @Autowired
    JsonMapper jsonMapper;

    @Test
    void handWrittenResultRoundTripsWithoutLoss() {
        var parsed = jsonMapper.readValue(RESULT_JSON, BacklogResult.class);

        assertThat(parsed).isEqualTo(TestData.RESULT);
        assertThat(jsonMapper.readTree(jsonMapper.writeValueAsString(parsed)))
                .isEqualTo(jsonMapper.readTree(RESULT_JSON));
    }

    @Test
    void enumsAreSingleUppercaseTokensOnTheWire() {
        assertThat(jsonMapper.writeValueAsString(Category.TECH_DEBT)).isEqualTo("\"TECH_DEBT\"");
        assertThat(jsonMapper.writeValueAsString(QuoteStatus.NOT_FOUND)).isEqualTo("\"NOT_FOUND\"");
    }
}
