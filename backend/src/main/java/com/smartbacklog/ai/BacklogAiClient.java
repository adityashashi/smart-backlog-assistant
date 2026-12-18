package com.smartbacklog.ai;

/** The seam between the pipeline and the model (SDD §7.1); live and mock implementations sit behind it. */
public interface BacklogAiClient {

    /** Throws {@code AppException} with an {@code ai-*} or {@code analysis-refused} type. */
    AiResponse analyze(AiRequest request);

    /** "live" or "mock". */
    String mode();
}
