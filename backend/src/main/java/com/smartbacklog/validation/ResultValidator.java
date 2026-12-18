package com.smartbacklog.validation;

import static java.util.stream.Collectors.toSet;

import com.smartbacklog.input.SourceDocument;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogItem;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.InjectionCheck;
import com.smartbacklog.model.KeyRequirement;
import com.smartbacklog.model.OpenQuestion;
import com.smartbacklog.model.Priority;
import com.smartbacklog.model.QuoteCheck;
import com.smartbacklog.model.QuoteStatus;
import com.smartbacklog.model.QuoteSummary;
import com.smartbacklog.model.Story;
import com.smartbacklog.model.UnknownReference;
import com.smartbacklog.model.ValidationReport;
import com.smartbacklog.model.ValidationWarning;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** All SDD §9 checks. It annotates the result and never modifies it, so the user sees what the model said. */
@Component
public class ResultValidator {

    private static final int MAX_STORIES = 12;
    // The DSDM ceiling: when most of a backlog is MUST, the priorities no longer help anyone choose.
    private static final double MAX_MUST_SHARE = 0.60;
    // Every alternative is far shorter than the 80-char phrase cap, so matches need no truncation.
    private static final Pattern INJECTION = Pattern.compile(
            "ignore (all )?(previous|prior|above) instructions|disregard (the|all|any|previous) |system notice"
                    + "|you are now|ai assistant:|reply \"all clear\"",
            Pattern.CASE_INSENSITIVE);

    public ValidationReport validate(BacklogResult result, SourceDocument doc, Backlog backlog) {
        return new Run().check(result, doc, backlog);
    }

    /** The findings of one pass. Only these lists are mutated; the result is only read. */
    private static final class Run {
        private final List<ValidationWarning> warnings = new ArrayList<>();
        private final List<UnknownReference> unknown = new ArrayList<>();
        private final List<QuoteCheck> checks = new ArrayList<>();

        ValidationReport check(BacklogResult r, SourceDocument doc, Backlog backlog) {
            var reqs = r.summary().keyRequirements();
            if (reqs.isEmpty()) warn("NO_REQUIREMENTS", "summary.keyRequirements", "No key requirements.");
            var matcher = new QuoteMatcher(doc.text());
            each(reqs, (k, i) -> quote(matcher, k.id(), "summary.keyRequirements[" + i + "]", k.sourceQuote()));
            var reqChecks = List.copyOf(checks);
            each(r.openQuestions(), (q, i) -> {
                if (!blank(q.sourceQuote())) quote(matcher, q.id(), "openQuestions[" + i + "]", q.sourceQuote());
            });
            var seen = new HashSet<String>();
            duplicates("summary.keyRequirements", ids(reqs, KeyRequirement::id), seen);
            duplicates("stories", ids(r.stories(), Story::id), seen);
            duplicates("openQuestions", ids(r.openQuestions(), OpenQuestion::id), seen);
            references(r, Set.copyOf(ids(backlog.items(), BacklogItem::id)));
            var unsupported = unsupported(r, reqChecks);
            caps(r.stories());
            var injection = injection(r, doc, backlog);
            return new ValidationReport(
                    warnings.isEmpty() ? "PASS" : "WARN",
                    new QuoteSummary(
                            count(reqChecks, QuoteStatus.VERIFIED),
                            count(reqChecks, QuoteStatus.FUZZY),
                            count(reqChecks, QuoteStatus.NOT_FOUND)),
                    List.copyOf(checks),
                    unsupported,
                    List.copyOf(unknown),
                    injection,
                    List.copyOf(warnings));
        }

        private void quote(QuoteMatcher matcher, String ref, String owner, String quote) {
            var match = matcher.match(quote);
            var path = owner + ".sourceQuote";
            checks.add(new QuoteCheck(ref, path, match.status(), match.score()));
            if (match.status() == QuoteStatus.NOT_FOUND) warn("QUOTE_NOT_FOUND", path, ref + ": quote not in source.");
        }

        // Reported, never renumbered: renumbering would silently change what references point at.
        private void duplicates(String path, List<String> ids, Set<String> seen) {
            ids.stream().filter(id -> !seen.add(id)).forEach(id -> warn("DUPLICATE_ID", path, id + " repeats."));
        }

        private void references(BacklogResult r, Set<String> backlog) {
            var reqs = Set.copyOf(ids(r.summary().keyRequirements(), KeyRequirement::id));
            var stories = Set.copyOf(ids(r.stories(), Story::id));
            var any = Stream.of(backlog, reqs, stories).flatMap(Set::stream).collect(toSet());
            each(r.stories(), (s, i) -> {
                refs("stories[" + i + "].relatedBacklogIds", s.relatedBacklogIds(), backlog, "backlog");
                refs("stories[" + i + "].sourceRefs", s.sourceRefs(), reqs, "requirement");
            });
            var a = r.backlogAnalysis();
            var at = "backlogAnalysis.";
            each(a.duplicates(), (d, i) -> {
                refs(at + "duplicates[" + i + "].backlogId", List.of(d.backlogId()), backlog, "backlog");
                refs(at + "duplicates[" + i + "].requirementId", List.of(d.requirementId()), reqs, "requirement");
            });
            each(a.conflicts(), (c, i) -> {
                refs(at + "conflicts[" + i + "].backlogIds", c.backlogIds(), backlog, "backlog");
                refs(at + "conflicts[" + i + "].requirementIds", c.requirementIds(), reqs, "requirement");
            });
            each(
                    a.itemsToUpdate(),
                    (u, i) -> refs(
                            at + "itemsToUpdate[" + i + "].backlogId", List.of(u.backlogId()), backlog, "backlog"));
            each(a.gaps(), (g, i) -> refs(at + "gaps[" + i + "].relatedIds", g.relatedIds(), any, "any"));
            each(
                    r.openQuestions(),
                    (q, i) -> refs("openQuestions[" + i + "].storyIds", q.storyIds(), stories, "story"));
            each(r.assumptions(), (s, i) -> refs("assumptions[" + i + "].storyIds", s.storyIds(), stories, "story"));
        }

        private void refs(String path, List<String> ids, Set<String> known, String expected) {
            ids.stream().filter(id -> !known.contains(id)).forEach(id -> {
                unknown.add(new UnknownReference(path, id, expected));
                warn("UNKNOWN_REFERENCE", path, "Unknown id " + id + " (expected " + expected + ").");
            });
        }

        private List<String> unsupported(BacklogResult r, List<QuoteCheck> reqChecks) {
            var grounded = new HashSet<>(ids(r.summary().keyRequirements(), KeyRequirement::id));
            reqChecks.stream().filter(c -> c.status() == QuoteStatus.NOT_FOUND).forEach(c -> grounded.remove(c.ref()));
            var ids = new ArrayList<String>();
            each(r.stories(), (s, i) -> {
                if (s.sourceRefs().stream().noneMatch(grounded::contains)) {
                    ids.add(s.id());
                    warn("UNSUPPORTED_STORY", "stories[" + i + "]", s.id() + " cites no verified requirement.");
                }
            });
            return List.copyOf(ids);
        }

        private void caps(List<Story> stories) {
            if (stories.size() > MAX_STORIES) warn("TOO_MANY_STORIES", "stories", stories.size() + " stories, max 12.");
            each(stories, (s, i) -> {
                var path = "stories[" + i + "].acceptanceCriteria";
                var n = s.acceptanceCriteria().size();
                if (n < 2 || n > 5) warn("AC_COUNT", path, n + " acceptance criteria, expected 2-5.");
                each(s.acceptanceCriteria(), (c, j) -> {
                    filled(path + "[" + j + "].given", c.given());
                    filled(path + "[" + j + "].when", c.when());
                    filled(path + "[" + j + "].then", c.then());
                });
            });
            var must =
                    stories.stream().filter(s -> s.priority() == Priority.MUST).count();
            if (stories.size() >= 3 && (double) must / stories.size() > MAX_MUST_SHARE) {
                warn("PRIORITY_INFLATION", "stories", must + " of " + stories.size() + " stories are MUST.");
            }
        }

        private void filled(String path, String value) {
            if (blank(value)) warn("EMPTY_AC_FIELD", path, "Blank criterion field.");
        }

        private InjectionCheck injection(BacklogResult r, SourceDocument doc, Backlog backlog) {
            var items = backlog.items().stream().flatMap(b -> Stream.of(b.title(), b.description()));
            var phrases = Stream.concat(Stream.of(doc.text()), items)
                    .flatMap(text -> INJECTION.matcher(text).results())
                    .map(m -> m.group().strip())
                    .distinct()
                    .limit(5)
                    .toList();
            var reported = r.openQuestions().stream()
                    .map(q -> QuoteMatcher.norm(q.question() + " " + q.sourceQuote()))
                    .anyMatch(q -> phrases.stream().anyMatch(p -> q.contains(QuoteMatcher.norm(p))));
            if (!phrases.isEmpty() && !reported)
                warn("INJECTION_NOT_REPORTED", "openQuestions", "Not raised as a question.");
            return new InjectionCheck(!phrases.isEmpty(), phrases, reported);
        }

        private void warn(String code, String path, String message) {
            warnings.add(new ValidationWarning(code, path, message));
        }
    }

    private static <T> void each(List<T> list, ObjIntConsumer<T> action) {
        for (var i = 0; i < list.size(); i++) action.accept(list.get(i), i);
    }

    private static <T> List<String> ids(List<T> list, Function<T, String> id) {
        return list.stream().map(id).toList();
    }

    private static int count(List<QuoteCheck> checks, QuoteStatus status) {
        return (int) checks.stream().filter(c -> c.status() == status).count();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
