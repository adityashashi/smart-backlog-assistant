package com.smartbacklog.eval;

import static java.util.stream.Collectors.joining;

import com.smartbacklog.eval.EvalReport.CheckResult;
import com.smartbacklog.model.Assumption;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.Conflict;
import com.smartbacklog.model.ItemUpdate;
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
        var analysis = r.backlogAnalysis();
        var p = c.regex("pattern");
        var outcome = switch (c.type()) {
            case STORY_COUNT -> {
                int n = stories.size(), min = (int) c.number("min"), max = (int) c.number("max");
                yield new Outcome(min <= n && n <= max, "%d stories, expected %d-%d".formatted(n, min, max));
            }
            case STORY_PRESENT -> {
                var scope = "full".equals(c.text("scope")) ? "full" : "core";
                var matched = matching(stories, p, scope.equals("full"));
                var categories = c.list("categoryIn");
                var role = c.regex("roleMatches");
                var related = c.list("relatedBacklogIdsInclude");
                yield matched.stream()
                        .filter(s -> categories.isEmpty() || categories.contains(String.valueOf(s.category())))
                        .filter(s -> role == null || role.matcher(s.role()).find())
                        .filter(s -> s.relatedBacklogIds().containsAll(related))
                        .findFirst()
                        .map(s -> new Outcome(true, "matched " + s.id()))
                        .orElseGet(() -> new Outcome(
                                false,
                                matched.isEmpty()
                                        ? "no story %s text matched /%s/".formatted(scope, p)
                                        : ids(matched) + " matched /" + p + "/ but not its constraints"));
            }
            case STORY_ABSENT -> {
                var and = c.regex("andPattern");
                var what = "/" + p + "/" + (and == null ? "" : " and /" + and + "/");
                var hits = matching(matching(stories, p, true), and == null ? p : and, true);
                yield new Outcome(
                        hits.isEmpty(),
                        hits.isEmpty() ? "no story full text matched " + what : ids(hits) + " matched " + what);
            }
            case STORY_PRIORITY -> {
                var allowed = c.list("priorityIn");
                var matched = matching(stories, p, false);
                var wrong = matched.stream()
                        .filter(s -> !allowed.contains(String.valueOf(s.priority())))
                        .findFirst();
                // requireMatch=false is for "if the model writes this story, it must not be MUST" (vague asks).
                yield wrong.map(s -> new Outcome(
                                false, "matched %s but priority %s not in %s".formatted(s.id(), s.priority(), allowed)))
                        .orElseGet(() -> matched.isEmpty()
                                ? new Outcome(!c.flag("requireMatch", true), "no story core text matched /" + p + "/")
                                : new Outcome(true, ids(matched) + " priority in " + allowed));
            }
            case MUST_SHARE_MAX -> {
                long must = stories.stream()
                        .filter(s -> s.priority() == Priority.MUST)
                        .count();
                double share = (double) must / stories.size();
                var detail = "MUST share %.2f (%d/%d), max %.2f";
                // No stories would make the share NaN; failing beats a vacuous pass on an empty result.
                yield new Outcome(
                        share <= c.number("max"),
                        String.format(Locale.ROOT, detail, share, must, stories.size(), c.number("max")));
            }
            case DUPLICATE_FLAGGED -> {
                var id = c.text("backlogId");
                var found = analysis.duplicates().stream().anyMatch(d -> id.equals(d.backlogId()));
                yield new Outcome(found, (found ? "duplicate of " : "no duplicate names ") + id);
            }
            case ITEM_UPDATE_FLAGGED -> {
                var id = c.text("backlogId");
                var found = analysis.itemsToUpdate().stream()
                        .filter(u -> id.equals(u.backlogId()))
                        .anyMatch(u -> p == null || p.matcher(text(u)).find());
                yield new Outcome(
                        found,
                        (found ? "update for " : "no matching update for ") + id + (p == null ? "" : " /" + p + "/"));
            }
            case CONFLICT_FLAGGED -> {
                var ids = c.list("backlogIdsInclude");
                var found = analysis.conflicts().stream()
                        .anyMatch(
                                x -> p.matcher(text(x)).find() && x.backlogIds().containsAll(ids));
                yield new Outcome(
                        found,
                        (found ? "a conflict matched /" : "no conflict matched /") + p + "/"
                                + (ids.isEmpty() ? "" : " with backlog ids " + ids));
            }
            case OPEN_QUESTION -> mentioned(r, List.of("openQuestions"), p, true);
            case MENTIONED_IN -> mentioned(r, c.list("sections"), p, true);
            case ABSENT_IN -> mentioned(r, c.list("sections"), p, false);
        };
        return new CheckResult(c.id(), c.type().wire(), c.required(), outcome.passed(), outcome.detail());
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
            case "conflicts" -> a.conflicts().stream().map(RubricEvaluator::text);
            case "gaps" -> a.gaps().stream().map(g -> lines(g.description(), lines(g.relatedIds())));
            case "itemsToUpdate" -> a.itemsToUpdate().stream().map(RubricEvaluator::text);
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

    private static String text(Conflict x) {
        return lines(x.description(), lines(x.requirementIds()), lines(x.backlogIds()));
    }

    private static String text(ItemUpdate u) {
        return lines(u.backlogId(), u.suggestedChange(), u.reason());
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
