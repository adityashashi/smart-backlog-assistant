package com.smartbacklog.model;

public record QuoteCheck(String ref, String path, QuoteStatus status, double score) {}
