package com.smartbacklog.model;

/** {@code pages} is null unless the document is a PDF; {@code format} is the lowercase wire value. */
public record InputInfo(
        String documentName, String format, int chars, Integer pages, int backlogItems, String documentSha256) {}
