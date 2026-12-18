package com.smartbacklog.pipeline;

import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.Backlog;
import org.springframework.stereotype.Service;

/** parse_input → parse_backlog → build_prompt → ai_call → validate, timed and logged per stage (SDD §3.2). */
@Service
public class AnalysisPipeline {

    public AnalysisResponse run(AnalysisInput input) {
        throw new UnsupportedOperationException("T-06");
    }

    /** SHA-256 of the normalized text and the canonical backlog (SDD §7.5); the CLI reuses it to record fixtures. */
    public static String fixtureKey(String documentText, Backlog backlog) {
        throw new UnsupportedOperationException("T-06");
    }
}
