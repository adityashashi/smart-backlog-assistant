package com.smartbacklog.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

/** Runs against the real {@code samples/} directory, found by the same auto-detection the app uses. */
class SampleCatalogTest {

    private final AppProperties props = new AppProperties(
            null, new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200), "");
    private final Path samplesDir = Path.of(props.samplesDir());
    private final SampleCatalog catalog = new SampleCatalog(JsonMapper.builder().build(), props);

    @Test
    void listsTheRubricHeadersSortedById() {
        assertThat(catalog.list())
                .extracting(SampleInfo::id, SampleInfo::useCase, SampleInfo::documentName, SampleInfo::backlogName)
                .containsExactly(
                        tuple("sample-1", "a", "01-pocketly-sprint-planning.md", "01-pocketly.backlog.json"),
                        tuple("sample-2", "b", "02-careslot-booking-prd.pdf", "02-careslot.backlog.json"),
                        tuple("sample-3", "c", "03-platform-requests-slack.txt", "03-devplatform.backlog.json"));
    }

    @Test
    void findResolvesPathsUnderTheSamplesDir() {
        var sample = catalog.find("sample-1");

        assertThat(sample.title()).isEqualTo("Pocketly sprint-planning transcript");
        assertThat(sample.documentPath()).isEqualTo(samplesDir.resolve("inputs/01-pocketly-sprint-planning.md"));
        assertThat(sample.backlogPath()).isEqualTo(samplesDir.resolve("backlogs/01-pocketly.backlog.json"));
        assertThat(sample.documentPath()).isRegularFile();
        assertThat(sample.backlogPath()).isRegularFile();
    }

    @Test
    void unknownIdIsSampleNotFound() {
        assertThatThrownBy(() -> catalog.find("sample-9"))
                .isInstanceOfSatisfying(
                        AppException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.SAMPLE_NOT_FOUND));
    }

    @Test
    void everySampleInputAndBacklogParses() throws IOException {
        var inputs = samplesDir.resolve("inputs");
        var backlogs = samplesDir.resolve("backlogs");
        assumeTrue(
                Files.isDirectory(inputs) && Files.isDirectory(backlogs),
                "samples/inputs or samples/backlogs is missing; the scaffold has not added the sample files yet");
        var reader = new DocumentReader(props);
        var parser = new BacklogParser(JsonMapper.builder().build(), props);

        try (var files = Files.list(inputs)) {
            assertThat(files.toList())
                    .hasSizeGreaterThanOrEqualTo(3)
                    .allSatisfy(
                            file -> assertThat(reader.read(file.getFileName().toString(), Files.readAllBytes(file))
                                            .text())
                                    .isNotBlank());
        }
        try (var files = Files.list(backlogs)) {
            assertThat(files.toList())
                    .hasSize(3)
                    .allSatisfy(file -> assertThat(
                                    parser.parse(Files.readAllBytes(file)).items())
                            .isNotEmpty());
        }
    }
}
