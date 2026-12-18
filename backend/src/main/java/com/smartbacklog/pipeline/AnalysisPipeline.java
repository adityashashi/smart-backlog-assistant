package com.smartbacklog.pipeline;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.smartbacklog.ai.AiRequest;
import com.smartbacklog.ai.BacklogAiClient;
import com.smartbacklog.ai.PromptBuilder;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.input.BacklogParser;
import com.smartbacklog.input.DocumentReader;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.InputInfo;
import com.smartbacklog.model.RunMeta;
import com.smartbacklog.model.StageTiming;
import com.smartbacklog.model.ValidationReport;
import com.smartbacklog.validation.ResultValidator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

/** parse_input → parse_backlog → build_prompt → ai_call → validate, timed and logged per stage (SDD §3.2). */
@Service
public class AnalysisPipeline {

    private static final Logger log = LoggerFactory.getLogger(AnalysisPipeline.class);

    private final DocumentReader reader;
    private final BacklogParser backlogParser;
    private final PromptBuilder promptBuilder;
    private final BacklogAiClient ai;
    private final ResultValidator validator;
    private final CostEstimator costEstimator;
    private final AppProperties props;

    public AnalysisPipeline(
            DocumentReader reader,
            BacklogParser backlogParser,
            PromptBuilder promptBuilder,
            BacklogAiClient ai,
            ResultValidator validator,
            CostEstimator costEstimator,
            AppProperties props) {
        this.reader = reader;
        this.backlogParser = backlogParser;
        this.promptBuilder = promptBuilder;
        this.ai = ai;
        this.validator = validator;
        this.costEstimator = costEstimator;
        this.props = props;
    }

    /** Any {@code AppException} from a stage propagates unchanged; the adapters map it to a response. */
    public AnalysisResponse run(AnalysisInput input) {
        long started = System.nanoTime();
        var stages = new Stages();

        var doc = input.documentBytes() != null
                ? reader.read(input.documentName(), input.documentBytes())
                : reader.readText(input.pastedText());
        var sha = sha256Hex(doc.text());
        var pages = doc.pages() == null ? "" : " pages=" + doc.pages();
        stages.endAndLog(
                "parse_input",
                "input.parsed",
                "format=" + doc.format().wire() + pages + " chars=" + doc.text().length() + " sha="
                        + sha.substring(0, 8));

        var backlog = backlogParser.parse(input.backlogBytes());
        var source = input.backlogBytes() == null ? " source=none" : "";
        stages.endAndLog(
                "parse_backlog", "backlog.parsed", "items=" + backlog.items().size() + source);

        var prompt = promptBuilder.build(doc, backlog);
        var request = new AiRequest(prompt.system(), prompt.user(), fixtureKey(doc.text(), backlog));
        stages.endAndLog(
                "build_prompt",
                "prompt.built",
                "promptVersion=" + props.ai().promptVersion() + " systemChars="
                        + prompt.system().length() + " userChars="
                        + prompt.user().length());

        var response = ai.analyze(request);
        var usage = response.usage();
        // Not logged here: the client already writes the ai_call line (ai.call.done or ai.mock.hit, SDD §11.1).
        long aiMs = stages.end(
                "ai_call",
                "stop=" + response.stopReason() + " in=" + usage.inputTokens() + " out=" + usage.outputTokens());

        var result = response.result();
        var validation = validator.validate(result, doc, backlog);
        stages.endAndLog("validate", "validation.done", validationDetail(result, validation));

        var cost = costEstimator.estimate(usage);
        long totalMs = millisSince(started);
        var analysis = result.backlogAnalysis();
        log.info(
                "analysis.done stories={} duplicates={} conflicts={} gaps={} openQuestions={} costUsd={} totalMs={}",
                result.stories().size(),
                analysis.duplicates().size(),
                analysis.conflicts().size(),
                analysis.gaps().size(),
                result.openQuestions().size(),
                cost.toPlainString(),
                totalMs);

        var info = new InputInfo(
                doc.name(),
                doc.format().wire(),
                doc.text().length(),
                doc.pages(),
                backlog.items().size(),
                sha);
        var meta = new RunMeta(
                // Set by RequestIdFilter or the CLI, so meta, logs and any ProblemDetail share one id (SDD §11.2).
                MDC.get("requestId"),
                ai.mode(),
                response.model(),
                response.fallbackUsed(),
                props.ai().promptVersion(),
                props.ai().effort(),
                response.stopReason(),
                usage,
                cost,
                totalMs,
                aiMs,
                response.mockFixture(),
                info,
                stages.timings(),
                Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
        return new AnalysisResponse(result, validation, meta);
    }

    /**
     * SHA-256 of the normalized text and the canonical backlog (SDD §7.5); the CLI reuses it to record fixtures. The
     * file name, prompt version and model stay out, so a sample matches by any route and survives prompt changes.
     */
    public static String fixtureKey(String documentText, Backlog backlog) {
        return sha256Hex(documentText + "\n\u0000\n" + BacklogParser.canonicalJson(backlog));
    }

    private static String validationDetail(BacklogResult result, ValidationReport v) {
        var quotes = v.quotes();
        return "status=" + v.status()
                + " requirements=" + result.summary().keyRequirements().size()
                + " verified=" + quotes.verified()
                + " fuzzy=" + quotes.fuzzy()
                + " notFound=" + quotes.notFound()
                + " unsupportedStories=" + v.unsupportedStoryIds().size()
                + " unknownRefs=" + v.unknownReferences().size()
                + " warnings=" + v.warnings().size()
                + " injectionSuspected=" + v.injection().suspected()
                + " injectionReported=" + v.injection().reportedByModel();
    }

    private static String sha256Hex(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java platform must provide SHA-256", e);
        }
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /**
     * Back-to-back stage timings of one run. A detail holds counts only and doubles as the log line, so the UI and
     * {@code run-log.txt} show the same process the logs do (SDD §11.1).
     */
    private static final class Stages {
        private final List<StageTiming> timings = new ArrayList<>();
        private long start = System.nanoTime();

        long end(String stage, String detail) {
            long ms = millisSince(start);
            timings.add(new StageTiming(stage, ms, detail));
            start = System.nanoTime();
            return ms;
        }

        void endAndLog(String stage, String event, String detail) {
            log.info("{} {} ms={}", event, detail, end(stage, detail));
        }

        List<StageTiming> timings() {
            return List.copyOf(timings);
        }
    }
}
