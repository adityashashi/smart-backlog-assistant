package com.smartbacklog.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every expected failure. The detail names the problem with numbers and ids, never document text, because it is
 * shown to the user and logged.
 */
public class AppException extends RuntimeException {

    private final ProblemType type;
    private final Integer retryAfterSeconds;
    private final Map<String, Object> properties = new LinkedHashMap<>();

    public AppException(ProblemType type, String detail) {
        this(type, detail, null);
    }

    /** {@code retryAfterSeconds} is copied to the {@code Retry-After} header; null when unknown. */
    public AppException(ProblemType type, String detail, Integer retryAfterSeconds) {
        super(detail);
        this.type = type;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** Adds an extension member to the ProblemDetail body, e.g. {@code refusalCategory}. */
    public AppException with(String key, Object value) {
        properties.put(key, value);
        return this;
    }

    public ProblemType type() {
        return type;
    }

    public String detail() {
        return getMessage();
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public Map<String, Object> properties() {
        return Collections.unmodifiableMap(properties);
    }
}
