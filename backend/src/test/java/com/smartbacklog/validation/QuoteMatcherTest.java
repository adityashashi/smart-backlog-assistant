package com.smartbacklog.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartbacklog.model.QuoteStatus;
import com.smartbacklog.validation.QuoteMatcher.Match;
import org.junit.jupiter.api.Test;

class QuoteMatcherTest {

    private static final String DOC = """
            ## Planning call

            **Priya:** We need “recurring transfers” into a pot — weekly or monthly…
            - The transfer service is reused for sched-
            uled payments.
            Marcus: Alerts should fire when the balance drops below the user's chosen threshold every single morning.""";

    private final QuoteMatcher matcher = new QuoteMatcher(DOC);

    @Test
    void verbatimQuoteIsVerified() {
        assertThat(matcher.match("We need “recurring transfers” into a pot"))
                .isEqualTo(new Match(QuoteStatus.VERIFIED, 1.0));
    }

    @Test
    void straightQuotesAndHyphenMatchCurlyQuotesAndDash() {
        assertThat(matcher.match("We need \"recurring transfers\" into a pot - weekly or monthly..."))
                .isEqualTo(new Match(QuoteStatus.VERIFIED, 1.0));
    }

    @Test
    void boldSpeakerMarkersAreIgnored() {
        assertThat(matcher.match("Priya: We need")).isEqualTo(new Match(QuoteStatus.VERIFIED, 1.0));
    }

    @Test
    void hyphenatedLineBreakIsJoinedAndBulletDropped() {
        assertThat(matcher.match("The transfer service is reused for scheduled payments"))
                .isEqualTo(new Match(QuoteStatus.VERIFIED, 1.0));
    }

    @Test
    void surroundingQuotesAndTrailingPunctuationOfTheQuoteAreStripped() {
        assertThat(matcher.match("\"the transfer service is reused for scheduled payments.\""))
                .isEqualTo(new Match(QuoteStatus.VERIFIED, 1.0));
    }

    @Test
    void oneChangedWordInTwelveIsFuzzyAtTheThreshold() {
        // 11 shared of 13 distinct tokens = 0.846, which rounds to the 0.85 threshold.
        var quote = "alerts should fire when the balance falls below the user's chosen threshold";

        assertThat(matcher.match(quote)).isEqualTo(new Match(QuoteStatus.FUZZY, QuoteMatcher.FUZZY_THRESHOLD));
    }

    @Test
    void twoChangedWordsInTwelveAreNotFound() {
        var quote = "alerts should fire when the balance falls below the user's preferred threshold";

        assertThat(matcher.match(quote).status()).isEqualTo(QuoteStatus.NOT_FOUND);
        assertThat(matcher.match(quote).score()).isEqualTo(0.71);
    }

    @Test
    void fabricatedQuoteIsNotFound() {
        assertThat(matcher.match("Users must be able to export their data as a PDF report")
                        .status())
                .isEqualTo(QuoteStatus.NOT_FOUND);
    }

    @Test
    void shortQuoteNotInTextIsNotFoundWithZeroScore() {
        assertThat(matcher.match("savings goal")).isEqualTo(new Match(QuoteStatus.NOT_FOUND, 0.0));
    }

    @Test
    void shortQuoteInTextIsStillVerified() {
        assertThat(matcher.match("weekly or")).isEqualTo(new Match(QuoteStatus.VERIFIED, 1.0));
    }

    @Test
    void blankQuoteIsNotFound() {
        assertThat(matcher.match("  ")).isEqualTo(new Match(QuoteStatus.NOT_FOUND, 0.0));
    }

    @Test
    void normAppliesStepsOneToSix() {
        assertThat(QuoteMatcher.norm("  # A\u00a0“B” – C…\n\n1. `D`  > E  ")).isEqualTo("a \"b\" - c... d e");
    }
}
