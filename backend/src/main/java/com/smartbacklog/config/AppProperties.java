package com.smartbacklog.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Every {@code app.*} setting (SDD §13). Defaults live in {@code application.yml} only, so there is one place to
 * read them; code reads this record, never the environment.
 *
 * @param samplesDir absolute path of the samples directory, auto-detected when configured empty
 */
@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @NotNull @Valid Ai ai, @NotNull @Valid Limits limits, String samplesDir) {

    public AppProperties {
        samplesDir = resolveSamplesDir(samplesDir, Path.of("").toAbsolutePath()).toString();
    }

    public record Ai(
            @NotBlank String mode,
            @NotBlank String model,
            @NotBlank String effort,
            @Positive long maxTokens,
            @NotNull Duration timeout,
            @PositiveOrZero int maxRetries,
            boolean fallbacksEnabled,
            @NotBlank String promptVersion,
            @NotNull @Valid Price price) {}

    /** USD per million tokens (SDD §7.6). */
    public record Price(
            @NotNull @PositiveOrZero BigDecimal inputPerMtok,
            @NotNull @PositiveOrZero BigDecimal outputPerMtok,
            @NotNull @PositiveOrZero BigDecimal cacheWritePerMtok,
            @NotNull @PositiveOrZero BigDecimal cacheReadPerMtok) {}

    public record Limits(
            @NotNull DataSize maxFileBytes,
            @NotNull DataSize maxBacklogBytes,
            @Positive int maxDocumentChars,
            @Positive int maxBacklogItems) {}

    /**
     * Maven runs from {@code backend/} and {@code scripts/run-cli.sh} from the repo root, so an empty setting looks
     * in both places; {@code rubrics/} marks the real samples directory. Docker sets an absolute path instead.
     */
    static Path resolveSamplesDir(String configured, Path workingDir) {
        if (configured != null && !configured.isBlank()) {
            return workingDir.resolve(configured).normalize();
        }
        return Stream.of(workingDir.resolve("samples"), workingDir.resolve("../samples"))
                .map(Path::normalize)
                .filter(dir -> Files.isDirectory(dir.resolve("rubrics")))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("app.samples-dir is empty and neither ./samples nor"
                        + " ../samples under " + workingDir + " contains rubrics/; set APP_SAMPLES_DIR"));
    }
}
