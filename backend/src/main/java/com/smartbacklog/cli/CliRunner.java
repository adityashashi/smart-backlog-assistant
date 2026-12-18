package com.smartbacklog.cli;

import static java.util.stream.Collectors.joining;

import com.smartbacklog.eval.EvalRunner;
import com.smartbacklog.input.BacklogParser;
import com.smartbacklog.input.DocumentReader;
import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.input.SampleInfo;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.ProblemType;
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

    private final AnalysisPipeline pipeline;
    private final DocumentReader reader;
    private final BacklogParser backlogParser;
    private final MarkdownRenderer renderer;
    private final SampleCatalog catalog;
    private final JsonMapper jsonMapper;
    private final EvalRunner evalRunner;
    private int exitCode;

    public CliRunner(
            AnalysisPipeline pipeline,
            DocumentReader reader,
            BacklogParser backlogParser,
            MarkdownRenderer renderer,
            SampleCatalog catalog,
            JsonMapper jsonMapper,
            EvalRunner evalRunner) {
        this.pipeline = pipeline;
        this.reader = reader;
        this.backlogParser = backlogParser;
        this.renderer = renderer;
        this.catalog = catalog;
        this.jsonMapper = jsonMapper;
        this.evalRunner = evalRunner;
    }

    @Override
    public void run(ApplicationArguments args) {
        MDC.put(
                "requestId",
                "cli-" + HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextInt()));
        try {
            // Every mode (a single file here, --eval beside it) shares this catch block, so stderr and exit codes
            // stay uniform.
            exitCode = args.containsOption("eval") ? runEval(args) : analyzeFile(args);
        } catch (UsageException e) {
            exitCode = fail(2, ProblemType.INVALID_REQUEST.slug(), e.getMessage(), null);
        } catch (AppException e) {
            exitCode = fail(exitCodeFor(e.type()), e.type().slug(), e.detail(), null);
        } catch (RuntimeException e) {
            var detail = "Unexpected " + e.getClass().getSimpleName() + "; the log has the stack trace.";
            exitCode = fail(1, ProblemType.INTERNAL_ERROR.slug(), detail, e);
        } finally {
            MDC.remove("requestId");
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
            // Report writing failed after the runs; exit 1 like any other unexpected failure.
            throw new UncheckedIOException(e);
        }
    }

    private int analyzeFile(ApplicationArguments args) {
        var input = Path.of(option(args, "input").orElseThrow(() -> new UsageException("Missing --input=<file>.")));
        var backlog = option(args, "backlog").map(Path::of);
        var out = option(args, "out").map(Path::of).orElseGet(() -> defaultOut(input));
        var documentBytes = read(input);
        var backlogBytes = backlog.map(CliRunner::read).orElse(null);

        var response = pipeline.run(new AnalysisInput(
                input.getFileName().toString(),
                documentBytes,
                null,
                backlog.map(p -> p.getFileName().toString()).orElse(null),
                backlogBytes));

        var meta = response.meta();
        var summary = String.format(
                Locale.ROOT,
                "Wrote %s (%d stories, validation %s, $%s, %.1f s)",
                out,
                response.result().stories().size(),
                response.validation().status(),
                meta.estimatedCostUsd().toPlainString(),
                meta.latencyMs() / 1000.0);
        // The run log repeats the stage log lines (same key=value detail), so a run is reviewable after the fact.
        var runLog = meta.stages().stream()
                        .map(s -> s.stage() + " " + s.detail() + " ms=" + s.ms())
                        .collect(joining("\n", "", "\n"))
                + summary + "\n";

        var files = new LinkedHashMap<String, String>();
        files.put("result.json", json(response));
        files.put("stories.md", renderer.render(response));
        files.put("run-log.txt", runLog);
        // Only a live reply is worth recording; T-14 copies these into samples/mock-responses/ (SDD §7.5).
        if (meta.mode().equals("live")) {
            files.put("mock-fixture.json", json(fixture(input, documentBytes, backlogBytes, response)));
        }
        write(out, files);

        System.out.println(summary);
        log.info("cli.done out={} files={} exit=0", out, String.join(",", files.keySet()));
        return 0;
    }

    private MockFixture fixture(Path input, byte[] documentBytes, byte[] backlogBytes, AnalysisResponse response) {
        // Re-read rather than widen the pipeline's contract: the key needs the normalized text, which the response
        // deliberately does not carry.
        var text = reader.read(input.getFileName().toString(), documentBytes).text();
        var key = AnalysisPipeline.fixtureKey(text, backlogParser.parse(backlogBytes));
        var absolute = input.toAbsolutePath().normalize();
        var sample = catalog.list().stream()
                .filter(s -> s.documentPath().equals(absolute))
                .map(SampleInfo::id)
                .findFirst()
                .orElse(null);
        var meta = response.meta();
        return new MockFixture(key, sample, meta.generatedAt(), meta.model(), meta.promptVersion(), response.result());
    }

    private String json(Object value) {
        return jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value) + "\n";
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
            throw new UsageException(
                    "Cannot write to " + out + ": " + e.getClass().getSimpleName());
        }
    }

    /** Exit code 2: the arguments or paths are wrong, before any analysis starts. */
    private static final class UsageException extends RuntimeException {
        UsageException(String message) {
            super(message);
        }
    }
}
