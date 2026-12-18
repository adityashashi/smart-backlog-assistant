package com.smartbacklog;

import com.smartbacklog.input.DocumentFormat;
import com.smartbacklog.input.SourceDocument;
import com.smartbacklog.model.AcceptanceCriterion;
import com.smartbacklog.model.Assumption;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogAnalysis;
import com.smartbacklog.model.BacklogItem;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.Category;
import com.smartbacklog.model.Estimate;
import com.smartbacklog.model.Gap;
import com.smartbacklog.model.ItemUpdate;
import com.smartbacklog.model.KeyRequirement;
import com.smartbacklog.model.OpenQuestion;
import com.smartbacklog.model.Priority;
import com.smartbacklog.model.RequirementKind;
import com.smartbacklog.model.Story;
import com.smartbacklog.model.Summary;
import java.util.List;

/**
 * One small, consistent input/output set shared by tests: every quote in {@link #RESULT} appears verbatim in
 * {@link #DOCUMENT_TEXT}, every id it references exists, and it raises no SDD §9 warning.
 */
public final class TestData {

    private TestData() {}

    public static final String DOCUMENT_NAME = "lumen-export-notes.md";

    /** Already normalized per SDD §6.2, so it is what the model sees. */
    public static final String DOCUMENT_TEXT = """
            # Lumen sprint notes: reading-list export

            Ana: Customers keep asking for this. Users must be able to export their reading list as a CSV file from the settings page.
            Ben: The export has to finish within ten seconds for a list of five thousand books.
            Ana: Should the export include archived books? Nobody has decided that yet.
            Ben: PDF export can wait until next quarter.""";

    public static final SourceDocument DOCUMENT =
            new SourceDocument(DOCUMENT_NAME, DocumentFormat.MARKDOWN, DOCUMENT_TEXT, null);

    public static final String BACKLOG_JSON = """
            {
              "project": "Lumen",
              "items": [
                {"id": "LUM-3", "title": "Settings page", "description": "Account and display settings.",
                 "type": "story", "priority": "medium", "status": "done", "labels": ["settings"]},
                {"id": "LUM-8", "title": "Slow library loading", "description": "The library takes 6 s to open.",
                 "type": "bug", "priority": "high", "status": "todo", "labels": ["performance"]}
              ]
            }
            """;

    /** {@link #BACKLOG_JSON} as {@code BacklogParser} returns it. */
    public static final Backlog BACKLOG = new Backlog(
            "Lumen",
            List.of(
                    new BacklogItem(
                            "LUM-3",
                            "Settings page",
                            "Account and display settings.",
                            "story",
                            "medium",
                            "done",
                            List.of("settings")),
                    new BacklogItem(
                            "LUM-8",
                            "Slow library loading",
                            "The library takes 6 s to open.",
                            "bug",
                            "high",
                            "todo",
                            List.of("performance"))));

    public static final BacklogResult RESULT = new BacklogResult(
            new Summary(
                    "The sprint adds a CSV export of the reading list with a ten-second performance target.",
                    List.of(
                            new KeyRequirement(
                                    "R1",
                                    "Users can export their reading list as CSV from the settings page.",
                                    "Users must be able to export their reading list as a CSV file from the settings page",
                                    RequirementKind.FUNCTIONAL),
                            new KeyRequirement(
                                    "R2",
                                    "An export of 5,000 books finishes within ten seconds.",
                                    "The export has to finish within ten seconds for a list of five thousand books",
                                    RequirementKind.NON_FUNCTIONAL)),
                    List.of("PDF export")),
            List.of(
                    new Story(
                            "S1",
                            "Export the reading list as CSV",
                            "reader",
                            "to export my reading list as a CSV file",
                            "I can use my list in other tools",
                            "The export is started from the settings page.",
                            List.of(
                                    new AcceptanceCriterion(
                                            "a reader with books in their list",
                                            "they choose Export on the settings page",
                                            "a CSV file with one row per book downloads"),
                                    new AcceptanceCriterion(
                                            "a reader with an empty list",
                                            "they choose Export",
                                            "a CSV file with only the header row downloads")),
                            Priority.MUST,
                            "Customers keep asking for it.",
                            Category.FEATURE,
                            Estimate.M,
                            List.of("R1"),
                            List.of("LUM-3")),
                    new Story(
                            "S2",
                            "Keep large exports under ten seconds",
                            "reader with a large library",
                            "my export to finish quickly",
                            "I do not give up waiting",
                            "Lists of up to five thousand books must export within ten seconds.",
                            List.of(
                                    new AcceptanceCriterion(
                                            "a list of 5,000 books",
                                            "the reader exports it",
                                            "the file is ready within 10 s"),
                                    new AcceptanceCriterion(
                                            "an export in progress",
                                            "it is still running after 10 s",
                                            "the run is logged as slow")),
                            Priority.SHOULD,
                            "The notes state a time limit but no release date.",
                            Category.PERFORMANCE,
                            Estimate.S,
                            List.of("R2"),
                            List.of())),
            new BacklogAnalysis(
                    List.of(),
                    List.of(),
                    List.of(new Gap("Nobody owns the CSV column layout.", List.of("R1", "S1"))),
                    List.of(new ItemUpdate(
                            "LUM-3", "Add an Export button to the settings page.", "R1 places the export there."))),
            List.of(new OpenQuestion(
                    "Q1",
                    "Should the export include archived books?",
                    "Should the export include archived books?",
                    List.of("S1"))),
            List.of(new Assumption("CSV columns follow the reading-list view.", List.of("S1"))));
}
