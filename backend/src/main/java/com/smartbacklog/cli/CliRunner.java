package com.smartbacklog.cli;

import static java.util.stream.Collectors.joining;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.smartbacklog.eval.EvalRunner;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.model.RunMeta;
import com.smartbacklog.pipeline.AnalysisInput;
import com.smartbacklog.pipeline.AnalysisPipeline;
import com.smartbacklog.render.MarkdownRenderer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The command-line front door (SDD §5.4): one document in, {@code result.json}, {@code stories.md} and a run log out. */
@Component
@Profile("cli")
public class CliRunner implements ApplicationRunner, ExitCodeGenerator {

    private static final Logger log = LoggerFactory.getLogger(CliRunner.class);
    private static final Set<String> OPTIONS = Set.of("input", "backlog", "out", "eval", "min-score");

    private final AnalysisPipeline pipeline;
    private final MarkdownRenderer renderer;
    private final JsonMapper jsonMapper;
    private final EvalRunner evalRunner;
    private int exitCode;

    public CliRunner(
            AnalysisPipeline pipeline, MarkdownRenderer renderer, JsonMapper jsonMapper, EvalRunner evalRunner) {
        this.pipeline = pipeline;
        this.renderer = renderer;
        this.jsonMapper = jsonMapper;
        this.evalRunner = evalRunner;
    }

    @Override
    public void run(ApplicationArguments args) {
        MDC.put(
                RunMeta.MDC_REQUEST_ID,
                "cli-" + HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextInt()));
        try {
            // Every mode (a single file here, --eval beside it) shares this catch block, so stderr and exit codes
            // stay uniform.
            checkOptions(args);
            exitCode = args.containsOption("eval") ? runEval(args) : analyzeFile(args);
        } catch (UsageException e) {
            exitCode = fail(2, ProblemType.INVALID_REQUEST.slug(), e.getMessage(), null);
        } catch (AppException e) {
            exitCode = fail(exitCodeFor(e.type()), e.type().slug(), e.detail(), null);
        } catch (UncheckedIOException e) {
            // Output could not be written after the analysis ran: the arguments were fine, so 1, not 2 (SDD §5.4).
            exitCode = fail(1, ProblemType.INTERNAL_ERROR.slug(), e.getMessage(), e);
        } catch (RuntimeException e) {
            var detail = "Unexpected " + e.getClass().getSimpleName() + "; the log has the stack trace.";
            exitCode = fail(1, ProblemType.INTERNAL_ERROR.slug(), detail, e);
        } finally {
            MDC.remove(RunMeta.MDC_REQUEST_ID);
        }
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    /** {@code out/<input file name without extension>}, relative to the working directory. */
    static Path defaultOut(Path input) {
        var name = input.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return Path.of("out", dot > 0 ? name.substring(0, dot) : name);
    }

    // The exit code follows the HTTP status class, so a script can tell bad input (3) from a failing model (4).
    static int exitCodeFor(ProblemType type) {
        if (type == ProblemType.INTERNAL_ERROR) return 1;
        return type.status() < 500 ? 3 : 4;
    }

    // Dotted options are Spring properties (--spring.profiles.active=cli); an undotted one must be ours, so a typo
    // such as --bcklog= fails instead of quietly running without a backlog.
    private static void checkOptions(ApplicationArguments args) {
        for (var name : args.getOptionNames()) {
            if (!name.contains(".") && !OPTIONS.contains(name)) throw new UsageException("Unknown option --" + name);
        }
        if (!args.getNonOptionArgs().isEmpty()) {
            throw new UsageException("Unexpected argument '%s'; options look like --input=<file>."
                    .formatted(args.getNonOptionArgs().getFirst()));
        }
    }

    private int runEval(ApplicationArguments args) {
        var out = Path.of(option(args, "out").orElse("out/eval"));
        double minScore;
        try {
            minScore = Double.parseDouble(option(args, "min-score").orElse("1.0"));
        } catch (NumberFormatException e) {
            throw new UsageException("--min-score must be a number between 0 and 1.");
        }
        if (minScore < 0 || minScore > 1) throw new UsageException("--min-score must be between 0 and 1.");
        try {
            return evalRunner.run(out, minScore);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private int analyzeFile(ApplicationArguments args) {
        var input = Path.of(option(args, "input").orElseThrow(() -> new UsageException("Missing --input=<file>.")));
        var backlog = option(args, "backlog").map(Path::of);
        var out = option(args, "out").map(Path::of).orElseGet(() -> defaultOut(input));
        var analysisInput = new AnalysisInput(
                input.getFileName().toString(),
                read(input),
                null,
                backlog.map(p -> p.getFileName().toString()).orElse(null),
                backlog.map(CliRunner::read).orElse(null));

        // run-log.txt is the run's own INFO log messages (SDD §5.4), captured rather than rebuilt so they cannot drift.
        var appLogger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("com.smartbacklog");
        var logLines = new ListAppender<ILoggingEvent>();
        logLines.start();
        appLogger.addAppender(logLines);
        AnalysisResponse response;
        try {
            response = pipeline.run(analysisInput);
        } finally {
            appLogger.detachAppender(logLines);
        }

        var meta = response.meta();
        var summary = String.format(
                Locale.ROOT,
                "Wrote %s (%d stories, validation %s, $%s, %.1f s)",
                out,
                response.result().stories().size(),
                response.validation().status(),
                meta.estimatedCostUsd().toPlainString(),
                meta.latencyMs() / 1000.0);
        var runLog = logLines.list.stream()
                .filter(e -> e.getLevel().isGreaterOrEqual(Level.INFO))
                .map(e -> e.getFormattedMessage() + "\n")
                .collect(joining("", "", summary + "\n"));

        var files = new LinkedHashMap<String, String>();
        files.put("result.json", EvalRunner.json(jsonMapper, response));
        files.put("stories.md", renderer.render(response));
        files.put("run-log.txt", runLog);
        // Only a live reply is worth recording as a mock fixture (SDD §7.5).
        if (meta.mode().equals("live")) {
            var fixture = new MockFixture(
                    meta.fixtureKey(),
                    meta.input().documentName(),
                    meta.generatedAt(),
                    meta.model(),
                    meta.promptVersion(),
                    response.result());
            files.put("mock-fixture.json", EvalRunner.json(jsonMapper, fixture));
        }
        write(out, files);

        System.out.println(summary);
        log.info("cli.done out={} files={} exit=0", out, String.join(",", files.keySet()));
        return 0;
    }

    private static int fail(int code, String slug, String detail, RuntimeException cause) {
        System.err.println("ERROR " + slug + ": " + detail);
        if (cause != null) {
            log.error("cli.done files=none exit={}", code, cause);
        } else {
            log.warn("cli.done files=none exit={} type={}", code, slug);
        }
        return code;
    }

    /** Empty when absent; a present option needs exactly one non-blank value. */
    private static Optional<String> option(ApplicationArguments args, String name) {
        var values = args.getOptionValues(name);
        if (values == null) return Optional.empty();
        if (values.size() != 1 || values.getFirst().isBlank()) {
            throw new UsageException("--%s needs one value, as in --%s=<path>.".formatted(name, name));
        }
        return Optional.of(values.getFirst());
    }

    private static byte[] read(Path file) {
        if (!Files.isRegularFile(file)) throw new UsageException("No such file: " + file);
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UsageException("Cannot read " + file + ": " + e.getClass().getSimpleName());
        }
    }

    private static void write(Path out, Map<String, String> files) {
        var written = new ArrayList<Path>();
        try {
            Files.createDirectories(out);
            for (var file : files.entrySet()) {
                written.add(Files.writeString(out.resolve(file.getKey()), file.getValue()));
            }
        } catch (IOException e) {
            // No partial output (SDD §5.4): a half-written directory would pass for a finished run.
            written.forEach(path -> path.toFile().delete());
            throw new UncheckedIOException(
                    "Cannot write to " + out + ": " + e.getClass().getSimpleName(), e);
        }
    }

    /** Exit code 2: the arguments or input paths are wrong, before any analysis starts. */
    private static final class UsageException extends RuntimeException {
        UsageException(String message) {
            super(message);
        }
    }
}
