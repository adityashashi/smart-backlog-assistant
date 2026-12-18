package com.smartbacklog.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.smartbacklog.TestData;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.TokenUsage;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

class MockBacklogAiClientTest {

    private static final String SAMPLE_KEY = "4be1c0d2" + "0".repeat(56);
    private static final String GENERIC_OVERVIEW = "Mock mode: no recorded response matches this input, so this is a"
            + " generic placeholder result. Set ANTHROPIC_API_KEY to analyse your own document.";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @TempDir
    Path samples;

    @Test
    void aKnownKeyReplaysItsFixture() throws IOException {
        writeFixture("generic.json", "generic", generic());
        writeFixture("sample-1.json", SAMPLE_KEY, TestData.RESULT);

        var response = client().analyze(new AiRequest("system", "user", SAMPLE_KEY));

        assertThat(response.result()).isEqualTo(TestData.RESULT);
        assertThat(response.mockFixture()).isEqualTo("sample-1.json");
        assertThat(response.model()).isEqualTo("test-model");
        assertThat(response.fallbackUsed()).isFalse();
        assertThat(response.stopReason()).isEqualTo("mock");
        assertThat(response.usage()).isEqualTo(new TokenUsage(0, 0, 0, 0));
        assertThat(response.messageId()).isEqualTo("mock");
    }

    @Test
    void anUnknownKeyFallsBackToTheGenericFixture() throws IOException {
        writeFixture("generic.json", "generic", generic());
        writeFixture("sample-1.json", SAMPLE_KEY, TestData.RESULT);

        var response = client().analyze(new AiRequest("system", "user", "f".repeat(64)));

        assertThat(response.result()).isEqualTo(generic());
        assertThat(response.mockFixture()).isEqualTo("generic.json");
        assertThat(response.usage()).isEqualTo(new TokenUsage(0, 0, 0, 0));
        assertThat(response.stopReason()).isEqualTo("mock");
    }

    @Test
    void aMalformedFixtureFailsConstructionNamingTheFile() throws IOException {
        writeFixture("generic.json", "generic", generic());
        Files.writeString(samples.resolve("mock-responses/sample-2.json"), "{\"key\": \"abc\", \"result\": {");

        assertThatIllegalStateException().isThrownBy(this::client).withMessageContaining("sample-2.json");
    }

    @Test
    void aFixtureWithoutAResultFailsConstructionNamingTheFile() throws IOException {
        writeFixture("generic.json", "generic", generic());
        Files.writeString(samples.resolve("mock-responses/sample-3.json"), "{\"key\": \"abc\"}");

        assertThatIllegalStateException().isThrownBy(this::client).withMessageContaining("sample-3.json");
    }

    @Test
    void aDuplicateKeyFailsConstructionNamingBothFiles() throws IOException {
        writeFixture("generic.json", "generic", generic());
        writeFixture("sample-1.json", SAMPLE_KEY, TestData.RESULT);
        writeFixture("sample-1-copy.json", SAMPLE_KEY, TestData.RESULT);

        assertThatIllegalStateException()
                .isThrownBy(this::client)
                .withMessageContaining("sample-1.json")
                .withMessageContaining("sample-1-copy.json");
    }

    @Test
    void theShippedGenericFixtureIsACompletePlaceholderResult() throws IOException {
        var repoSamples = props(""); // empty = the repo's samples/ directory
        var file = Path.of(repoSamples.samplesDir(), "mock-responses", "generic.json");
        var fixture = jsonMapper.readValue(file.toFile(), MockFixture.class);

        assertThat(fixture.key()).isEqualTo("generic");
        assertThat(fixture.result().summary().overview()).isEqualTo(GENERIC_OVERVIEW);
        assertThat(new MockBacklogAiClient(repoSamples, jsonMapper)
                        .analyze(new AiRequest("system", "user", "f".repeat(64)))
                        .result())
                .isEqualTo(fixture.result());
        // Every schema field is required (SDD §4.2): a missing or misspelled field would deserialize to null.
        assertThat(fixture).usingRecursiveAssertion().hasNoNullFields();
        assertThat(fixture.result().stories())
                .allSatisfy(story -> assertThat(story.sourceRefs()).isNotEmpty());
    }

    private MockBacklogAiClient client() {
        return new MockBacklogAiClient(props(samples.toString()), jsonMapper);
    }

    private void writeFixture(String fileName, String key, BacklogResult result) throws IOException {
        Files.createDirectories(samples.resolve("mock-responses"));
        var fixture = new MockFixture(key, "", "2026-12-19T00:00:00Z", "hand-written", "v1", result);
        Files.writeString(samples.resolve("mock-responses").resolve(fileName), jsonMapper.writeValueAsString(fixture));
    }

    private static BacklogResult generic() {
        var result = TestData.RESULT;
        return new BacklogResult(result.summary(), List.of(), result.backlogAnalysis(), List.of(), List.of());
    }

    private static AppProperties props(String samplesDir) {
        var zero = BigDecimal.ZERO;
        return new AppProperties(
                new AppProperties.Ai(
                        "mock",
                        "test-model",
                        "medium",
                        16000,
                        Duration.ofMinutes(5),
                        0,
                        true,
                        "v1",
                        new AppProperties.Price(zero, zero, zero, zero)),
                new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200),
                samplesDir);
    }
}
