package com.smartbacklog.api;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.input.SampleInfo;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.pipeline.AnalysisInput;
import com.smartbacklog.pipeline.AnalysisPipeline;
import com.smartbacklog.render.MarkdownRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The REST contract of SDD §5.1. Thin: each route builds an {@link AnalysisInput} and hands it to the pipeline. */
@RestController
@RequestMapping("/api")
public class AnalyzeController {

    private static final Logger log = LoggerFactory.getLogger(AnalyzeController.class);
    private static final MediaType MARKDOWN = MediaType.parseMediaType("text/markdown;charset=UTF-8");
    private static final String PASTED_TEXT = "pasted-text";

    public record Health(String status, String mode, String model, String promptVersion, String effort) {}

    private final AnalysisPipeline pipeline;
    private final SampleCatalog samples;
    private final MarkdownRenderer renderer;
    private final Health health;

    public AnalyzeController(
            AnalysisPipeline pipeline,
            SampleCatalog samples,
            MarkdownRenderer renderer,
            // api may not import ai or config (SDD §3.3), so the resolved mode is read off the client bean by name.
            @Value("#{@backlogAiClient.mode()}") String mode,
            @Value("${app.ai.model}") String model,
            @Value("${app.ai.prompt-version}") String promptVersion,
            @Value("${app.ai.effort}") String effort) {
        this.pipeline = pipeline;
        this.samples = samples;
        this.renderer = renderer;
        this.health = new Health("UP", mode, model, promptVersion, effort);
    }

    // No `consumes`: a non-multipart body then arrives with neither part and gets the §5.2 400, not Spring's 415.
    @PostMapping("/analyze")
    public AnalysisResponse analyze(
            @RequestPart(name = "document", required = false) MultipartFile document,
            @RequestParam(name = "text", required = false) String text,
            @RequestPart(name = "backlog", required = false) MultipartFile backlog)
            throws IOException {
        if ((document == null) == (text == null)) {
            throw new AppException(
                    ProblemType.INVALID_REQUEST, "Provide exactly one of 'document' (file) or 'text' (pasted text).");
        }
        if (text != null && text.isBlank()) {
            throw new AppException(ProblemType.EMPTY_DOCUMENT, "The pasted text is blank.");
        }
        // Size limits were enforced by the multipart resolver before this method ran (SDD §5.2 rule 3).
        var backlogName = backlog == null ? null : fileName(backlog);
        var backlogBytes = backlog == null ? null : backlog.getBytes();
        var input = document != null
                ? new AnalysisInput(fileName(document), document.getBytes(), null, backlogName, backlogBytes)
                : new AnalysisInput(PASTED_TEXT, null, text, backlogName, backlogBytes);
        logReceived("/api/analyze", document != null ? "upload" : "text", input);
        return pipeline.run(input);
    }

    @GetMapping("/samples")
    public List<SampleInfo> samples() {
        return samples.list();
    }

    @PostMapping("/samples/{id}/analyze")
    public AnalysisResponse analyzeSample(@PathVariable String id) throws IOException {
        var sample = samples.find(id);
        var input = new AnalysisInput(
                sample.documentName(),
                Files.readAllBytes(sample.documentPath()),
                null,
                sample.backlogName(),
                Files.readAllBytes(sample.backlogPath()));
        logReceived("/api/samples/" + sample.id() + "/analyze", "sample", input);
        return pipeline.run(input);
    }

    /** Stateless: the UI posts back the response it already holds, so the server keeps no analysis around. */
    @PostMapping("/export/markdown")
    public ResponseEntity<String> exportMarkdown(@RequestBody AnalysisResponse response) {
        if (response.result() == null || response.validation() == null || response.meta() == null) {
            throw new AppException(
                    ProblemType.INVALID_REQUEST,
                    "The body must be an analysis response with result, validation and meta.");
        }
        return ResponseEntity.ok()
                .contentType(MARKDOWN)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("stories.md")
                                .build()
                                .toString())
                .body(renderer.render(response));
    }

    @GetMapping("/health")
    public Health health() {
        return health;
    }

    private static void logReceived(String endpoint, String source, AnalysisInput input) {
        int docBytes = input.documentBytes() != null
                ? input.documentBytes().length
                : input.pastedText().getBytes(UTF_8).length;
        int backlogBytes = input.backlogBytes() == null ? 0 : input.backlogBytes().length;
        log.info(
                "request.received endpoint={} source={} docName={} docBytes={} backlogBytes={}",
                endpoint,
                source,
                sanitize(input.documentName()),
                docBytes,
                backlogBytes);
    }

    // A part without a file name becomes "", which the reader rejects as an unsupported type instead of an NPE.
    private static String fileName(MultipartFile file) {
        return Objects.requireNonNullElse(file.getOriginalFilename(), "");
    }

    /** SDD §8.2's rule: a client-chosen file name could otherwise forge log lines. */
    private static String sanitize(String name) {
        var safe = name.replaceAll("[^A-Za-z0-9._ -]", "_");
        return safe.length() > 100 ? safe.substring(0, 100) : safe;
    }
}
