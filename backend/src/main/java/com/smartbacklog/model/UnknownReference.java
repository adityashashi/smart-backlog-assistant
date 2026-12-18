package com.smartbacklog.model;

/** {@code expected} is "backlog", "requirement", "story" or "any" (SDD §9.3). */
public record UnknownReference(String path, String id, String expected) {}
