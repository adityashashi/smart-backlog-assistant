package com.smartbacklog.input;

/**
 * A document after type detection, extraction and normalization (SDD §6): {@code text} is exactly what the model
 * sees and what quotes are verified against. {@code pages} is null unless the document is a PDF.
 */
public record SourceDocument(String name, DocumentFormat format, String text, Integer pages) {}
