package com.smartbacklog.render;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.QuoteCheck;
import com.smartbacklog.model.Story;
import com.smartbacklog.model.UnknownReference;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** {@code stories.md} and the export endpoint body (SDD §10.1). */
@Component
public class MarkdownRenderer {

    private static final String NONE = "_None._";
    private static final String DOCUMENT = """
            # Backlog increment: %s

            Mode: %s · Model: %s · Prompt: %s · Generated: %s
            Validation: %s · Quotes: %d verified, %d fuzzy, %d not found

            ## Summary

            %s

            %s

            **Out of scope**
            %s

            ## User stories

            %s

            ## Backlog analysis

            **Duplicates**
            %s

            **Conflicts**
            %s

            **Gaps**
            %s

            **Suggested updates to existing items**
            %s

            ## Open questions
            %s

            ## Assumptions
            %s

            ## Validation warnings
            %s

            ## Run
            Tokens: %,d in / %,d out / %,d cache read · Estimated cost: $%s · Latency: %.1f s
            """;
    private static final String STORY = """
            ### %s. %s

            %sAs a **%s**, I want **%s**, so that **%s**.

            %s

            - Priority: **%s**: %s
            - Category: %s · Estimate: %s · Sources: %s · Related backlog: %s

            Acceptance criteria:
            %s""";
    private static final String TABLE_HEAD = """
            | ID | Requirement | Kind | Source quote | Quote check |
            |---|---|---|---|---|
            """;

    public String render(AnalysisResponse response) {
        var r = response.result();
        var v = response.validation();
        var m = response.meta();
        // Flagged by id, as the UI does: the reader needs to know the id is wrong, not in which field.
        var ids =
                new Ids(v.unknownReferences().stream().map(UnknownReference::id).collect(toSet()));
        var checks = v.quoteChecks().stream().collect(toMap(QuoteCheck::ref, QuoteCheck::status, (x, y) -> x));
        var reqs = r.summary().keyRequirements();
        var a = r.backlogAnalysis();
        var q = v.quotes();
        var usage = m.usage();
        // Locale.ROOT keeps "4,210" and "41.9" the same on every machine that renders the export.
        return String.format(
                Locale.ROOT,
                DOCUMENT,
                m.input().documentName(),
                m.mode(),
                m.model(),
                m.promptVersion(),
                m.generatedAt(),
                v.status(),
                q.verified(),
                q.fuzzy(),
                q.notFound(),
                r.summary().overview(),
                reqs.isEmpty()
                        ? NONE
                        : TABLE_HEAD
                                + lines(
                                        reqs,
                                        k -> "| %s | %s | %s | \"%s\" | %s |"
                                                .formatted(
                                                        cell(k.id()),
                                                        cell(k.statement()),
                                                        k.kind(),
                                                        cell(k.sourceQuote()),
                                                        checks.get(k.id()))),
                lines(r.summary().outOfScope(), s -> "- " + s),
                r.stories().isEmpty()
                        ? NONE
                        : r.stories().stream()
                                .map(s -> story(s, ids, v.unsupportedStoryIds().contains(s.id())))
                                .collect(joining("\n\n")),
                lines(
                        a.duplicates(),
                        d -> "- %s duplicates %s: %s"
                                .formatted(ids.of(d.requirementId()), ids.of(d.backlogId()), d.explanation())),
                lines(
                        a.conflicts(),
                        c -> "- %s (requirements: %s; backlog: %s)"
                                .formatted(c.description(), ids.of(c.requirementIds()), ids.of(c.backlogIds()))),
                lines(a.gaps(), g -> "- %s (related: %s)".formatted(g.description(), ids.of(g.relatedIds()))),
                lines(
                        a.itemsToUpdate(),
                        u -> "- %s: %s (%s)".formatted(ids.of(u.backlogId()), u.suggestedChange(), u.reason())),
                lines(
                        r.openQuestions(),
                        o -> "- **%s** %s (stories: %s)%s"
                                .formatted(
                                        o.id(),
                                        o.question(),
                                        ids.of(o.storyIds()),
                                        o.sourceQuote().isBlank() ? "" : " Quote: \"" + o.sourceQuote() + "\"")),
                lines(r.assumptions(), s -> "- %s (stories: %s)".formatted(s.statement(), ids.of(s.storyIds()))),
                lines(v.warnings(), w -> "- %s at %s: %s".formatted(w.code(), w.path(), w.message())),
                usage.inputTokens(),
                usage.outputTokens(),
                usage.cacheReadInputTokens(),
                m.estimatedCostUsd().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                m.latencyMs() / 1000.0);
    }

    private static String story(Story s, Ids ids, boolean unsupported) {
        var acs = s.acceptanceCriteria();
        var criteria = acs.isEmpty()
                ? NONE
                : IntStream.range(0, acs.size())
                        .mapToObj(j -> (j + 1)
                                + ". **Given** %s, **when** %s, **then** %s."
                                        .formatted(
                                                acs.get(j).given(),
                                                acs.get(j).when(),
                                                acs.get(j).then()))
                        .collect(joining("\n"));
        return STORY.formatted(
                s.id(),
                s.title(),
                unsupported ? "**Warning: unsupported by verified quotes.**\n\n" : "",
                s.role(),
                s.goal(),
                s.benefit(),
                s.description(),
                s.priority(),
                s.priorityRationale(),
                s.category(),
                s.estimate(),
                ids.of(s.sourceRefs()),
                ids.of(s.relatedBacklogIds()),
                criteria);
    }

    private record Ids(Set<String> unknown) {
        String of(String id) {
            return unknown.contains(id) ? id + " (unknown id)" : id;
        }

        String of(List<String> ids) {
            return ids.isEmpty() ? "none" : ids.stream().map(this::of).collect(joining(", "));
        }
    }

    private static <T> String lines(List<T> items, Function<T, String> line) {
        return items.isEmpty() ? NONE : items.stream().map(line).collect(joining("\n"));
    }

    /** Only table cells need escaping: a {@code |} or a line break there would split the row. */
    private static String cell(String text) {
        return text.replace("|", "\\|").replaceAll("\\R", " ");
    }
}
