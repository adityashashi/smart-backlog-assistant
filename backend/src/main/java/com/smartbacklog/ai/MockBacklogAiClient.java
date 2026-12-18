package com.smartbacklog.ai;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.TokenUsage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Serves canned responses by fixture key (SDD §7.5), so the app, CLI, eval and tests run with no API key. An
 * input without a canned response gets the {@code generic} fixture, whose quotes validation flags as not found.
 */
public class MockBacklogAiClient implements BacklogAiClient {

    private static final Logger log = LoggerFactory.getLogger(MockBacklogAiClient.class);
    private static final String GENERIC_KEY = "generic";
    private static final TokenUsage NO_USAGE = new TokenUsage(0, 0, 0, 0);

    private record Recording(String fileName, BacklogResult result) {}

    private final Map<String, Recording> recordings = new HashMap<>();
    private final String model;

    public MockBacklogAiClient(AppProperties props, JsonMapper jsonMapper) {
        model = props.ai().model();
        var dir = Path.of(props.samplesDir(), "mock-responses");
        try (var files = Files.newDirectoryStream(dir, "*.json")) {
            for (var file : files) {
                var fixture = read(file, jsonMapper);
                var name = file.getFileName().toString();
                var previous = recordings.put(fixture.key(), new Recording(name, fixture.result()));
                // Directory order is unspecified, so a duplicate key would replay either file at random.
                if (previous != null) {
                    throw new IllegalStateException(
                            "mock fixtures " + previous.fileName() + " and " + name + " share key " + fixture.key());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot list mock fixtures in " + dir, e);
        }
        if (!recordings.containsKey(GENERIC_KEY)) {
            throw new IllegalStateException("no mock fixture with key \"generic\" in " + dir);
        }
    }

    @Override
    public AiResponse analyze(AiRequest request) {
        var key = request.fixtureKey();
        var recording = recordings.get(key);
        var shortKey = key.substring(0, Math.min(8, key.length()));
        if (recording != null) {
            log.info("ai.mock.hit fixture={} key={}", recording.fileName(), shortKey);
        } else {
            log.warn("ai.mock.miss key={} using generic fixture", shortKey);
            recording = recordings.get(GENERIC_KEY);
        }
        return new AiResponse(recording.result(), model, false, "mock", NO_USAGE, recording.fileName(), "mock");
    }

    @Override
    public String mode() {
        return "mock";
    }

    // Failing startup beats serving a half-read fixture: a broken recording would look like a model regression.
    private static MockFixture read(Path file, JsonMapper jsonMapper) {
        MockFixture fixture;
        try {
            fixture = jsonMapper.readValue(file.toFile(), MockFixture.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("malformed mock fixture " + file.getFileName(), e);
        }
        if (fixture.key() == null || fixture.result() == null) {
            throw new IllegalStateException("malformed mock fixture " + file.getFileName() + ": needs key and result");
        }
        return fixture;
    }
}
