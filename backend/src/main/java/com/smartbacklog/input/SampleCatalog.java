package com.smartbacklog.input;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The built-in samples under {@code app.samples-dir}, read from the rubric headers (SDD §5.1, §14.3). */
@Component
public class SampleCatalog {

    private final JsonMapper jsonMapper;
    private final AppProperties props;

    public SampleCatalog(JsonMapper jsonMapper, AppProperties props) {
        this.jsonMapper = jsonMapper;
        this.props = props;
    }

    /** Every sample, sorted by id. Read on each call: three small files, and an edited rubric shows up at once. */
    public List<SampleInfo> list() {
        var samplesDir = Path.of(props.samplesDir());
        try (var rubrics = Files.list(rubricsDir())) {
            return rubrics.filter(file -> file.toString().endsWith(".json"))
                    .map(file -> info(samplesDir, file))
                    .sorted(Comparator.comparing(SampleInfo::id))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The eval reads the full rubrics from here: {@code eval} may not depend on {@code config} (SDD §3.3). */
    public Path rubricsDir() {
        return Path.of(props.samplesDir(), "rubrics");
    }

    /** Throws {@code AppException(SAMPLE_NOT_FOUND)} for an unknown id. */
    public SampleInfo find(String id) {
        return list().stream()
                .filter(sample -> sample.id().equals(id))
                .findFirst()
                .orElseThrow(
                        () -> new AppException(ProblemType.SAMPLE_NOT_FOUND, "No sample has id '%s'.".formatted(id)));
    }

    private SampleInfo info(Path samplesDir, Path rubric) {
        var header = jsonMapper.readTree(rubric.toFile());
        var document = samplesDir.resolve(header.get("input").asString()).normalize();
        var backlog = samplesDir.resolve(header.get("backlog").asString()).normalize();
        return new SampleInfo(
                header.get("id").asString(),
                header.get("title").asString(),
                header.get("useCase").asString(),
                document.getFileName().toString(),
                backlog.getFileName().toString(),
                document,
                backlog);
    }
}
