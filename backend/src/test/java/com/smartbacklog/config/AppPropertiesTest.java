package com.smartbacklog.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.unit.DataSize;

class AppPropertiesTest {

    @Test
    void bindsEverySddDefaultFromApplicationYml() throws IOException {
        var props = bind(Map.of());

        var ai = props.ai();
        assertThat(ai.mode()).isEqualTo("auto");
        assertThat(ai.model()).isNotBlank(); // the model id itself lives only in application.yml
        assertThat(ai.effort()).isEqualTo("medium");
        assertThat(ai.maxTokens()).isEqualTo(16000);
        assertThat(ai.timeout()).isEqualTo(Duration.ofMinutes(5));
        assertThat(ai.maxRetries()).isEqualTo(2);
        assertThat(ai.fallbacksEnabled()).isTrue();
        assertThat(ai.promptVersion()).isEqualTo("v1");
        assertThat(ai.price().inputPerMtok()).isEqualByComparingTo("4.00");
        assertThat(ai.price().outputPerMtok()).isEqualByComparingTo("20.00");
        assertThat(ai.price().cacheWritePerMtok()).isEqualByComparingTo("5.00");
        assertThat(ai.price().cacheReadPerMtok()).isEqualByComparingTo(new BigDecimal("0.20"));
        assertThat(props.limits().maxFileBytes()).isEqualTo(DataSize.ofMegabytes(5));
        assertThat(props.limits().maxBacklogBytes()).isEqualTo(DataSize.ofMegabytes(1));
        assertThat(props.limits().maxDocumentChars()).isEqualTo(150_000);
        assertThat(props.limits().maxBacklogItems()).isEqualTo(200);
        // Maven runs from backend/, so auto-detection finds the repo's samples one level up.
        assertThat(Path.of(props.samplesDir())).isAbsolute().endsWith(Path.of("samples"));
    }

    @Test
    void environmentVariablesOverrideByRelaxedBinding() throws IOException {
        var props = bind(Map.of("APP_AI_EFFORT", "low", "APP_LIMITS_MAX_FILE_BYTES", "2MB"));

        assertThat(props.ai().effort()).isEqualTo("low");
        assertThat(props.limits().maxFileBytes()).isEqualTo(DataSize.ofMegabytes(2));
        assertThat(props.ai().model()).isEqualTo(bind(Map.of()).ai().model());
    }

    @Test
    void samplesDirIsDetectedFromTheRepoRoot(@TempDir Path repo) throws IOException {
        Files.createDirectories(repo.resolve("samples/rubrics"));
        Files.createDirectories(repo.resolve("backend"));

        assertThat(AppProperties.resolveSamplesDir("", repo)).isEqualTo(repo.resolve("samples"));
    }

    @Test
    void samplesDirIsDetectedFromBackend(@TempDir Path repo) throws IOException {
        Files.createDirectories(repo.resolve("samples/rubrics"));
        Files.createDirectories(repo.resolve("backend"));

        assertThat(AppProperties.resolveSamplesDir(null, repo.resolve("backend")))
                .isEqualTo(repo.resolve("samples"));
    }

    @Test
    void aSamplesDirWithoutRubricsIsSkipped(@TempDir Path repo) throws IOException {
        Files.createDirectories(repo.resolve("backend/samples"));
        Files.createDirectories(repo.resolve("samples/rubrics"));

        assertThat(AppProperties.resolveSamplesDir("", repo.resolve("backend"))).isEqualTo(repo.resolve("samples"));
    }

    @Test
    void aConfiguredSamplesDirWins(@TempDir Path repo) {
        assertThat(AppProperties.resolveSamplesDir("/app/samples", repo)).isEqualTo(Path.of("/app/samples"));
        assertThat(AppProperties.resolveSamplesDir("data", repo)).isEqualTo(repo.resolve("data"));
    }

    @Test
    void startupFailsWhenNoSamplesDirIsFound(@TempDir Path empty) {
        assertThatIllegalStateException()
                .isThrownBy(() -> AppProperties.resolveSamplesDir("", empty))
                .withMessageContaining("APP_SAMPLES_DIR");
    }

    private static AppProperties bind(Map<String, Object> env) throws IOException {
        var environment = new StandardEnvironment();
        var sources = environment.getPropertySources();
        // Only application.yml plus the given map: the real environment (CI sets APP_AI_MODE=mock) must not leak in.
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"))
                .forEach(sources::addLast);
        sources.addFirst(new SystemEnvironmentPropertySource("test-env", env));
        return Binder.get(environment).bind("app", AppProperties.class).get();
    }
}
