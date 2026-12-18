package com.smartbacklog.validation;

import com.smartbacklog.model.QuoteStatus;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Checks quotes against one document (SDD §9.2); built once per document so its normalization runs once. */
public final class QuoteMatcher {

    /** Tolerates one changed word in a 12-word quote (PDF line-wrap noise), not a paraphrase. */
    public static final double FUZZY_THRESHOLD = 0.85;

    private static final Pattern HYPHEN_BREAK = Pattern.compile("(\\p{L})-\\n(\\p{L})");
    private static final Pattern BULLET = Pattern.compile("(?m)^\\s*([-+•*]|\\d+[.)])\\s+");
    private static final Pattern MARKDOWN = Pattern.compile("[*_#>`]");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern QUOTE_EDGES = Pattern.compile("^[\"'.,;:\\s]+|[\"'.,;:\\s]+$");
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    public record Match(QuoteStatus status, double score) {}

    private static final Match NOT_FOUND = new Match(QuoteStatus.NOT_FOUND, 0);

    private final String doc;
    private final List<String> docTokens;

    public QuoteMatcher(String documentText) {
        doc = norm(documentText);
        docTokens = tokens(doc);
    }

    public Match match(String quote) {
        var q = QUOTE_EDGES.matcher(norm(quote)).replaceAll("");
        if (q.isEmpty()) return NOT_FOUND;
        if (doc.contains(q)) return new Match(QuoteStatus.VERIFIED, 1.0);
        var quoteTokens = tokens(q);
        // Two words match too much by chance to count as evidence.
        if (quoteTokens.size() < 3) return NOT_FOUND;
        var quoteSet = Set.copyOf(quoteTokens);
        var width = Math.min(quoteTokens.size(), docTokens.size());
        var best = 0.0;
        for (var start = 0; start + width <= docTokens.size(); start++) {
            best = Math.max(best, jaccard(quoteSet, new HashSet<>(docTokens.subList(start, start + width))));
        }
        // Threshold on the rounded score so the reported score and status never disagree.
        var score = Math.round(best * 100) / 100.0;
        return new Match(score >= FUZZY_THRESHOLD ? QuoteStatus.FUZZY : QuoteStatus.NOT_FOUND, score);
    }

    /** Steps 1–6 of SDD §9.2, shared with the injection tripwire (§9.6). */
    public static String norm(String text) {
        var s = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replaceAll("[‘’‚′]", "'")
                .replaceAll("[“”„″]", "\"")
                .replaceAll("[–—‒−]", "-")
                .replace("…", "...");
        s = HYPHEN_BREAK.matcher(s).replaceAll("$1$2");
        s = BULLET.matcher(s).replaceAll("");
        s = MARKDOWN.matcher(s).replaceAll("");
        return SPACES.matcher(s.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }

    private static List<String> tokens(String normalized) {
        return Arrays.stream(NON_WORD.split(normalized))
                .filter(t -> !t.isEmpty())
                .toList();
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        var shared = b.stream().filter(a::contains).count();
        return (double) shared / (a.size() + b.size() - shared);
    }
}
