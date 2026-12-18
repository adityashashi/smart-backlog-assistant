package com.smartbacklog.ai;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.input.SourceDocument;
import com.smartbacklog.model.Backlog;
import org.springframework.stereotype.Component;

/** Loads the versioned prompt files and renders the user message by single-pass substitution (SDD §8.2). */
@Component
public class PromptBuilder {

    private final AppProperties props;

    public PromptBuilder(AppProperties props) {
        this.props = props;
    }

    public RenderedPrompt build(SourceDocument doc, Backlog backlog) {
        throw new UnsupportedOperationException("T-04");
    }
}
