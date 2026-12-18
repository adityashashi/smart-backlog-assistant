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
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** {@code stories.md} and the export endpoint body (SDD §10.1). */
@Component
public class MarkdownRenderer {

    private static final String NONE = "_None._";
    private static final String TABLE_HEAD = """
            | ID | Requirement | Kind | Source quote | Quote check |
            |---|---|---|---|---|
            """;
    private static final Pattern RAW_HTML = Pattern.compile("[<>]|&(?=#|\\w+;)");
    private static final Pattern SCRIPT_SCHEME = Pattern.compile("(?i)\\b(javascript|vbscript|data):");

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
        var stories = r.stories().stream()
                .map(s -> story(s, ids, v.unsupportedStoryIds().contains(s.id())))
                .toList();
        return new StringBuilder()
                .append(fmt(
                        """
                        # Backlog increment: %s

                        Mode: %s · Model: %s · Prompt: %s · Generated: %s
                        Validation: %s · Quotes: %d verified, %d fuzzy, %d not found

                        ## Summary

                        %s

                        """,
                        m.input().documentName(),
                        m.mode(),
                        m.model(),
                        m.promptVersion(),
                        m.generatedAt(),
                        v.status(),
                        q.verified(),
                        q.fuzzy(),
                        q.notFound(),
                        r.summary().overview()))
                .append(
                        reqs.isEmpty()
                                ? NONE
                                : TABLE_HEAD
                                        + lines(
                                                reqs,
                                                k -> fmt(
                                                        "| %s | %s | %s | \"%s\" | %s |",
                                                        cell(k.id()),
                                                        cell(k.statement()),
                                                        k.kind(),
                                                        cell(k.sourceQuote()),
                                                        checks.get(k.id()))))
                .append("\n\n")
                .append(section("**Out of scope**", r.summary().outOfScope(), s -> fmt("- %s", s)))
                .append("## User stories\n\n")
                .append(stories.isEmpty() ? NONE : String.join("\n\n", stories))
                .append("\n\n## Backlog analysis\n\n")
                .append(section(
                        "**Duplicates**",
                        a.duplicates(),
                        d -> fmt(
                                "- %s duplicates %s: %s",
                                ids.of(d.requirementId()), ids.of(d.backlogId()), d.explanation())))
                .append(section(
                        "**Conflicts**",
                        a.conflicts(),
                        c -> fmt(
                                "- %s (requirements: %s; backlog: %s)",
                                c.description(), ids.of(c.requirementIds()), ids.of(c.backlogIds()))))
                .append(section(
                        "**Gaps**", a.gaps(), g -> fmt("- %s (related: %s)", g.description(), ids.of(g.relatedIds()))))
                .append(section(
                        "**Suggested updates to existing items**",
                        a.itemsToUpdate(),
                        u -> fmt("- %s: %s (%s)", ids.of(u.backlogId()), u.suggestedChange(), u.reason())))
                .append(section(
                        "## Open questions",
                        r.openQuestions(),
                        o -> fmt("- **%s** %s (stories: %s)", o.id(), o.question(), ids.of(o.storyIds()))
                                + (o.sourceQuote().isBlank() ? "" : fmt(" Quote: \"%s\"", o.sourceQuote()))))
                .append(section(
                        "## Assumptions",
                        r.assumptions(),
                        s -> fmt("- %s (stories: %s)", s.statement(), ids.of(s.storyIds()))))
                .append(section(
                        "## Validation warnings",
                        v.warnings(),
                        w -> fmt("- %s at %s: %s", w.code(), w.path(), w.message())))
                .append(fmt(
                        "## Run\nTokens: %,d in / %,d out / %,d cache read · Estimated cost: $%s · Latency: %.1f s\n",
                        usage.inputTokens(),
                        usage.outputTokens(),
                        usage.cacheReadInputTokens(),
                        m.estimatedCostUsd().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                        m.latencyMs() / 1000.0))
                .toString();
    }

    private static String story(Story s, Ids ids, boolean unsupported) {
        var acs = s.acceptanceCriteria();
        var criteria = acs.isEmpty()
                ? NONE
                : IntStream.range(0, acs.size())
                        .mapToObj(j -> fmt(
                                "%d. **Given** %s, **when** %s, **then** %s.",
                                j + 1,
                                acs.get(j).given(),
                                acs.get(j).when(),
                                acs.get(j).then()))
                        .collect(joining("\n"));
        return fmt("### %s. %s\n\n", s.id(), s.title())
                + (unsupported ? "**Warning: unsupported by verified quotes.**\n\n" : "")
                + fmt(
                        """
                        As a **%s**, I want **%s**, so that **%s**.

                        %s

                        - Priority: **%s**: %s
                        - Category: %s · Estimate: %s · Sources: %s · Related backlog: %s

                        Acceptance criteria:
                        """,
                        s.role(),
                        s.goal(),
                        s.benefit(),
                        s.description(),
                        s.priority(),
                        s.priorityRationale(),
                        s.category(),
                        s.estimate(),
                        ids.of(s.sourceRefs()),
                        ids.of(s.relatedBacklogIds()))
                + criteria;
    }

    private record Ids(Set<String> unknown) {
        String of(String id) {
            return unknown.contains(id) ? id + " (unknown id)" : id;
        }

        String of(List<String> ids) {
            return ids.isEmpty() ? "none" : ids.stream().map(this::of).collect(joining(", "));
        }
    }

    /** A heading line, one line per item (or {@code _None._}), then a blank line. */
    private static <T> String section(String title, List<T> items, Function<T, String> line) {
        return title + "\n" + lines(items, line) + "\n\n";
    }

    private static <T> String lines(List<T> items, Function<T, String> line) {
        return items.isEmpty() ? NONE : items.stream().map(line).collect(joining("\n"));
    }

    /**
     * Every String argument is model output or client input, so each goes through {@link #md}; the template is
     * ours. Locale.ROOT keeps "4,210" and "41.9" the same on every machine that renders the export.
     */
    private static String fmt(String template, Object... args) {
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof String text) args[i] = md(text);
        }
        return String.format(Locale.ROOT, template, args);
    }

    /**
     * Untrusted text must not become markup in a viewer: {@code <}, {@code >} and entity-starting {@code &} are
     * backslash-escaped (literal in CommonMark), and a script scheme loses its colon so no link can run it.
     */
    static String md(String text) {
        var escaped = RAW_HTML.matcher(text).replaceAll("\\\\$0");
        return SCRIPT_SCHEME.matcher(escaped).replaceAll("$1 :");
    }

    /** Table cells also need {@code |} escaped and line breaks flattened, or the row would split. */
    private static String cell(String text) {
        return text.replace("|", "\\|").replaceAll("\\R", " ");
    }
}
