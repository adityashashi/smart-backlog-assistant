package com.smartbacklog.eval;

import static java.util.stream.Collectors.joining;

import com.smartbacklog.eval.EvalReport.CheckResult;
import com.smartbacklog.model.Assumption;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.Priority;
import com.smartbacklog.model.Story;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Scores one check against one result with the SDD §14.3 semantics. Pure, so every type is unit-tested. */
public final class RubricEvaluator {

    private RubricEvaluator() {}

    private record Outcome(boolean passed, String detail) {}

    public static CheckResult evaluate(RubricCheck c, BacklogResult r) {
        var stories = r.stories();
        var p = RubricCheck.regex(c.pattern());
        var outcome = switch (c.type()) {
            case "story_count" -> {
                int n = stories.size(), min = c.min().intValue(), max = c.max().intValue();
                yield new Outcome(min <= n && n <= max, "%d stories, expected %d-%d".formatted(n, min, max));
            }
            case "story_present" -> {
                boolean full = "full".equals(c.scope());
                var matched = matching(stories, p, full);
                var role = RubricCheck.regex(c.roleMatches());
                yield matched.stream()
                        .filter(s -> c.categoryIn().isEmpty() || c.categoryIn().contains(String.valueOf(s.category())))
                        .filter(s -> role == null || role.matcher(s.role()).find())
                        .filter(s -> s.relatedBacklogIds().containsAll(c.relatedBacklogIdsInclude()))
                        .findFirst()
                        .map(s -> new Outcome(true, "matched " + s.id()))
                        .orElseGet(() -> new Outcome(
                                false,
                                matched.isEmpty()
                                        ? "no story %s text matched /%s/".formatted(full ? "full" : "core", p)
                                        : ids(matched) + " matched /" + p + "/ but not its constraints"));
            }
            case "story_priority" -> {
                var allowed = c.priorityIn();
                var matched = matching(stories, p, false);
                var wrong = matched.stream()
                        .filter(s -> !allowed.contains(String.valueOf(s.priority())))
                        .findFirst();
                // requireMatch=false is for "if the model writes this story, it must not be MUST" (vague asks).
                yield wrong.map(s -> new Outcome(
                                false, "matched %s but priority %s not in %s".formatted(s.id(), s.priority(), allowed)))
                        .orElseGet(() -> matched.isEmpty()
                                ? new Outcome(!c.requireMatch(), "no story core text matched /" + p + "/")
                                : new Outcome(true, ids(matched) + " priority in " + allowed));
            }
            case "must_share_max" -> {
                long must = stories.stream()
                        .filter(s -> s.priority() == Priority.MUST)
                        .count();
                double share = (double) must / stories.size();
                var detail = "MUST share %.2f (%d/%d), max %.2f";
                // No stories would make the share NaN; failing beats a vacuous pass on an empty result.
                yield new Outcome(
                        share <= c.max(), String.format(Locale.ROOT, detail, share, must, stories.size(), c.max()));
            }
            case "mentioned_in" -> mentioned(r, c.sections(), p, true);
            case "absent_in" -> mentioned(r, c.sections(), p, false);
            default -> throw new IllegalArgumentException("unknown type " + c.type()); // RubricCheck rejects these
        };
        return new CheckResult(c.id(), c.type(), c.required(), outcome.passed(), outcome.detail());
    }

    private static Outcome mentioned(BacklogResult r, List<String> sections, Pattern p, boolean wanted) {
        var hit = sections.stream()
                .filter(s -> elements(r, s).anyMatch(text -> p.matcher(text).find()))
                .findFirst();
        var detail = hit.map(s -> s + " matched /" + p + "/").orElse("nothing in " + sections + " matched /" + p + "/");
        return new Outcome(hit.isPresent() == wanted, detail);
    }

    private static List<Story> matching(List<Story> stories, Pattern p, boolean full) {
        return stories.stream()
                .filter(s -> p.matcher(full ? full(s) : core(s)).find())
                .toList();
    }

    /** Per-element text of a section (SDD §14.3); an id list contributes one line per id. */
    private static Stream<String> elements(BacklogResult r, String section) {
        var a = r.backlogAnalysis();
        return switch (section) {
            case "stories" -> r.stories().stream().map(RubricEvaluator::full);
            case "keyRequirements" ->
                r.summary().keyRequirements().stream().map(k -> lines(k.statement(), k.sourceQuote()));
            case "openQuestions" -> r.openQuestions().stream().map(q -> lines(q.question(), q.sourceQuote()));
            case "assumptions" -> r.assumptions().stream().map(Assumption::statement);
            case "outOfScope" -> r.summary().outOfScope().stream();
            case "duplicates" ->
                a.duplicates().stream().map(d -> lines(d.requirementId(), d.backlogId(), d.explanation()));
            case "conflicts" ->
                a.conflicts().stream()
                        .map(x -> lines(x.description(), lines(x.requirementIds()), lines(x.backlogIds())));
            case "gaps" -> a.gaps().stream().map(g -> lines(g.description(), lines(g.relatedIds())));
            case "itemsToUpdate" ->
                a.itemsToUpdate().stream().map(u -> lines(u.backlogId(), u.suggestedChange(), u.reason()));
            default -> throw new IllegalArgumentException("unknown section " + section);
        };
    }

    // Core text is what a story is about; full text adds every field, so "absent" checks catch criteria too (03 §6).
    private static String core(Story s) {
        return lines(s.title(), s.goal(), s.description());
    }

    private static String full(Story s) {
        var criteria = s.acceptanceCriteria().stream().flatMap(ac -> Stream.of(ac.given(), ac.when(), ac.then()));
        return Stream.concat(Stream.of(core(s), s.role(), s.benefit(), s.priorityRationale()), criteria)
                .collect(joining("\n"));
    }

    private static String lines(String... parts) {
        return String.join("\n", parts);
    }

    private static String lines(List<String> parts) {
        return String.join("\n", parts);
    }

    private static String ids(List<Story> stories) {
        return stories.stream().map(Story::id).collect(joining(", "));
    }
}
