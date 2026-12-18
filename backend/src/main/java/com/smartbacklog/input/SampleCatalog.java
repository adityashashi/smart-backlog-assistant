package com.smartbacklog.input;

import com.smartbacklog.config.AppProperties;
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

    /** Every sample, sorted by id. */
    public List<SampleInfo> list() {
        throw new UnsupportedOperationException("T-02");
    }

    /** Throws {@code AppException(SAMPLE_NOT_FOUND)} for an unknown id. */
    public SampleInfo find(String id) {
        throw new UnsupportedOperationException("T-02");
    }
}
