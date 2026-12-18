package com.smartbacklog.validation;

import com.smartbacklog.input.SourceDocument;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.ValidationReport;
import org.springframework.stereotype.Component;

/** All SDD §9 checks. It annotates the result and never modifies it, so the user sees what the model said. */
@Component
public class ResultValidator {

    public ValidationReport validate(BacklogResult result, SourceDocument doc, Backlog backlog) {
        throw new UnsupportedOperationException("T-03");
    }
}
